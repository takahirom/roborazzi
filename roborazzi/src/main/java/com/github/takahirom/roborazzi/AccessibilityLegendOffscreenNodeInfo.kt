package com.github.takahirom.roborazzi

import android.content.res.Resources
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ClickableSpan
import android.widget.TextView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.AnnotatedString
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compose gives no node info for a node clipped out of view, such as one scrolled out of the
 * screen, but TalkBack scrolls to it, so build the node info Compose gives once it is in view.
 * Null for a node in view without node info, such as a link, which is read as part of its text,
 * and for a node that scrolling can't bring into view, which TalkBack can't reach.
 */
internal fun offscreenNodeInfo(node: SemanticsNode, resources: Resources): AccessibilityNodeInfo? =
  if (node.boundsInWindow.isEmpty && canScrollIntoView(node)) composeNodeInfo(node, resources) else null

/**
 * Whether scrolling can bring [node] into view: it is in the content of the closest parent that
 * scrolls, no parent in between clips it out, and it is in view on an axis the parent doesn't
 * scroll on. Scrolling moves a parent that clips and its content together, so it can't bring a
 * node clipped out by one into view.
 */
internal fun canScrollIntoView(node: SemanticsNode): Boolean {
  // A parent with scrolling turned off still has a scroll range, but no action to scroll with: it
  // only clips, like a parent that doesn't scroll.
  val scrolling = generateSequence(node.parent) { it.parent }.firstOrNull {
    it.config.contains(SemanticsActions.ScrollBy) && (
      it.config.contains(SemanticsProperties.VerticalScrollAxisRange) ||
        it.config.contains(SemanticsProperties.HorizontalScrollAxisRange)
      )
  } ?: return false
  // The coordinates of a node are inside its modifiers, so this leaves out the clip of the
  // scrolling parent itself and keeps the clips of the parents in between.
  val rect = scrolling.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
  if (rect.isEmpty) return false
  val scrollsHorizontally = scrolling.config.contains(SemanticsProperties.HorizontalScrollAxisRange)
  val scrollsVertically = scrolling.config.contains(SemanticsProperties.VerticalScrollAxisRange)
  return (scrollsHorizontally || rect.right > 0 && rect.left < scrolling.size.width) &&
    (scrollsVertically || rect.bottom > 0 && rect.top < scrolling.size.height)
}

/**
 * The Compose nodes in view that [offscreenNodeInfoComparison] compared, and for each one where the
 * facts the TalkBack rules read differ between the node info Compose builds and the one
 * [composeNodeInfo] builds, the facts that differ. Only the node info is compared: which nodes
 * [offscreenNodeInfo] builds it for is not.
 */
@InternalRoborazziApi
class OffscreenNodeInfoComparison(val compared: Int, val mismatches: List<String>)

/**
 * Compares, for each Compose node in view under [rootComponent] that has node info, the node info
 * Compose builds with the one [composeNodeInfo] builds, which [offscreenNodeInfo] uses for the node
 * once it is out of view.
 */
@InternalRoborazziApi
fun offscreenNodeInfoComparison(rootComponent: RoboComponent.Screen): OffscreenNodeInfoComparison {
  val decorViews = rootComponent.windows.map { it.first }
  val context = decorViews.firstOrNull()?.context ?: return OffscreenNodeInfoComparison(0, emptyList())
  fun composeRoots(view: View): List<ViewRootForTest> = when {
    view is ViewRootForTest -> listOf(view)
    view is ViewGroup -> (0 until view.childCount).flatMap { composeRoots(view.getChildAt(it)) }
    else -> emptyList()
  }
  var compared = 0
  val mismatches = withScreenReader(context = context) {
    decorViews.flatMap(::composeRoots).flatMap { root ->
      val provider = root.view.accessibilityNodeProvider ?: return@flatMap emptyList()
      fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }
      root.semanticsOwner.unmergedRootSemanticsNode.descendants().mapNotNull { node ->
        val composed = provider.createAccessibilityNodeInfo(node.id)
          ?.takeIf { it.isVisibleToUser }?.let(::factsOf) ?: return@mapNotNull null
        compared++
        val built = composeNodeInfo(node, root.view.resources)?.let(::factsOf)
          // In view or not is the one fact that differs by design.
          ?.copy(isVisibleToUser = true)
        val differences = NodeFacts::class.java.declaredFields.filter { field ->
          field.isAccessible = true
          !java.lang.reflect.Modifier.isStatic(field.modifiers) && (built == null || field.get(composed) != field.get(built))
        }.map { field -> "${field.name}: ${field.get(composed)} != ${built?.let(field::get)}" }
        "node ${node.id} \"${composed.contentDescription ?: composed.text}\": $differences"
          .takeIf { differences.isNotEmpty() }
      }
    }
  }
  return OffscreenNodeInfoComparison(compared, mismatches)
}

/**
 * The node info Compose gives [node] when it is in view, built from its semantics. Null for a node
 * Compose gives no node info, such as a link, which is read as part of its text.
 */
@Suppress("DEPRECATION")
internal fun composeNodeInfo(node: SemanticsNode, resources: Resources): AccessibilityNodeInfo? {
  val config = node.config
  // Hidden from screen readers, so not read once in view either. Matched by name, because
  // HideFromAccessibility is missing before Compose UI 1.8.
  if (config.any { (key, _) -> key.name in HIDDEN_KEYS }) return null
  // Fully transparent, such as with alpha 0: Compose hides it as well.
  if (isTransparent(node)) return null
  // A link of a text: Compose gives it no node info, as its text has a span for it.
  if (config.any { (key, _) -> key.name == LINK_KEY }) return null
  val role = config.getOrNull(SemanticsProperties.Role)
  val selected = config.getOrNull(SemanticsProperties.Selected)
  val checkable = config.contains(SemanticsProperties.ToggleableState) || selected != null && role != Role.Tab
  val speaks = config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() != null ||
    config.contains(SemanticsProperties.EditableText) ||
    config.getOrNull(SemanticsProperties.Text)?.firstOrNull() != null ||
    composeStateDescription(node, resources) != null || checkable
  return AccessibilityNodeInfo.obtain().apply {
    isVisibleToUser = false
    isImportantForAccessibility = isImportant(node)
    className = composeClassName(node)
    // As Compose does: a merging node, or a node without children that has something to read
    // and is not merged into an ancestor.
    // Through the compat class, which keeps the flag in the extras before API 28, as
    // ViewCompat.setScreenReaderFocusable does.
    AccessibilityNodeInfoCompat.wrap(this).isScreenReaderFocusable =
      config.isMergingSemanticsOfDescendants || isUnmergedLeaf(node) && speaks
    isEnabled = !config.contains(SemanticsProperties.Disabled)
    text = config.getOrNull(SemanticsProperties.EditableText)?.text
      ?: config.getOrNull(SemanticsProperties.Text)?.let(::textWithLinks)
    // As Compose does: the description of a merging node with children is on a child of its own.
    if (contentDescriptionChild(node) == null) {
      contentDescription = config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
    }
    composeStateDescription(node, resources)?.let { AccessibilityNodeInfoCompat.wrap(this).stateDescription = it }
    if (Build.VERSION.SDK_INT >= 28) {
      isHeading = config.contains(SemanticsProperties.Heading)
    }
    isEditable = config.contains(SemanticsProperties.EditableText)
    config.getOrNull(SemanticsProperties.LiveRegion)?.let {
      liveRegion = if (it == LiveRegionMode.Assertive) {
        View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
      } else {
        View.ACCESSIBILITY_LIVE_REGION_POLITE
      }
    }
    isPassword = config.contains(SemanticsProperties.Password)
    config.getOrNull(SemanticsProperties.Error)?.let {
      isContentInvalid = true
      error = it
    }
    isFocusable = config.contains(SemanticsProperties.Focused)
    // As Compose does, even when disabled: a focusable node that is not focused can take the focus.
    if (config.getOrNull(SemanticsProperties.Focused) == false) addAction(AccessibilityAction.ACTION_FOCUS)
    isCheckable = checkable
    // `==`, not `when`: a `when` on a Compose enum goes into the file's shared WhenMappings, which
    // a screen without Compose UI also loads.
    val toggleableState = config.getOrNull(SemanticsProperties.ToggleableState)
    if (toggleableState == ToggleableState.On) isChecked = true
    if (toggleableState == ToggleableState.Off) isChecked = false
    if (selected != null) {
      if (role == Role.Tab) isSelected = selected else isChecked = selected
    }
    // As Compose does: no range while indeterminate.
    config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let {
      if (it !== ProgressBarRangeInfo.Indeterminate) {
        rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
          AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
          it.range.start,
          it.range.endInclusive,
          it.current,
        )
      }
    }
    if (Build.VERSION.SDK_INT >= 28) {
      paneTitle = config.getOrNull(SemanticsProperties.PaneTitle)
    }
    // As Compose does: a selected tab or radio button is not clickable, and a disabled element
    // has no actions.
    config.getOrNull(SemanticsActions.OnClick)?.let {
      isClickable = !((role == Role.Tab || role == Role.RadioButton) && selected == true)
    }
    config.getOrNull(SemanticsActions.OnLongClick)?.let { isLongClickable = true }
    if (isEnabled) {
      config.getOrNull(SemanticsActions.OnClick)?.takeIf { isClickable }?.let {
        addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, it.label))
      }
      config.getOrNull(SemanticsActions.OnLongClick)?.let {
        addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, it.label))
      }
      config.getOrNull(SemanticsActions.Expand)?.let {
        addAction(AccessibilityAction(AccessibilityAction.ACTION_EXPAND.id, it.label))
      }
      config.getOrNull(SemanticsActions.Collapse)?.let {
        addAction(AccessibilityAction(AccessibilityAction.ACTION_COLLAPSE.id, it.label))
      }
      config.getOrNull(SemanticsActions.CustomActions)?.forEachIndexed { index, action ->
        addAction(AccessibilityAction(CUSTOM_ACTION_ID_BASE + index, action.label))
      }
      if (canScroll(node)) addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
    }
    collectionInfo = composeCollectionInfo(node)
    collectionItemInfo = composeCollectionItemInfo(node)
  }
}

/**
 * The texts of a node joined as Compose joins them, with a span on each link, as Compose gives the
 * text of a node in view, so that its links are read as actions.
 */
internal fun textWithLinks(texts: List<AnnotatedString>): CharSequence {
  val joined = SpannableStringBuilder()
  texts.forEachIndexed { index, text ->
    if (index > 0) joined.append(", ")
    val start = joined.length
    joined.append(text.text)
    linkRanges(text).forEach { range ->
      joined.setSpan(LinkSpan(), start + range.start, start + range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
  }
  return joined
}

/** LinkAnnotation is missing before Compose UI 1.7, which has no links to read. */
internal fun linkRanges(text: AnnotatedString): List<AnnotatedString.Range<*>> = try {
  text.getLinkAnnotations(0, text.length)
} catch (e: NoSuchMethodError) {
  emptyList()
}

internal class LinkSpan : ClickableSpan() {
  override fun onClick(widget: View) = Unit
}

/**
 * The state description Compose gives a node: its own, or one Compose writes for a switch, a
 * partly checked box, a selectable element other than a tab, a progress, or an empty text field.
 */
internal fun composeStateDescription(node: SemanticsNode, resources: Resources): String? {
  val config = node.config
  val role = config.getOrNull(SemanticsProperties.Role)
  var description = config.getOrNull(SemanticsProperties.StateDescription)
  fun orDefault(id: Int) {
    if (description == null) description = resources.getString(id)
  }
  // `==`, not `when`, as in the toggleable state of the node info.
  val toggleableState = config.getOrNull(SemanticsProperties.ToggleableState)
  if (toggleableState == ToggleableState.On && role == Role.Switch) orDefault(androidx.compose.ui.R.string.state_on)
  if (toggleableState == ToggleableState.Off && role == Role.Switch) orDefault(androidx.compose.ui.R.string.state_off)
  if (toggleableState == ToggleableState.Indeterminate) orDefault(androidx.compose.ui.R.string.indeterminate)
  config.getOrNull(SemanticsProperties.Selected)?.let { selected ->
    if (role != Role.Tab) {
      orDefault(if (selected) androidx.compose.ui.R.string.selected else androidx.compose.ui.R.string.not_selected)
    }
  }
  config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let { info ->
    if (info === ProgressBarRangeInfo.Indeterminate) {
      orDefault(androidx.compose.ui.R.string.in_progress)
    } else if (description == null) {
      val range = info.range
      val progress = (if (range.endInclusive == range.start) 0f else (info.current - range.start) / (range.endInclusive - range.start))
        .coerceIn(0f, 1f)
      val percent = when (progress) {
        0f -> 0
        1f -> 100
        else -> (progress * 100).roundToInt().coerceIn(1, 99)
      }
      description = resources.getString(androidx.compose.ui.R.string.template_percent, percent)
    }
  }
  if (config.contains(SemanticsProperties.EditableText)) {
    // Whether the node and the descendants merged into it have nothing to read.
    fun SemanticsNode.merged(): Sequence<SemanticsNode> = sequenceOf(this) +
      children.asSequence().filterNot { it.config.isMergingSemanticsOfDescendants }.flatMap { it.merged() }
    val unspeakable = node.merged().none {
      !it.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() ||
        !it.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() ||
        !it.config.getOrNull(SemanticsProperties.EditableText).isNullOrEmpty()
    }
    description = if (unspeakable) resources.getString(androidx.compose.ui.R.string.state_empty) else null
  }
  return description
}

internal fun SemanticsNode.isMergedIntoAncestor(): Boolean =
  generateSequence(parent) { it.parent }.any { it.config.isMergingSemanticsOfDescendants }

/** InvisibleToUser, and HideFromAccessibility, which replaces it since Compose UI 1.8. */
internal val HIDDEN_KEYS = setOf("InvisibleToUser", "HideFromAccessibility")

// SemanticsProperties.LinkTestMarker, which Compose UI doesn't make public.
internal const val LINK_KEY = "LinkTestMarker"

// Ids for custom actions of offscreen nodes; any id outside of the standard ones works.
internal const val CUSTOM_ACTION_ID_BASE = 0x7f000000

internal const val SEEK_BAR = "android.widget.SeekBar"
internal const val PROGRESS_BAR = "android.widget.ProgressBar"

/** The class name Compose gives [node], which TalkBack names the kind of an element from. */
internal fun composeClassName(node: SemanticsNode): String {
  val config = node.config
  var className = "android.view.View"
  if (config.contains(SemanticsProperties.EditableText)) className = "android.widget.EditText"
  if (config.contains(SemanticsProperties.Text)) className = "android.widget.TextView"
  // By name, as some roles are missing in older Compose UI. Compose names the kind of a node with
  // children by its role description only, a tab and a switch always, and an image only when it is
  // read on its own.
  if (hasNoReadChildren(node)) when (config.getOrNull(SemanticsProperties.Role)?.toString()) {
    "Button" -> className = "android.widget.Button"
    "Checkbox" -> className = "android.widget.CheckBox"
    "RadioButton" -> className = "android.widget.RadioButton"
    "DropdownList" -> className = "android.widget.Spinner"
    "ValuePicker" -> className = "android.widget.NumberPicker"
    "Image" -> if (isUnmergedLeaf(node) || config.isMergingSemanticsOfDescendants) {
      className = "android.widget.ImageView"
    }
  }
  if (config.contains(SemanticsProperties.ProgressBarRangeInfo)) {
    className = if (config.contains(SemanticsActions.SetProgress)) SEEK_BAR else PROGRESS_BAR
  }
  if (config.contains(SemanticsActions.ScrollBy) && !hasCollectionInfo(node)) {
    if (config.contains(SemanticsProperties.HorizontalScrollAxisRange)) className = "android.widget.HorizontalScrollView"
    if (config.contains(SemanticsProperties.VerticalScrollAxisRange)) className = "android.widget.ScrollView"
  }
  // The class name the app gives, which Compose sets last, over the one above. Matched by name,
  // because AccessibilityClassName is missing in older Compose UI.
  config.firstOrNull { (key, _) -> key.name == CLASS_NAME_KEY }?.let { (_, value) ->
    (value as? String)?.let { className = it }
  }
  return className
}

internal const val CLASS_NAME_KEY = "AccessibilityClassName"

/**
 * As Compose decides: the node or a parent is drawn with alpha 0. Compose keeps it internal, so it
 * is read by reflection, and no node counts as transparent if that fails.
 */
internal fun isTransparent(node: SemanticsNode): Boolean =
  TransparentMethod.method?.invoke(node) as? Boolean ?: false

/** In an object, so that a screen without Compose UI doesn't load the Compose UI class. */
internal object TransparentMethod {
  // An internal getter is named after the module, such as isTransparent$ui_release, and the
  // module name changes between Compose UI versions.
  val method = SemanticsNode::class.java.declaredMethods
    .firstOrNull { it.name.startsWith("isTransparent\$") && it.parameterCount == 0 }
    ?.apply { isAccessible = true }
}

/** A node without children that is not merged into an ancestor. */
internal fun isUnmergedLeaf(node: SemanticsNode): Boolean =
  hasNoReadChildren(node) && !node.isMergedIntoAncestor()

/** Whether Compose reads no children of [node], as it has none or clears their semantics. */
internal fun hasNoReadChildren(node: SemanticsNode): Boolean =
  node.config.isClearingSemantics || node.children.isEmpty()

/**
 * As Compose decides: a merging node, or one with a property for accessibility, which a test tag
 * or a property defined outside of Compose UI is not. Compose keeps which properties are for
 * accessibility internal, so it is read by reflection, and every property counts if that fails.
 */
internal fun isImportant(node: SemanticsNode): Boolean =
  node.config.isMergingSemanticsOfDescendants ||
    node.config.any { (key, _) -> ImportantKeys.field?.getBoolean(key) ?: true }

/** In an object, so that a screen without Compose UI doesn't load the Compose UI class. */
internal object ImportantKeys {
  val field = try {
    SemanticsPropertyKey::class.java.getDeclaredField("isImportantForAccessibility").apply { isAccessible = true }
  } catch (e: Exception) {
    null
  }
}

/** As Compose decides: a slider that can move, or a scrollable element that can scroll. */
internal fun canScroll(node: SemanticsNode): Boolean {
  val config = node.config
  val progress = config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
  if (progress != null && config.contains(SemanticsActions.SetProgress)) {
    val range = progress.range
    if (progress.current < range.endInclusive.coerceAtLeast(range.start) ||
      progress.current > range.start.coerceAtMost(range.endInclusive)
    ) {
      return true
    }
  }
  if (!config.contains(SemanticsActions.ScrollBy)) return false
  return listOfNotNull(
    config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange),
    config.getOrNull(SemanticsProperties.VerticalScrollAxisRange),
  ).any { it.value() > 0f || it.value() < it.maxValue() }
}

internal fun hasCollectionInfo(node: SemanticsNode): Boolean =
  node.config.contains(SemanticsProperties.CollectionInfo) ||
    node.config.contains(SemanticsProperties.SelectableGroup)

/**
 * The size Compose gives a collection: its own, or for a selectable group, the number of its
 * selectable children, in a row or a column as they are laid out.
 */
@Suppress("DEPRECATION")
internal fun composeCollectionInfo(node: SemanticsNode): AccessibilityNodeInfo.CollectionInfo? {
  node.config.getOrNull(SemanticsProperties.CollectionInfo)?.let {
    return AccessibilityNodeInfo.CollectionInfo.obtain(it.rowCount, it.columnCount, false)
  }
  val items = selectableItems(node).takeIf { it.isNotEmpty() } ?: return null
  return if (isHorizontal(items)) {
    AccessibilityNodeInfo.CollectionInfo.obtain(1, items.size, false)
  } else {
    AccessibilityNodeInfo.CollectionInfo.obtain(items.size, 1, false)
  }
}

/**
 * The position Compose gives an item of a collection: its own, or its position among the
 * selectable children of a selectable group that is not a lazy list.
 */
@Suppress("DEPRECATION")
internal fun composeCollectionItemInfo(node: SemanticsNode): AccessibilityNodeInfo.CollectionItemInfo? {
  val own = node.config.getOrNull(SemanticsProperties.CollectionItemInfo)?.let {
    AccessibilityNodeInfo.CollectionItemInfo.obtain(it.rowIndex, it.rowSpan, it.columnIndex, it.columnSpan, false)
  }
  val parent = node.parent ?: return own
  val parentSize = parent.config.getOrNull(SemanticsProperties.CollectionInfo)
  if (parentSize != null && (parentSize.rowCount < 0 || parentSize.columnCount < 0)) return own
  if (!node.config.contains(SemanticsProperties.Selected)) return own
  val items = selectableItems(parent).takeIf { it.isNotEmpty() } ?: return own
  val index = items.indexOfFirst { it.id == node.id }
  return if (isHorizontal(items)) {
    AccessibilityNodeInfo.CollectionItemInfo.obtain(0, 1, index, 1, false)
  } else {
    AccessibilityNodeInfo.CollectionItemInfo.obtain(index, 1, 0, 1, false)
  }
}

internal fun selectableItems(group: SemanticsNode): List<SemanticsNode> =
  if (group.config.contains(SemanticsProperties.SelectableGroup)) {
    group.children.filter { it.config.contains(SemanticsProperties.Selected) }
  } else {
    emptyList()
  }

/** As Compose guesses: the items are further apart across than down. */
internal fun isHorizontal(items: List<SemanticsNode>): Boolean {
  if (items.size < 2) return true
  val deltas = items.map { it.boundsInRoot.center }.zipWithNext { a, b -> abs(a.x - b.x) to abs(a.y - b.y) }
  return deltas.sumOf { it.second.toDouble() } < deltas.sumOf { it.first.toDouble() }
}
