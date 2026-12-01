package com.github.takahirom.roborazzi

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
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
 * child out of its own text, and the child gets its own focus stop.
 */
internal fun buildComposeTree(startNode: SemanticsNode): A11yNode? {
  val root = startNode.root as? ViewRootForTest ?: return null
  val provider = root.view.accessibilityNodeProvider ?: return null
  val unmergedRoot = root.semanticsOwner.unmergedRootSemanticsNode
  val start = unmergedRoot.findById(startNode.id) ?: startNode
  val infos = mutableMapOf<Int, AccessibilityNodeInfo>()
  fun collectInfos(node: SemanticsNode) {
    val virtualId = if (node.id == unmergedRoot.id) AccessibilityNodeProvider.HOST_VIEW_ID else node.id
    provider.createAccessibilityNodeInfo(virtualId)?.let { info ->
      provider.addExtraDataToAccessibilityNodeInfo(virtualId, info, TRAVERSAL_BEFORE, null)
      infos[node.id] = info
    }
    node.children.forEach(::collectInfos)
  }
  collectInfos(unmergedRoot)
  val positions = traversalPositions(infos)
  val embedded = embeddedViews(root.view)
  fun build(node: SemanticsNode): A11yNode? {
    val bounds = node.boundsInWindow.let {
      Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
    }
    val info = infos[node.id]?.let(::factsOf) ?: return null
    // Screen readers don't get the semantics that clearAndSetSemantics replaces.
    val children = if (node.config.isClearingSemantics) {
      mutableListOf()
    } else {
      node.children.mapNotNull(::build).toMutableList()
    }
    // Compose moves the content description of a merging node with children to a child of its
    // own, read first among them.
    contentDescriptionChild(node)?.let { description ->
      val childInfo = provider.createAccessibilityNodeInfo(node.id + CONTENT_DESCRIPTION_CHILD_ID)
        ?: @Suppress("DEPRECATION") AccessibilityNodeInfo.obtain().apply {
          isImportantForAccessibility = true
          contentDescription = description
        }
      children.add(0, A11yNode(info = factsOf(childInfo), bounds = bounds, children = emptyList(), source = NodeSource.Compose(role = null, isHeading = false)))
    }
    // A View in an AndroidView is read where its node is. The holder of the View has the whole
    // size of the node, even where an ancestor clips the node.
    val unclipped = node.positionInWindow.let { position ->
      val left = position.x.roundToInt()
      val top = position.y.roundToInt()
      Rect(left, top, left + node.size.width, top + node.size.height)
    }
    embedded[unclipped]?.removeFirstOrNull()?.let { view -> buildViewTree(view)?.let(children::add) }
    return A11yNode(
      info = info,
      bounds = bounds,
      children = children,
      source = NodeSource.Compose(
        role = node.config.getOrNull(SemanticsProperties.Role)?.toString(),
        isHeading = node.config.contains(SemanticsProperties.Heading),
      ),
      traversalPosition = positions[node.id],
    )
  }
  val tree = build(start)?.copy(ordersTraversal = true) ?: return null
  // Views no node is matched to are read at the end, unless only a part of the screen is captured,
  // as they may be outside of it.
  val leftOver = if (start.id == unmergedRoot.id) embedded.values.flatten().mapNotNull(::buildViewTree) else emptyList()
  return if (leftOver.isEmpty()) tree else tree.copy(children = tree.children + leftOver)
}

/**
 * The content description Compose moves to a child of its own: that of a merging node with
 * children that screen readers get. Null when the node doesn't have one.
 */
internal fun contentDescriptionChild(node: SemanticsNode): String? = node.config
  .takeIf { it.isMergingSemanticsOfDescendants && !it.isClearingSemantics && node.children.isNotEmpty() }
  ?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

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
  val head = next.keys.firstOrNull { it !in next.values } ?: return emptyMap()
  val positions = mutableMapOf<Int, Int>()
  var current: Int? = head
  while (current != null && current !in positions) {
    positions[current] = positions.size
    current = next[current]
  }
  return positions
}

/**
 * The Views shown by AndroidView, by their bounds in the window. Compose keeps them in an
 * internal holder per node, so match them to their node by position.
 */
internal fun embeddedViews(composeView: View): Map<Rect, MutableList<View>> {
  val views = mutableMapOf<Rect, MutableList<View>>()
  val handler = composeView as? ViewGroup ?: return views
  for (i in 0 until handler.childCount) {
    val holders = handler.getChildAt(i) as? ViewGroup ?: continue
    for (j in 0 until holders.childCount) {
      val holder = holders.getChildAt(j) as? ViewGroup ?: continue
      for (k in 0 until holder.childCount) {
        val view = holder.getChildAt(k)
        val location = IntArray(2).also(holder::getLocationInWindow)
        views.getOrPut(Rect(location[0], location[1], location[0] + holder.width, location[1] + holder.height)) {
          mutableListOf()
        } += view
      }
    }
  }
  return views
}
