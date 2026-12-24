package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

// Compose exposes the traversal order it computes for screen readers to tests through these keys.
internal const val TRAVERSAL_BEFORE =
  "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"
internal const val TRAVERSAL_AFTER =
  "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALAFTER_VAL"

/** The tree of a whole Compose root, and [captured], the part of it that is in the image. */
internal class ComposeTree(val root: A11yNode, val captured: A11yNode)

/** The [A11yNode.key] of a Compose node. The ids are those of one [root]. */
private data class ComposeKey(val root: ViewRootForTest, val id: Int)

/**
 * The unmerged semantics tree with [startNode], with the node info Compose gives screen readers
 * for each node. TalkBack reads that tree, not the merged one: a merged node keeps an actionable
 * child out of its own text, and the child gets its own focus stop. An AndroidView gives one
 * hidden node with the Views in its holder View, which may be more than one.
 */
internal fun buildComposeTree(startNode: SemanticsNode): ComposeTree? {
  val root = startNode.root as? ViewRootForTest ?: return null
  val provider = root.view.accessibilityNodeProvider ?: return null
  val unmergedRoot = root.semanticsOwner.unmergedRootSemanticsNode
  val start = unmergedRoot.findById(startNode.id) ?: startNode
  val infos = mutableMapOf<Int, AccessibilityNodeInfo>()
  fun collectInfos(node: SemanticsNode) {
    val virtualId = if (node.id == unmergedRoot.id) AccessibilityNodeProvider.HOST_VIEW_ID else node.id
    provider.createAccessibilityNodeInfo(virtualId)?.let { info ->
      provider.addExtraDataToAccessibilityNodeInfo(virtualId, info, TRAVERSAL_BEFORE, null)
      provider.addExtraDataToAccessibilityNodeInfo(virtualId, info, TRAVERSAL_AFTER, null)
      infos[node.id] = info
    }
    node.children.forEach(::collectInfos)
  }
  collectInfos(unmergedRoot)
  fun linked(node: SemanticsNode, key: String): Any? = infos[node.id]?.extras
    ?.takeIf { it.containsKey(key) }?.let { ComposeKey(root, it.getInt(key)) }
  val androidViewHolders = AndroidViewHolders(root.view)
  var captured: A11yNode? = null
  fun build(node: SemanticsNode): A11yNode? {
    val info = infos[node.id]?.let(::factsOf) ?: return cutOffNode(node)
    androidViewHolders.holderOf(node.layoutInfo)?.let { holder ->
      // Compose gives screen readers the holder View of an AndroidView in place of its node, and
      // TalkBack stops at the Views in it as in a View layout (F4b).
      // A holder View with no size gives the Views drawn outside of it, so the node of the holder
      // is kept as a hidden one, which has its place in the order.
      val coordinates = node.layoutInfo.coordinates
      return A11yNode(
        info = info,
        bounds = node.boundsInWindow.toRect(),
        children = viewNodes(holder).map {
          it.clippedBy(full = fullBoundsInWindow(coordinates), visible = coordinates.boundsInWindow().toRect())
        },
        source = NodeSource.Compose(role = null, isHidden = true),
        key = ComposeKey(root, node.id),
        traversalBefore = linked(node, TRAVERSAL_BEFORE),
        traversalAfter = linked(node, TRAVERSAL_AFTER),
      ).also { if (node.id == start.id) captured = it }
    }
    val bounds = node.boundsInWindow.toRect()
    val semantics = SemanticsReads(node)
    val children = if (semantics.clearsChildren) {
      mutableListOf()
    } else {
      node.children.mapNotNull(::build).toMutableList()
    }
    // Read first among the children.
    semantics.contentDescriptionChild?.let { description ->
      val childInfo = provider.createAccessibilityNodeInfo(node.id + CONTENT_DESCRIPTION_CHILD_ID)
        ?: @Suppress("DEPRECATION") AccessibilityNodeInfo.obtain().apply {
          isImportantForAccessibility = true
          contentDescription = description
        }
      children.add(0, A11yNode(info = factsOf(childInfo), bounds = bounds, children = emptyList(), source = semantics.contentDescriptionChildSource))
    }
    return A11yNode(
      info = info,
      bounds = bounds,
      children = children,
      source = semantics.source,
      key = ComposeKey(root, node.id),
      traversalBefore = linked(node, TRAVERSAL_BEFORE),
      traversalAfter = linked(node, TRAVERSAL_AFTER),
      isClipped = node.layoutInfo.coordinates.let { !it.boundsInWindow().toRect().contains(fullBoundsInWindow(it)) },
    ).also { if (node.id == start.id) captured = it }
  }
  // The holder of an AndroidView whose node Compose gives no node info, such as one covered by
  // another, is not given to screen readers either (F4c).
  val tree = build(unmergedRoot)
  // Compose may give no node info for a node around the captured one, which is then not in [tree].
  captured?.let { return ComposeTree(root = tree ?: it, captured = it) }
  return build(start)?.let { ComposeTree(root = it, captured = it) }
}

private fun ComposeRect.toRect() =
  Rect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())

/** The bounds [coordinates] would have in the window if no parent clipped them. */
private fun fullBoundsInWindow(coordinates: LayoutCoordinates): Rect {
  val (width, height) = coordinates.size.toSize()
  val corners = listOf(Offset.Zero, Offset(width, 0f), Offset(0f, height), Offset(width, height))
    .map(coordinates::localToWindow)
  return ComposeRect(
    left = corners.minOf { it.x },
    top = corners.minOf { it.y },
    right = corners.maxOf { it.x },
    bottom = corners.maxOf { it.y },
  ).toRect()
}

/**
 * [node] is cut out of view, so Compose gives no node info for it, though from Compose UI 1.13 it
 * does for some. It still decides whether TalkBack stops at the element it is in, which may be
 * partly in view, and may be the label of it. A node covered by another is not cut off, and gives
 * nothing.
 */
private fun cutOffNode(node: SemanticsNode): A11yNode? {
  if (!node.boundsInWindow.toRect().isEmpty) return null
  val semantics = SemanticsReads(node)
  val children = if (semantics.clearsChildren) emptyList() else node.children.mapNotNull(::cutOffNode)
  if (!semantics.isElement && semantics.label == null && children.isEmpty()) return null
  val info = @Suppress("DEPRECATION") AccessibilityNodeInfo.obtain().apply {
    isImportantForAccessibility = true
    contentDescription = semantics.label
  }
  return A11yNode(
    info = factsOf(info).copy(isScreenReaderFocusable = semantics.isElement),
    bounds = Rect(),
    children = children,
    source = semantics.source,
    isClipped = true,
  )
}

/**
 * The rule for where the legend reads a fact of a Compose node: from the node info Compose gives
 * screen readers, as TalkBack does, and from the semantics only for the facts here, which that node
 * info doesn't carry in Robolectric or which decide which nodes TalkBack walks. They are read from
 * the unmerged semantics of [node], never the merged ones, which TalkBack doesn't see: a merged
 * node keeps an actionable child out of its own text, and the child gets its own focus stop.
 *
 * No other code of the legend reads the semantics.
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

  /** The description or the text of the node, read only when Compose gives no node info for it. */
  val label: String? = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(", ")
    ?: config.getOrNull(SemanticsProperties.Text)?.joinToString(", ")?.let {
      // As [factsOf] does, so that the characters of a password never leave the node.
      if (SemanticsProperties.Password in config) "•".repeat(it.length) else it
    }

  /**
   * TalkBack stops at the node, and doesn't read it as a part of the one it is in. As Compose does,
   * a text that no parent merges is one too. Read only when Compose gives no node info for it.
   */
  val isElement: Boolean by lazy {
    config.isMergingSemanticsOfDescendants || SemanticsActions.OnClick in config ||
      SemanticsActions.OnLongClick in config || SemanticsProperties.Focused in config ||
      SemanticsActions.ScrollBy in config ||
      node.children.isEmpty() &&
      generateSequence(node.parent) { it.parent }.none { it.config.isMergingSemanticsOfDescendants }
  }

  /** The role TalkBack names the element from, and whether the node is hidden from TalkBack. */
  val source by lazy {
    NodeSource.Compose(
      role = config.getOrNull(SemanticsProperties.Role)?.toString(),
      isHidden = config.any { (key, _) -> key.name in HIDDEN_KEYS } || isTransparent(node) ||
        node.parent?.let(::hidesMergedChildren) == true,
    )
  }

  /** The [source] of the child for [contentDescriptionChild]. */
  val contentDescriptionChildSource by lazy {
    NodeSource.Compose(role = null, isHidden = isTransparent(node) || hidesMergedChildren(node))
  }
}

/** [node] or a parent of it merges its children and hides them with itself. */
private fun hidesMergedChildren(node: SemanticsNode): Boolean =
  generateSequence(node) { it.parent }.any { parent ->
    parent.config.isMergingSemanticsOfDescendants &&
      parent.config.any { (key, _) -> key.name == "HideFromAccessibility" }
  } && hiddenParentHidesMergedChildren()

/**
 * InvisibleToUser, and HideFromAccessibility, which replaces it since Compose UI 1.8. Matched by
 * name, because HideFromAccessibility is missing before.
 */
internal val HIDDEN_KEYS = setOf("InvisibleToUser", "HideFromAccessibility")

// Compose gives that child the id of the node plus this.
internal const val CONTENT_DESCRIPTION_CHILD_ID = 2_000_000_000

internal fun SemanticsNode.findById(id: Int): SemanticsNode? =
  if (this.id == id) this else children.firstNotNullOfOrNull { it.findById(id) }
