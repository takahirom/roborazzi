package com.github.takahirom.roborazzi.accessibility.legend

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.RoboComponent
import kotlin.math.max
import kotlin.math.min

/**
 * The nodes under [root] in the order Compose gives them to screen readers, worked out as Compose
 * does: a port of subtreeSortedByGeometryGrouping and sortByGeometryGroupings in SemanticsSort.kt of
 * Compose UI. Compose keeps them internal, and their signatures change between versions, so they
 * are ported rather than called. [traversalOrderMismatches] checks the port against the order
 * Compose gives the nodes in view.
 *
 * Compose orders only the nodes in view, by their bounds in view. With [isVisible] and [bounds],
 * the same rules order the nodes out of view as Compose orders them once they are scrolled into
 * view.
 *
 * Under each traversal group, the nodes [isFocusable] marks and the traversal groups in it are
 * ordered together, at any depth: into rows of nodes whose heights overlap, top to bottom, each from
 * the start to the end, then by their traversal index. A traversal group is followed by the nodes
 * ordered under it, and is left out itself unless [isFocusable] marks it.
 */
internal fun composeTraversalOrder(
  root: SemanticsNode,
  isVisible: (SemanticsNode) -> Boolean,
  isFocusable: (SemanticsNode) -> Boolean,
  bounds: (SemanticsNode) -> Rect,
): List<SemanticsNode> {
  fun sortedUnder(group: SemanticsNode, nodes: List<SemanticsNode>): List<SemanticsNode> {
    val groupOrders = mutableMapOf<Int, List<SemanticsNode>>()
    val toSort = ArrayList<SemanticsNode>()
    fun collect(node: SemanticsNode) {
      val isTraversalGroup = SemanticsReads(node).isTraversalGroup
      if ((isTraversalGroup || isFocusable(node)) && isVisible(node)) toSort += node
      if (isTraversalGroup) {
        groupOrders[node.id] = sortedUnder(node, node.children)
      } else {
        node.children.forEach(::collect)
      }
    }
    nodes.forEach(::collect)
    val sorted = sortedByRows(group, toSort, bounds).sortedBy { SemanticsReads(it).traversalIndex }
    return sorted.flatMap { node ->
      val under = groupOrders[node.id] ?: return@flatMap listOf(node)
      if (isFocusable(node)) listOf(node) + under else under
    }
  }
  return sortedUnder(root, listOf(root))
}

/**
 * [nodes] grouped into rows, each from the first node in it that overlaps no row before it, and
 * narrowed to the heights of the nodes added to it; the rows top to bottom, and the nodes of each
 * row from the start of [group] to its end. Nodes with the same bounds keep their order.
 */
private fun sortedByRows(group: SemanticsNode, nodes: List<SemanticsNode>, bounds: (SemanticsNode) -> Rect): List<SemanticsNode> {
  val rows = ArrayList<Pair<Rect, MutableList<SemanticsNode>>>()
  for (node in nodes) {
    val rect = bounds(node)
    val row = rows.indexOfFirst { (rowRect, _) ->
      rect.top < rect.bottom && rowRect.top < rowRect.bottom &&
        max(rect.top, rowRect.top) < min(rect.bottom, rowRect.bottom)
    }
    if (row == -1) {
      rows += rect to mutableListOf(node)
    } else {
      val (rowRect, rowNodes) = rows[row]
      rows[row] = rowRect.intersect(Rect(0f, rect.top, Float.POSITIVE_INFINITY, rect.bottom)) to rowNodes
      rowNodes += node
    }
  }
  val isRtl = group.layoutInfo.layoutDirection == LayoutDirection.Rtl
  val inRow: Comparator<Rect> = if (isRtl) {
    compareByDescending<Rect> { it.right }.thenBy { it.top }.thenBy { it.bottom }.thenByDescending { it.left }
  } else {
    compareBy<Rect> { it.left }.thenBy { it.top }.thenBy { it.bottom }.thenBy { it.right }
  }
  return rows.sortedWith(compareBy<Pair<Rect, MutableList<SemanticsNode>>> { it.first.top }.thenBy { it.first.bottom })
    .flatMap { (_, rowNodes) -> rowNodes.sortedWith(compareBy(inRow, bounds)) }
}

/**
 * For each Compose root under [rootComponent] with nodes in view, the order of [composeTraversalOrder]
 * over the nodes in view, by their bounds in view, where it differs from the order Compose gives
 * screen readers. They differ if Compose changes how it orders the nodes.
 */
internal fun traversalOrderMismatches(rootComponent: RoboComponent.Screen): List<String> {
  val decorViews = rootComponent.windows.map { it.first }
  val context = decorViews.firstOrNull()?.context ?: return emptyList()
  return withScreenReader(context = context) {
    decorViews.flatMap(::composeRoots).mapNotNull { root ->
      val provider = root.view.accessibilityNodeProvider ?: return@mapNotNull null
      val unmergedRoot = root.semanticsOwner.unmergedRootSemanticsNode
      val infos = composeNodeInfos(unmergedRoot, provider)
      val composed = traversalPositions(infos).entries.sortedBy { it.value }.map { it.key }
      val ported = composeTraversalOrder(
        root = unmergedRoot,
        isVisible = { it.id in infos },
        isFocusable = { node -> infos[node.id]?.let(::factsOf)?.isScreenReaderFocusable == true },
        bounds = { it.boundsInWindow },
      ).map { it.id }
      // Compose links the nodes only when there are two or more.
      "Compose $composed != ported $ported".takeIf { composed != ported && (composed.isNotEmpty() || ported.size > 1) }
    }
  }
}
