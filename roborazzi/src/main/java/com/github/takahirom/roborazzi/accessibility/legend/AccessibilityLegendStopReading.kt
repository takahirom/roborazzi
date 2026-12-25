package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import android.view.View
import com.github.takahirom.roborazzi.accessibility.legend.NodeFacts.ActionKind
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
  val emptyView = source is NodeSource.View && typedText(node).isNullOrEmpty()
  return if (emptyView) node.info.contentDescription.toLabel() else null
}

internal fun hintOf(info: NodeFacts): String? = info.hintText.toLabel()

internal fun fieldValue(node: A11yNode): String? = typedText(node).toLabel()

/** An empty field gives its hint as the text. */
private fun typedText(node: A11yNode): CharSequence? = node.info.text.takeUnless { node.info.isShowingHintText }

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

/**
 * What a user can do on a stop, as TalkBack hints at it. The flags and the list of actions of a stop
 * all come from here, so that they follow the same rules.
 */
internal class StopActions(info: NodeFacts, role: String?) {
  /** The actions a gesture can do now. TalkBack hints at none for a disabled stop. */
  private val hinted: List<NodeFacts.Action> = if (info.isEnabled) info.actions else emptyList()

  val clickable: Boolean = hinted.any { it.kind == ActionKind.Click }

  /** Such as a selected tab, which TalkBack gives no hint for, as tapping it does nothing. */
  val notClickable: Boolean =
    role in INTERACTIVE_ROLES && role != "Slider" && !clickable && info.isEnabled && !info.isEditable

  private val links: List<String> = info.links.map { "link: $it" }

  /**
   * The links, what double tap and long press do, and the custom actions. The links and the custom
   * actions are listed for a disabled stop too.
   */
  val shown: List<String> = links + info.actions.mapNotNull { action ->
    when (action.kind) {
      ActionKind.Click -> action.label?.takeIf { action in hinted }?.let { "click: $it" }
      // Long press of a text field is the system text selection, not an action of the app.
      ActionKind.LongClick -> (action.label?.let { "long click: $it" } ?: "long click".takeIf { !info.isEditable })
        ?.takeIf { action in hinted }

      ActionKind.Custom -> "action: ${action.label}"
      ActionKind.Focus, ActionKind.Expand, ActionKind.Collapse, ActionKind.Scroll -> null
    }
  }

  /** Whether TalkBack hints at its actions menu. */
  val hasMenu: Boolean = info.isEnabled && links.isNotEmpty() || hinted.any { it.kind in MENU_KINDS }

  /**
   * Whether TalkBack gives any hint. A stop that is not clickable still gets one for its long click
   * and its actions menu, such as a selected tab with a custom action.
   */
  val hasHint: Boolean = hasMenu || clickable || hinted.any { it.kind == ActionKind.LongClick } ||
    info.isEnabled && role in INTERACTIVE_ROLES && !notClickable
}

private val MENU_KINDS = setOf(ActionKind.Custom, ActionKind.Expand, ActionKind.Collapse)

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

/**
 * Such as "2 of 3" for an item of a collection with a single row or column. TalkBack reads no position
 * in a collection of one item, or in one with other collections inside, such as a list of carousels:
 * only in the inner ones (E11e). It does for one marked as hierarchical.
 */
internal fun positionIn(collection: A11yNode, item: A11yNode): String? {
  val itemInfo = item.info.collectionItemInfo ?: return null
  val info = collection.info.collectionInfo ?: return null
  if (info.rowCount * info.columnCount == 1) return null
  if (!info.isHierarchical && collection.hasFlatCollectionInside()) return null
  return when {
    info.columnCount == 1 && info.rowCount > 0 -> "${itemInfo.rowIndex + 1} of ${info.rowCount}"
    info.rowCount == 1 && info.columnCount > 0 -> "${itemInfo.columnIndex + 1} of ${info.columnCount}"
    else -> null
  }
}

private fun A11yNode.hasFlatCollectionInside(): Boolean = children.any {
  isFlatCollection(it) || it.hasFlatCollectionInside()
}

private fun isFlatCollection(node: A11yNode): Boolean =
  isSeenCollection(node) && node.info.collectionInfo?.isHierarchical == false

/**
 * TalkBack doesn't see a collection that is not important for accessibility, such as a RadioGroup, so
 * it reads no position in it.
 */
internal fun isSeenCollection(node: A11yNode): Boolean =
  node.info.collectionInfo != null && node.info.isImportantForAccessibility

internal fun entryOf(
  node: A11yNode,
  walk: LegendWalk,
  position: String?,
  liveRegion: String?,
): AccessibilityLegendEntry {
  val info = node.info
  val label = label(node)
  // TalkBack still stops on a disabled button, so it needs a label too (A5b and D3b).
  val problem = isActionable(node) && label == null
  val details = buildList {
    info.rangeInfo?.let { add(rangeValue(current = it.current, min = it.min, max = it.max)) }
    if (info.isEditable) {
      hintOf(info)?.takeIf { it != label }?.let { add("hint: \"$it\"") }
      // A typed value is a value even when it is the same as the label or the hint, unlike the hint
      // of an empty field. The label of a field is never its typed text.
      if (!info.isPassword && !info.isShowingHintText) fieldValue(node)?.let { add("value: \"$it\"") }
      if (info.isPassword) fieldValue(node)?.let { add("value: \"$it\"") }
      info.error?.oneLine()?.let { add("⚠ error: \"$it\"") }
      if (info.isPassword) add("password (characters hidden)")
    }
    paneTitle(node)?.let { add("pane title: \"$it\", announced when shown") }
    liveRegion?.let { add("live region: $it, changes are announced") }
  }
  val role = role(node)
  val actions = StopActions(info, role)
  val stop = AccessibilityLegendStop(
    label = label,
    problem = problem,
    role = role,
    clickable = actions.clickable,
    states = states(node),
    notClickable = actions.notClickable,
    actions = actions.shown,
    hasAction = actions.hasHint,
    hasActionsMenu = actions.hasMenu,
    position = position,
  )
  return AccessibilityLegendEntry(
    line = stop.line,
    details = details,
    stop = stop,
    bounds = node.bounds.relativeTo(walk.origin),
    problem = problem,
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
