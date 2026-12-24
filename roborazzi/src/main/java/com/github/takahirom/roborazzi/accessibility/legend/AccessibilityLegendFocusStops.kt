package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import com.github.takahirom.roborazzi.accessibility.legend.NodeFacts.ActionKind

/**
 * [collection] is the nearest ancestor of [node] that TalkBack reads a position in. [liveRegion] is
 * [node] or its nearest ancestor that is a live region, whose changes TalkBack announces.
 */
internal class Stop(val node: A11yNode, val sortKey: List<Int>, val collection: A11yNode?, val liveRegion: A11yNode?)

/**
 * The order of the nodes under one Compose root, or of the Views outside of any. A node Compose
 * doesn't order is read after the ordered node before it in the tree. A Compose root starts a new
 * order, which [prefix], the key of the root in the order around it, places as a whole.
 */
internal class TraversalOrder(private val prefix: List<Int>) {
  private var lastPosition = -1
  private var sequence = 0

  fun visit(node: A11yNode) {
    node.traversalPosition?.let {
      lastPosition = it
      sequence = 0
    }
  }

  fun keyOf(node: A11yNode): List<Int> =
    prefix + (node.traversalPosition?.let { listOf(it, 0) } ?: listOf(lastPosition, ++sequence))

  fun inner(): TraversalOrder = TraversalOrder(prefix + listOf(lastPosition, ++sequence))
}

internal val SORT_KEY_ORDER = Comparator<List<Int>> { a, b ->
  a.zip(b).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x.compareTo(y) } ?: a.size.compareTo(b.size)
}

/**
 * Walks [tree] in TalkBack order and adds an entry for each focus stop and pane. A hidden [tree] is
 * left out as any hidden node, and its children are walked in its place, such as the Views in the
 * holder View of a captured AndroidView.
 */
internal fun collectStops(tree: A11yNode, walk: LegendWalk) {
  withoutHidden(tree, walk).forEach {
    collectVisibleStops(tree = it.copy(ordersTraversal = it.ordersTraversal || tree.ordersTraversal), walk = walk)
  }
}

/**
 * [node] without what TalkBack can't reach, so the rules below don't need to check for it. A hidden
 * node is left out, but not its children: a child that is hidden too says so itself (B9b), and
 * Compose hides the holder View of an AndroidView so that TalkBack stops only at the Views in it
 * (F4b). The children take the place of the node in the traversal order.
 */
internal fun withoutHidden(node: A11yNode, walk: LegendWalk): List<A11yNode> {
  val children = node.children.flatMap { withoutHidden(it, walk) }
  if (!isHidden(node, walk)) return listOf(node.copy(children = children))
  val first = children.firstOrNull() ?: return emptyList()
  return listOf(first.copy(traversalPosition = first.traversalPosition ?: node.traversalPosition)) + children.drop(1)
}

internal fun collectVisibleStops(tree: A11yNode, walk: LegendWalk) {
  val stops = mutableListOf<Stop>()
  val panes = mutableListOf<A11yNode>()
  fun visit(
    node: A11yNode,
    insideStop: Boolean,
    inContainer: Boolean,
    collection: A11yNode?,
    liveRegion: A11yNode?,
    outerOrder: TraversalOrder,
  ) {
    val order = if (node.ordersTraversal) outerOrder.inner() else outerOrder
    // A View that is a live region announces the changes of its children too, as View sends them
    // from it (View.setAccessibilityLiveRegion), so a stop inside one shows it (C16b). Compose
    // sends a change from the node that changed, so a Compose live region covers only itself (C16).
    val nodeLiveRegion = node.takeIf { liveRegion(it) != null }
      ?: liveRegion.takeIf { node.source is NodeSource.View }
    order.visit(node)
    // An actionable node inside a focus stop still gets its own stop, and is not read with it.
    val stop = (!insideStop || isActionable(node)) &&
      (node.isFocusStop || inContainer && isScrollItem(node))
    if (stop) {
      stops += Stop(node = node, sortKey = order.keyOf(node), collection = collection, liveRegion = nodeLiveRegion)
    } else if (paneTitle(node) != null && ownLabel(node) == null) {
      // TalkBack announces a pane when it is shown, even one read as part of a stop.
      panes += node
    }
    // TalkBack doesn't see a collection that is not important for accessibility, such as a
    // RadioGroup, so it reads no position in it.
    val childCollection =
      node.takeIf { it.info.collectionInfo != null && it.info.isImportantForAccessibility }
        ?: collection
    // TalkBack reads the descendants with an actionable stop or a scroll item, but gives the texts
    // in a stop it can't act on, such as a group with a content description, stops of their own
    // (G4a).
    node.children.forEach {
      visit(
        it,
        insideStop = (insideStop || stop && (isActionable(node) || inContainer)) && !isContainer(node),
        inContainer = isContainer(node),
        collection = childCollection,
        liveRegion = nodeLiveRegion,
        outerOrder = order,
      )
    }
  }
  visit(
    tree,
    insideStop = false,
    inContainer = false,
    collection = null,
    liveRegion = null,
    outerOrder = TraversalOrder(emptyList()),
  )
  // The legend lists what is in the image, so that every number has its frame. The nodes outside of
  // it are left out only here, as they can still be the label of an element that is partly in it.
  stops.filterNot { isOffscreen(it.node, walk) }.sortedWith(compareBy(SORT_KEY_ORDER) { it.sortKey })
    .forEach { stop ->
      val position = stop.collection?.let { positionIn(collection = it, item = stop.node) }
      walk.entries += entryOf(
        stop.node,
        walk,
        position = position,
        liveRegion = stop.liveRegion?.let(::liveRegion),
      )
    }
  panes.filterNot { isOffscreen(it, walk) }.forEach { pane ->
    walk.entries += AccessibilityLegendEntry(
      line = "",
      details = emptyList(),
      bounds = pane.bounds.relativeTo(walk.origin),
      container = "pane \"${paneTitle(pane)}\": announced when shown",
    )
  }
}

/**
 * Hidden from TalkBack: hideFromAccessibility, invisibleToUser, alpha 0. Compose hides the children
 * of a node made transparent, and from Compose UI 1.13 those of a merging node hidden too, and a
 * View hides those of a View that is not visible, but hideFromAccessibility on a Compose node that
 * doesn't merge hides only that node (B9b). An element out of view is not visible to the
 * user either, but it is not hidden: it can be the label of an element that is partly in view.
 */
internal fun isHidden(node: A11yNode, walk: LegendWalk): Boolean =
  (node.source as? NodeSource.Compose)?.isHidden == true ||
    !node.info.isVisibleToUser && !isOffscreen(node, walk)

/** None of [node] is in the captured image, or it is cut out of view (see [A11yNode.isCutOff]). */
internal fun isOffscreen(node: A11yNode, walk: LegendWalk): Boolean {
  val rect = node.bounds.relativeTo(walk.origin)
  return node.isCutOff || !Rect.intersects(rect, walk.screen)
}

/**
 * TalkBack can move its focus to the node: clickable or long clickable, by its flag or its action,
 * focusable, by its flag or its action, or marked for screen readers.
 */
internal fun isActionable(node: A11yNode): Boolean = with(node.info) {
  isClickable || isLongClickable || isFocusable || has(ActionKind.Click) || has(ActionKind.LongClick) ||
    has(ActionKind.Focus) || isScreenReaderFocusable
}

/**
 * A list or a scroll view: TalkBack moves into its items instead of reading it as one. A
 * RecyclerView, a ListView, a GridView or a ScrollView is one even when it can't scroll, but a
 * LazyColumn that can't scroll is not: TalkBack reads each row of a short RecyclerView as one
 * stop, and each text of a short LazyColumn row as its own (E11b and E11c). A slider is not a list
 * though it has scroll actions, which adjust its value: TalkBack reads it as one stop even when its
 * thumb is a child node (C10a).
 */
internal fun isContainer(node: A11yNode): Boolean = node.children.isNotEmpty() && (
  node.info.className in CONTAINER_CLASS_NAMES || node.info.has(ActionKind.Scroll) && node.info.rangeInfo == null
  )

internal const val RECYCLER_VIEW = "androidx.recyclerview.widget.RecyclerView"

/**
 * The Views TalkBack moves into even when they can't scroll: TalkBack stops at each text in a
 * ScrollView or a HorizontalScrollView too short to scroll (E12 and E13). NestedScrollView, and
 * a Compose node with verticalScroll, give the class name of ScrollView too (E12b). TalkBack reads
 * each item of a list or a grid as one stop too, and from recyclerview 1.3.0, GridLayoutManager
 * gives the class name of GridView.
 */
private val CONTAINER_CLASS_NAMES = setOf(
  RECYCLER_VIEW, "android.widget.ListView", "android.widget.GridView", "android.widget.ScrollView",
  "android.widget.HorizontalScrollView",
)

/**
 * A focus stop is an actionable node that has something to read or no children, or a node with
 * something to read outside of any actionable node.
 */
internal fun isFocusStopNode(node: A11yNode): Boolean {
  if (!node.info.isImportantForAccessibility) return false
  // TalkBack stops at a scroll view with a description of its own before its items, but not at a
  // list, whose description it reads with its first item (E11e, E12b and E12c).
  if (isContainer(node)) return node.info.collectionInfo == null && node.info.contentDescription.toLabel() != null
  return if (isActionable(node)) {
    // TalkBack also stops at an element with no children in view. Of an element that is clipped, the
    // children count though they are cut off, so that it is a stop only if it is one all in view.
    node.children.all { it.isCutOff && !node.isClipped } || speaks(node) || node.readChildren.any(::speaks)
  } else {
    // A layout that is a live region is not a stop of its own: TalkBack stops at its texts (C16b).
    speaks(node)
  }
}

/** TalkBack stops at an item of a list or a scroll view that has something to read. */
internal fun isScrollItem(node: A11yNode): Boolean = node.info.isImportantForAccessibility &&
  !isContainer(node) && (speaks(node) || node.readChildren.any(::speaks))

/** The node has its own text, description or state to read. */
internal fun speaks(node: A11yNode): Boolean = with(node.info) {
  ownLabel(node) != null || stateDescriptionOf(this) != null || isCheckable || rangeInfo != null ||
    isEditable
}

/**
 * The descendants TalkBack reads as part of [node], in order: the ones that are not focus stops
 * or in a list. A node with a content description is read by it alone, without its descendants.
 *
 * A descendant that is cut off is read only when no other gives a label and [node] is clipped too,
 * such as the text of a row whose top edge is all that is in view: the row has a label, though it is
 * not in the image. An element that is all in view and clips out its own label has none.
 */
internal fun readChildrenOf(node: A11yNode): List<A11yNode> {
  if (node.info.contentDescription.toLabel() != null) return emptyList()
  val descendants = node.children.flatMap { child ->
    when {
      isActionable(child) && child.isFocusStop -> emptyList()
      isContainer(child) -> emptyList()
      else -> listOf(child) + child.readChildren
    }
  }
  val inView = descendants.filterNot { it.isCutOff }
  val hasLabel = ownLabel(node) != null || inView.any { ownLabel(it) != null }
  return if (hasLabel || !node.isClipped) inView else descendants
}
