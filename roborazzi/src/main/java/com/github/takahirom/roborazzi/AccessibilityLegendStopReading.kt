package com.github.takahirom.roborazzi

import android.graphics.Rect
import android.view.View
import com.github.takahirom.roborazzi.NodeFacts.ActionKind
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun ownLabel(node: A11yNode): String? =
  node.info.contentDescription.toLabel() ?: node.info.text.takeUnless { node.info.isEditable }.toLabel()

/**
 * What TalkBack reads as the name of a focus stop: its content description, or else its text
 * followed by the texts of the descendants it reads with it.
 */
internal fun label(node: A11yNode): String? {
  val info = node.info
  if (info.isEditable) return fieldLabel(node)
  info.contentDescription.toLabel()?.let { return it }
  val parts = listOfNotNull(info.text.toLabel()) + descendantTexts(node)
  return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

internal fun descendantTexts(node: A11yNode): List<String> =
  node.readChildren.mapNotNull { (it.info.contentDescription.toLabel() ?: it.info.text.toLabel()) }

/**
 * The name of a text field. TalkBack reads the typed text as the value, so the name comes from
 * android:labelFor, the texts in the field (the Compose label and placeholder), or the hint. A
 * content description of a View EditText is not read once there is text.
 */
internal fun fieldLabel(node: A11yNode): String? {
  val source = node.source
  if (source is NodeSource.View) source.labeledBy?.let { return it }
  if (source is NodeSource.Compose) node.info.contentDescription.toLabel()?.let { return it }
  descendantTexts(node).takeIf { it.isNotEmpty() }?.let { return it.joinToString(", ") }
  hintOf(node.info)?.let { return it }
  val emptyTextView = source is NodeSource.View && source.text?.isEmpty() == true
  return if (emptyTextView) node.info.contentDescription.toLabel() else null
}

internal fun hintOf(info: NodeFacts): String? = info.hintText.toLabel()

internal fun fieldValue(node: A11yNode): String? {
  val text = (node.source as? NodeSource.View)?.text ?: node.info.text
  // TalkBack doesn't read the characters of a password.
  if (node.info.isPassword) return text?.takeIf { it.isNotEmpty() }?.let { "•".repeat(it.length) }
  return text.toLabel()
}

internal fun stateDescriptionOf(info: NodeFacts): String? =
  info.stateDescription.toLabel()?.takeUnlessSameValue(info.rangeInfo?.current)

/** The states TalkBack reads, of the node and of the descendants it reads with it. */
internal fun states(node: A11yNode): List<String> = buildList {
  (listOf(node) + node.readChildren).forEach { addAll(ownStates(it.info)) }
  if (!node.info.isEnabled) add("disabled")
}.distinct()

internal fun ownStates(info: NodeFacts): List<String> = buildList {
  val stateDescription = stateDescriptionOf(info)
  if (stateDescription != null) {
    add(stateDescription)
  } else {
    if (info.isCheckable) add(if (info.isChecked) "checked" else "not checked")
    if (info.isSelected) add("selected")
  }
  if (info.has(ActionKind.Expand)) add("collapsed")
  if (info.has(ActionKind.Collapse)) add("expanded")
}

/** What double tap and the other gestures do, as TalkBack hints at them. */
internal fun actions(info: NodeFacts): List<String> = buildList {
  info.links.forEach { add("$LINK$it") }
  info.actions.forEach { action ->
    when (action.kind) {
      ActionKind.Click -> action.label?.let { add("click: $it") }
      ActionKind.LongClick -> when {
        action.label != null -> add("long click: ${action.label}")
        // Long press of a text field is the system text selection, not an action of the app.
        !info.isEditable -> add("long click")
      }

      ActionKind.Custom -> add("$MENU_ACTION${action.label}")
      ActionKind.Focus, ActionKind.Expand, ActionKind.Collapse, ActionKind.Scroll -> Unit
    }
  }
}

// Actions TalkBack lists in its actions menu.
internal const val MENU_ACTION = "action: "
internal const val LINK = "link: "

internal fun paneTitle(node: A11yNode): String? = node.info.paneTitle.toLabel()

internal fun liveRegion(node: A11yNode): String? = when (node.info.liveRegion) {
  View.ACCESSIBILITY_LIVE_REGION_POLITE -> "Polite"
  View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE -> "Assertive"
  else -> null
}

/**
 * The kind of element. For an element of no kind, TalkBack reads the kind its class name gives a
 * descendant it reads with it, such as a check box in a clickable row, but not an icon that Compose
 * merges into a button, as Compose gives such an icon no class name of an image.
 */
internal fun role(node: A11yNode): String? = ownRole(node)
  ?: node.readChildren.firstNotNullOfOrNull { classNameRole(it.info.className.orEmpty()) }

internal fun ownRole(node: A11yNode): String? {
  val info = node.info
  val source = node.source
  return when {
    info.isHeading -> "Heading"
    info.isEditable -> "EditText"
    source is NodeSource.Compose && source.role != null -> source.role
    else -> classNameRole(info.className.orEmpty())
  }
}

internal fun classNameRole(className: String): String? = when {
  className.endsWith("EditText") -> "EditText"
  className.endsWith("CheckBox") -> "Checkbox"
  className.endsWith("Switch") || className.endsWith("SwitchCompat") -> "Switch"
  className.endsWith("RadioButton") -> "RadioButton"
  className.endsWith("SeekBar") -> "Slider"
  className.endsWith("ProgressBar") -> "ProgressBar"
  className.endsWith("Button") -> "Button"
  className.endsWith("ImageView") -> "Image"
  else -> null
}

/** Such as "2 of 3" for an item of a collection with a single row or column. */
internal fun positionIn(collection: A11yNode, item: A11yNode): String? {
  val itemInfo = item.info.collectionItemInfo ?: return null
  val info = collection.info.collectionInfo ?: return null
  return when {
    info.columnCount == 1 && info.rowCount > 0 -> "${itemInfo.rowIndex + 1} of ${info.rowCount}"
    info.rowCount == 1 && info.columnCount > 0 -> "${itemInfo.columnIndex + 1} of ${info.columnCount}"
    else -> null
  }
}

internal fun entryOf(
  node: A11yNode,
  walk: LegendWalk,
  order: Int,
  position: String?,
  liveRegion: String?,
): AccessibilityLegendEntry {
  val info = node.info
  val label = label(node)
  val clickable = info.has(ActionKind.Click)
  // A disabled button has no click action, but it is still clickable (A5b and D3b).
  val problem = isActionable(node) && label == null &&
    (clickable || info.isClickable || info.isLongClickable || info.has(ActionKind.LongClick) ||
      info.isCheckable || info.isEditable || info.rangeInfo != null)
  val offscreen = isOffscreen(node, walk)
  val details = buildList {
    info.rangeInfo?.let { add(rangeValue(current = it.current, min = it.min, max = it.max)) }
    if (info.isEditable) {
      hintOf(info)?.takeIf { it != label }?.let { add("hint: \"$it\"") }
      // A typed value that is the same as the hint is still a value, unlike the hint of an empty
      // field, even when the hint names the field.
      if (!info.isPassword && !info.isShowingHintText) fieldValue(node)
        ?.takeIf { it != label || label == hintOf(info) }?.let { add("value: \"$it\"") }
      if (info.isPassword) fieldValue(node)?.let { add("value: \"$it\"") }
      info.error?.oneLine()?.let { add("⚠ error: \"$it\"") }
      if (info.isPassword) add("password (characters hidden)")
    }
    paneTitle(node)?.let { add("pane title: \"$it\", announced when shown") }
    liveRegion?.let { add("live region: $it, changes are announced") }
  }
  val role = role(node)
  // Such as a selected tab, which TalkBack gives no hint for, as tapping it does nothing.
  val notClickable = role in INTERACTIVE_ROLES && role != "Slider" && !clickable &&
    info.isEnabled && !info.isEditable
  val actions = actions(info)
  val expandable = info.has(ActionKind.Expand) || info.has(ActionKind.Collapse)
  // TalkBack gives a disabled stop no hint, so no hint at its actions menu either.
  val hasActionsMenu = info.isEnabled &&
    (expandable || actions.any { it.startsWith(MENU_ACTION) || it.startsWith(LINK) })
  val stop = AccessibilityLegendStop(
    label = label,
    problem = problem,
    role = role,
    clickable = clickable,
    states = states(node),
    notClickable = notClickable,
    actions = actions,
    // A stop that is not clickable still gets a hint for its long click and for the actions in
    // TalkBack's actions menu, such as a selected tab with a custom action.
    hasAction = info.isEnabled && (
      hasActionsMenu || info.has(ActionKind.LongClick) ||
        !notClickable && (role in INTERACTIVE_ROLES || clickable || expandable || actions.isNotEmpty())
      ),
    hasActionsMenu = hasActionsMenu,
    position = position,
    offscreen = offscreen,
  )
  return AccessibilityLegendEntry(
    line = stop.line,
    details = details,
    stop = stop,
    bounds = node.bounds.relativeTo(walk.origin),
    problem = problem,
    order = order.toDouble(),
    offscreen = offscreen,
  )
}


internal fun Rect.relativeTo(origin: Rect) =
  Rect(left - origin.left, top - origin.top, right - origin.left, bottom - origin.top)

internal val INTERACTIVE_ROLES = setOf(
  "Button", "Checkbox", "Switch", "RadioButton", "Tab", "DropdownList", "EditText", "Slider",
)

internal fun rangeValue(current: Float, min: Float, max: Float): String =
  "value: ${current.format()} of ${min.format()}–${max.format()}"

/** Null when the state description only repeats the [value] of a slider or progress bar. */
internal fun String.takeUnlessSameValue(value: Float?): String? =
  takeUnless { value != null && toFloatOrNull()?.let { abs(it - value) < 0.01f } == true }

internal fun CharSequence?.toLabel(): String? =
  this?.toString()?.oneLine()?.takeIf { it.isNotBlank() }

internal fun String.oneLine(): String = replace('\n', ' ')

internal fun Float.format(): String =
  if (abs(this - roundToInt()) < 0.01f) "${roundToInt()}" else "%.1f".format(Locale.ROOT, this)
