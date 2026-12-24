package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.text.Spanned
import android.text.style.ClickableSpan
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.github.takahirom.roborazzi.accessibility.legend.NodeFacts.ActionKind

/**
 * A node of the tree TalkBack walks.
 *
 * The TalkBack rules read [info], and [source] for what TalkBack knows that [info] doesn't carry
 * in Robolectric. For Compose, [info] is the node info Compose builds from the unmerged semantics,
 * never the merged semantics. [traversalPosition] is the position Compose reports for screen
 * readers, null when Compose reports none for this node. [ordersTraversal] marks the root of a
 * Compose tree: the positions under it count from its own first node, and the whole tree is read
 * where it is in the tree around it. [bounds] is empty for a node that is out of view, such as
 * scrolled out. [isClipped] is whether a parent, such as a scroll view, clips any of the node.
 */
internal data class A11yNode(
  val info: NodeFacts,
  val bounds: Rect,
  val children: List<A11yNode>,
  val source: NodeSource,
  val traversalPosition: Int? = null,
  val ordersTraversal: Boolean = false,
  val isClipped: Boolean = false,
) {
  // The rules call each other down the tree, so each is worked out once per node.
  val readChildren: List<A11yNode> by lazy { readChildrenOf(this) }
  val isFocusStop: Boolean by lazy { isFocusStopNode(this) }

  /** A parent, such as a scroll view, clips all of the node out of view. */
  val isCutOff: Boolean get() = bounds.isEmpty
}

/**
 * The tree with the bounds cut to what is in view where an outer toolkit clips it, which the nodes
 * can't see themselves: Compose around an AndroidView, or a View around a ComposeView. [full] are
 * the bounds of that View without the clip, and [visible] the part in view. Only an edge that is
 * cut clips the nodes, as they can be drawn outside of [full]. A View with no size doesn't tell where
 * it is clipped.
 */
internal fun A11yNode.clippedBy(full: Rect, visible: Rect): A11yNode {
  if (full.isEmpty || visible.contains(full)) return this
  val clip = Rect(
    if (visible.left > full.left) visible.left else Int.MIN_VALUE,
    if (visible.top > full.top) visible.top else Int.MIN_VALUE,
    if (visible.right < full.right) visible.right else Int.MAX_VALUE,
    if (visible.bottom < full.bottom) visible.bottom else Int.MAX_VALUE,
  )
  fun clip(node: A11yNode): A11yNode {
    val bounds = Rect(node.bounds).apply { if (visible.isEmpty || !intersect(clip)) setEmpty() }
    return node.copy(
      bounds = bounds,
      children = node.children.map(::clip),
      isClipped = node.isClipped || bounds != node.bounds,
    )
  }
  return clip(this)
}

/**
 * What TalkBack knows about a node that its node info doesn't carry in Robolectric, read from the
 * semantics or the View while the tree is built.
 */
internal sealed interface NodeSource {
  /**
   * TalkBack names a Compose element from its [role] semantics. Compose puts the role of a button
   * or a tab not in the node info of the element but in a child it adds for the role, which is not
   * a semantics node, so the legend reads [role] from the semantics. [isHidden] is whether the node
   * is hidden from screen readers, which its node info doesn't tell from being out of view. Read by
   * [SemanticsReads].
   */
  data class Compose(val role: String?, val isHidden: Boolean) : NodeSource

  /**
   * [text] is what a TextView shows, null for other Views: TalkBack reads it as the value of an
   * EditText. [labeledBy] is the text of the View that names this one with android:labelFor, which
   * Android links in the node info only through a service connection.
   */
  data class View(val text: CharSequence?, val labeledBy: String?) : NodeSource
}

/**
 * What the TalkBack rules read from the node info of a node, and nothing else. Built from the node
 * info by [factsOf], which reads where an API level or AndroidX decides where the node info keeps a
 * fact.
 */
internal data class NodeFacts(
  val text: String?,
  /** The texts of the links in [text], none for a password, whose text TalkBack doesn't read. */
  val links: List<String>,
  val contentDescription: String?,
  val stateDescription: String?,
  val hintText: String?,
  /** Whether [text] is the hint, as the field is empty. */
  val isShowingHintText: Boolean,
  val paneTitle: String?,
  val error: String?,
  val className: String?,
  val isEditable: Boolean,
  val isPassword: Boolean,
  val isEnabled: Boolean,
  val isCheckable: Boolean,
  val isChecked: Boolean,
  val isSelected: Boolean,
  val isClickable: Boolean,
  val isLongClickable: Boolean,
  val isFocusable: Boolean,
  val isScreenReaderFocusable: Boolean,
  val isHeading: Boolean,
  val isImportantForAccessibility: Boolean,
  val isVisibleToUser: Boolean,
  val liveRegion: Int,
  val rangeInfo: Range?,
  val collectionInfo: Collection?,
  val collectionItemInfo: CollectionItem?,
  /** The actions the rules read, in the order of the node info. */
  val actions: List<Action>,
) {
  data class Range(val current: Float, val min: Float, val max: Float)
  data class Collection(val rowCount: Int, val columnCount: Int)
  data class CollectionItem(val rowIndex: Int, val columnIndex: Int)
  data class Action(val kind: ActionKind, val label: String?)

  /**
   * [Focus] makes a node actionable for TalkBack, as a click does. [Custom] is any other action
   * with a label, which TalkBack lists in its actions menu.
   */
  enum class ActionKind { Click, LongClick, Focus, Expand, Collapse, Scroll, Custom }

  fun has(kind: ActionKind): Boolean = actions.any { it.kind == kind }
}

@Suppress("DEPRECATION")
internal fun factsOf(info: AccessibilityNodeInfo): NodeFacts = NodeFacts(
  // The framework doesn't mask the text of a node with the password flag that is not editable, and
  // TalkBack doesn't read the characters of a password anywhere, so they never leave the node.
  text = info.text?.let { if (info.isPassword) "•".repeat(it.length) else it.toString() },
  links = (info.text as? Spanned)?.takeUnless { info.isPassword }?.let { text ->
    text.getSpans(0, text.length, ClickableSpan::class.java).map { span ->
      text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString()
    }
  }.orEmpty(),
  contentDescription = info.contentDescription?.toString(),
  // Below API 30, AndroidX keeps the state description in the extras.
  stateDescription = when {
    Build.VERSION.SDK_INT >= 30 -> info.stateDescription
    hasCompatStateDescription -> AccessibilityNodeInfoCompat.wrap(info).stateDescription
    else -> null
  }?.toString(),
  hintText = info.hintText?.toString(),
  isShowingHintText = info.isShowingHintText,
  // Below API 28, AndroidX keeps the pane title in the extras, as it does the flags below.
  paneTitle = when {
    hasAccessibilityCompat -> AccessibilityNodeInfoCompat.wrap(info).paneTitle
    Build.VERSION.SDK_INT >= 28 -> info.paneTitle
    else -> null
  }?.toString(),
  error = info.error?.toString(),
  className = info.className?.toString(),
  isEditable = info.isEditable,
  isPassword = info.isPassword,
  isEnabled = info.isEnabled,
  isCheckable = info.isCheckable,
  isChecked = info.isChecked,
  isSelected = info.isSelected,
  isClickable = info.isClickable,
  isLongClickable = info.isLongClickable,
  isFocusable = info.isFocusable,
  // Below API 28, AndroidX keeps the flags in the extras, but AndroidX Core may be missing.
  isScreenReaderFocusable = when {
    hasAccessibilityCompat -> AccessibilityNodeInfoCompat.wrap(info).isScreenReaderFocusable
    Build.VERSION.SDK_INT >= 28 -> info.isScreenReaderFocusable
    else -> false
  },
  isHeading = when {
    hasAccessibilityCompat -> AccessibilityNodeInfoCompat.wrap(info).isHeading
    Build.VERSION.SDK_INT >= 28 -> info.isHeading
    else -> false
  },
  isImportantForAccessibility = info.isImportantForAccessibility,
  isVisibleToUser = info.isVisibleToUser,
  liveRegion = info.liveRegion,
  rangeInfo = info.rangeInfo?.let { NodeFacts.Range(current = it.current, min = it.min, max = it.max) },
  collectionInfo = info.collectionInfo?.let { NodeFacts.Collection(rowCount = it.rowCount, columnCount = it.columnCount) },
  collectionItemInfo = info.collectionItemInfo?.let {
    NodeFacts.CollectionItem(rowIndex = it.rowIndex, columnIndex = it.columnIndex)
  },
  actions = info.actionList.mapNotNull { action ->
    val kind = when (action.id) {
      AccessibilityNodeInfo.ACTION_CLICK -> NodeFacts.ActionKind.Click
      AccessibilityNodeInfo.ACTION_LONG_CLICK -> NodeFacts.ActionKind.LongClick
      AccessibilityNodeInfo.ACTION_FOCUS -> NodeFacts.ActionKind.Focus
      AccessibilityAction.ACTION_EXPAND.id -> NodeFacts.ActionKind.Expand
      AccessibilityAction.ACTION_COLLAPSE.id -> NodeFacts.ActionKind.Collapse
      // TalkBack takes any of these as scrolling, as in AccessibilityNodeInfoUtils.isScrollable().
      AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
      AccessibilityAction.ACTION_SCROLL_UP.id, AccessibilityAction.ACTION_SCROLL_DOWN.id,
      AccessibilityAction.ACTION_SCROLL_LEFT.id, AccessibilityAction.ACTION_SCROLL_RIGHT.id ->
        NodeFacts.ActionKind.Scroll
      else -> if (action.label != null) NodeFacts.ActionKind.Custom else null
    }
    kind?.let { NodeFacts.Action(kind = it, label = action.label?.toString()) }
  }.distinct(),
)

internal val hasAccessibilityCompat = try {
  Class.forName("androidx.core.view.accessibility.AccessibilityNodeInfoCompat")
  true
} catch (e: ClassNotFoundException) {
  false
}

// AndroidX Core added the state description in 1.5.0.
internal val hasCompatStateDescription = hasAccessibilityCompat && try {
  AccessibilityNodeInfoCompat::class.java.getMethod("getStateDescription")
  true
} catch (e: NoSuchMethodException) {
  false
}
