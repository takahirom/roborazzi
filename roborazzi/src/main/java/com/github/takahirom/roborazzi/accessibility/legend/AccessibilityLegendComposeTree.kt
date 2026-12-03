package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlin.math.roundToInt

// Compose exposes the traversal order it computes for screen readers to tests through this key.
internal const val TRAVERSAL_BEFORE =
  "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"

/**
 * The unmerged semantics tree under [startNode], with the node info Compose gives screen readers
 * for each node. TalkBack reads that tree, not the merged one: a merged node keeps an actionable
 * child out of its own text, and the child gets its own focus stop. A captured AndroidView gives the
 * Views in its holder View, which may be more than one. [outerHolder] is the AndroidView that this
 * Compose is in, if any.
 */
internal fun buildComposeTree(startNode: SemanticsNode, outerHolder: ComposeHolder? = null): List<A11yNode> {
  val root = startNode.root as? ViewRootForTest ?: return emptyList()
  val provider = root.view.accessibilityNodeProvider ?: return emptyList()
  val unmergedRoot = root.semanticsOwner.unmergedRootSemanticsNode
  val start = unmergedRoot.findById(startNode.id) ?: startNode
  val infos = composeNodeInfos(unmergedRoot, provider)
  val positions = traversalPositions(infos)
  // The facts of the node info of each node, which Compose gives a node in view, and which is built
  // for a node out of view that TalkBack can scroll into view.
  val facts = mutableMapOf<Int, NodeFacts?>()
  val offscreen = OffscreenNodeInfos(view = root.view, root = unmergedRoot, infos = infos)
  fun nodeFacts(node: SemanticsNode): NodeFacts? =
    if (node.id in facts) facts[node.id]
    else (infos[node.id] ?: offscreen.nodeInfo(node))?.let(::factsOf).also { facts[node.id] = it }
  val scrolledIn = scrolledInOrder(unmergedRoot, positions, ::nodeFacts)
  val androidViewHolders = androidViewHolders(root.view)
  fun build(node: SemanticsNode): List<A11yNode> {
    val info = nodeFacts(node) ?: return if (hidesOnlyItself(node)) {
      // Compose gives such a node node info in view, which [withoutHidden] leaves out for its
      // children, but no node info is built for it out of view, so its children take its place
      // here in the same way.
      val children = node.children.flatMap(::build)
      val first = children.firstOrNull() ?: return emptyList()
      listOf(
        first.copy(
          traversalPosition = first.traversalPosition ?: positions[node.id],
          scrolledIn = first.scrolledIn ?: scrolledIn[node.id],
        ),
      ) + children.drop(1)
    } else {
      emptyList()
    }
    androidViewHolders[node.layoutInfo]?.let { holder ->
      // Compose gives screen readers the holder View of an AndroidView in place of its node, and
      // TalkBack stops at the Views in it as in a View layout (F4b), where Compose would order the
      // holder.
      // A holder View with no size gives the Views drawn outside of it in its place. The first
      // takes the place of the holder, and the rest follow it in View order, as [withoutHidden]
      // does.
      return viewNodes(holder, AndroidViewNode(holder, node, outerHolder)).mapIndexed { index, it ->
        if (index == 0) it.copy(traversalPosition = positions[node.id], scrolledIn = scrolledIn[node.id]) else it
      }
    }
    val bounds = node.boundsInWindow.let {
      Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
    }
    val semantics = SemanticsReads(node)
    val children = if (semantics.clearsChildren) {
      mutableListOf()
    } else {
      node.children.flatMap(::build).toMutableList()
    }
    // Read first among the children.
    semantics.contentDescriptionChild?.let { description ->
      val childInfo = provider.createAccessibilityNodeInfo(node.id + CONTENT_DESCRIPTION_CHILD_ID)
        ?: @Suppress("DEPRECATION") AccessibilityNodeInfo.obtain().apply {
          isImportantForAccessibility = true
          contentDescription = description
        }
      children.add(0, A11yNode(info = factsOf(childInfo), bounds = bounds, children = emptyList(), source = NodeSource.Compose(role = null)))
    }
    return listOf(
      A11yNode(
        info = info,
        bounds = bounds,
        children = children,
        source = semantics.source,
        traversalPosition = positions[node.id],
        scrolledIn = scrolledIn[node.id],
      ),
    )
  }
  // The holder of an AndroidView whose node Compose gives no node info, such as one covered by
  // another, is not given to screen readers either (F4c).
  return build(start).map { it.copy(ordersTraversal = true) }
}

/**
 * The node info Compose gives screen readers for each node under [unmergedRoot] that has one, with
 * the next node in the order for screen readers.
 */
internal fun composeNodeInfos(unmergedRoot: SemanticsNode, provider: AccessibilityNodeProvider): Map<Int, AccessibilityNodeInfo> {
  val infos = mutableMapOf<Int, AccessibilityNodeInfo>()
  fun collect(node: SemanticsNode) {
    val virtualId = if (node.id == unmergedRoot.id) AccessibilityNodeProvider.HOST_VIEW_ID else node.id
    provider.createAccessibilityNodeInfo(virtualId)?.let { info ->
      provider.addExtraDataToAccessibilityNodeInfo(virtualId, info, TRAVERSAL_BEFORE, null)
      infos[node.id] = info
    }
    node.children.forEach(::collect)
  }
  collect(unmergedRoot)
  return infos
}

/**
 * The rule for where the legend reads a fact of a Compose node: from the node info Compose gives
 * screen readers, as TalkBack does, and from the semantics only for the facts here, which that node
 * info doesn't carry in Robolectric or which decide which nodes TalkBack walks. They are read from
 * the unmerged semantics of [node], never the merged ones, which TalkBack doesn't see: a merged
 * node keeps an actionable child out of its own text, and the child gets its own focus stop.
 *
 * No other code of the legend reads the semantics, except AccessibilityLegendOffscreenNodeInfo.kt,
 * which builds for a node out of view the node info Compose gives it in view, and
 * [composeTraversalOrder], which orders the nodes as Compose does, from the facts here.
 */
internal class SemanticsReads(node: SemanticsNode) {
  private val config = node.config

  /** Screen readers don't get the semantics of the children that clearAndSetSemantics replaces. */
  val clearsChildren: Boolean = config.isClearingSemantics

  /**
   * The content description Compose moves to a child of its own: that of a merging node with
   * children that screen readers get. Null when the node doesn't have one.
   */
  val contentDescriptionChild: String? = config
    .takeIf { it.isMergingSemanticsOfDescendants && !it.isClearingSemantics && node.children.isNotEmpty() }
    ?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

  /**
   * Where Compose puts the node in the order for screen readers before where it is on the screen,
   * among the nodes it orders together.
   */
  val traversalIndex: Float = config.getOrElse(SemanticsProperties.TraversalIndex) { 0f }

  /** Compose orders the nodes under the node together, and apart from the nodes around it. */
  val isTraversalGroup: Boolean = config.getOrElse(SemanticsProperties.IsTraversalGroup) { false }

  /** The role TalkBack names the element from. */
  val source = NodeSource.Compose(role = config.getOrNull(SemanticsProperties.Role)?.toString())
}

/**
 * Where each node that Compose reports no [positions] for is read, from the order Compose gives
 * screen readers once every node TalkBack can scroll to is in view, as if nothing were clipped.
 * TalkBack reads a node out of view in the order Compose gives once TalkBack scrolls it into view,
 * but Compose orders only the nodes in view, so the order of the nodes out of view is worked out
 * from where they are. Such a node is read after the node with the highest position before it in
 * that order, not after the node before it in the tree, as a column the screen cuts is read with
 * the column beside it row by row. [factsOf] is null for a node TalkBack doesn't reach.
 */
internal fun scrolledInOrder(
  root: SemanticsNode,
  positions: Map<Int, Int>,
  factsOf: (SemanticsNode) -> NodeFacts?,
): Map<Int, ScrolledIn> {
  var afterPosition = -1
  return scrolledInTraversalOrder(root, factsOf).withIndex().mapNotNull { (rank, node) ->
    val position = positions[node.id]
    if (position != null) {
      afterPosition = maxOf(afterPosition, position)
      null
    } else {
      node.id to ScrolledIn(afterPosition = afterPosition, rank = rank)
    }
  }.toMap()
}

private fun scrolledInTraversalOrder(root: SemanticsNode, factsOf: (SemanticsNode) -> NodeFacts?): List<SemanticsNode> =
  composeTraversalOrder(
    root = root,
    isVisible = { factsOf(it) != null },
    isFocusable = { factsOf(it)?.isScreenReaderFocusable == true },
    bounds = { node ->
      val position = node.positionInWindow
      ComposeRect(position.x, position.y, position.x + node.size.width, position.y + node.size.height)
    },
  )

// Compose gives that child the id of the node plus this.
internal const val CONTENT_DESCRIPTION_CHILD_ID = 2_000_000_000

internal fun SemanticsNode.findById(id: Int): SemanticsNode? =
  if (this.id == id) this else children.firstNotNullOfOrNull { it.findById(id) }

/**
 * Position of each node id in the order Compose reports to screen readers. Compose links the
 * nodes only when there are two or more, so a screen with one focus stop has no positions.
 */
internal fun traversalPositions(infos: Map<Int, AccessibilityNodeInfo>): Map<Int, Int> {
  val next = infos.mapNotNull { (id, info) ->
    info.extras.takeIf { it.containsKey(TRAVERSAL_BEFORE) }?.let { id to it.getInt(TRAVERSAL_BEFORE) }
  }.toMap()
  val linkedTo = next.values.toSet()
  val head = next.keys.firstOrNull { it !in linkedTo } ?: return emptyMap()
  val positions = mutableMapOf<Int, Int>()
  var current: Int? = head
  while (current != null && current !in positions) {
    positions[current] = positions.size
    current = next[current]
  }
  return positions
}

/**
 * The holder View of each AndroidView in [composeView] by its layout node: Compose looks the holder
 * up there to give it to screen readers in place of the node of the AndroidView.
 */
internal fun androidViewHolders(composeView: View): Map<LayoutInfo, View> {
  val handler = (composeView as? ViewGroup)?.let { group -> (0 until group.childCount).map(group::getChildAt) }
    ?.firstOrNull { it.javaClass.name == "androidx.compose.ui.platform.AndroidViewsHandler" }
    ?: return emptyMap()
  @Suppress("UNCHECKED_CAST")
  return handler.javaClass.getMethod("getLayoutNodeToHolder").apply { isAccessible = true }
    .invoke(handler) as Map<LayoutInfo, View>
}

/** The node of an AndroidView with its [view], the holder View, as [ComposeHolder]. */
private class AndroidViewNode(
  override val view: View,
  private val node: SemanticsNode,
  override val outer: ComposeHolder?,
) : ComposeHolder {
  override fun clipsOut(rect: RectF): Boolean = isClippedOut(node, rect.toComposeRect())

  override val composeView: View
    get() = generateSequence(view.parent as? View) { it.parent as? View }.first { it is ViewRootForTest }

  override fun scrollIntoComposeView(rect: RectF): ComposeScroll? =
    scrollIntoRoot(node, rect.toComposeRect())?.let { (moved, scrolls) ->
      ComposeScroll(RectF(moved.left, moved.top, moved.right, moved.bottom), scrolls)
    }
}

private fun RectF.toComposeRect() = ComposeRect(left, top, right, bottom)
