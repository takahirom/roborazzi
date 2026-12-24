package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.toSize
import java.lang.reflect.Field
import kotlin.math.roundToInt

// Compose exposes the traversal order it computes for screen readers to tests through this key.
internal const val TRAVERSAL_BEFORE =
  "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"

/**
 * The unmerged semantics tree under [startNode], with the node info Compose gives screen readers
 * for each node. TalkBack reads that tree, not the merged one: a merged node keeps an actionable
 * child out of its own text, and the child gets its own focus stop. A captured AndroidView gives the
 * Views in its holder View, which may be more than one.
 */
internal fun buildComposeTree(startNode: SemanticsNode): List<A11yNode> {
  val root = startNode.root as? ViewRootForTest ?: return emptyList()
  val provider = root.view.accessibilityNodeProvider ?: return emptyList()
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
  val androidViewHolders = androidViewHolders(root.view)
  fun build(node: SemanticsNode): List<A11yNode> {
    val info = infos[node.id]?.let(::factsOf) ?: return listOfNotNull(cutOffNode(node))
    androidViewHolders[node.layoutInfo]?.let { holder ->
      // Compose gives screen readers the holder View of an AndroidView in place of its node, and
      // TalkBack stops at the Views in it as in a View layout (F4b).
      // A holder View with no size gives the Views drawn outside of it in its place. The first
      // takes the place of the holder, and the rest follow it in View order, as [withoutHidden]
      // does.
      val coordinates = node.layoutInfo.coordinates
      return viewNodes(holder).mapIndexed { index, it ->
        val views = it.clippedBy(full = fullBoundsInWindow(coordinates), visible = coordinates.boundsInWindow().toRect())
        if (index == 0) views.copy(traversalPosition = positions[node.id]) else views
      }
    }
    val bounds = node.boundsInWindow.toRect()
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
      children.add(0, A11yNode(info = factsOf(childInfo), bounds = bounds, children = emptyList(), source = semantics.contentDescriptionChildSource))
    }
    return listOf(
      A11yNode(
        info = info,
        bounds = bounds,
        children = children,
        source = semantics.source,
        traversalPosition = positions[node.id],
        isClipped = node.layoutInfo.coordinates.let { !it.boundsInWindow().toRect().contains(fullBoundsInWindow(it)) },
      ),
    )
  }
  // The holder of an AndroidView whose node Compose gives no node info, such as one covered by
  // another, is not given to screen readers either (F4c).
  return build(start).map { it.copy(ordersTraversal = true) }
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

/**
 * [node] or a parent of it merges its children and hides them with itself, which Compose does from
 * Compose UI 1.13, where the app can turn it off, and always from 1.14.
 */
private fun hidesMergedChildren(node: SemanticsNode): Boolean =
  MergedChildrenHiding.isSupported && MergedChildrenHiding.flag?.getBoolean(null) != false &&
    generateSequence(node) { it.parent }.any { parent ->
      parent.config.isMergingSemanticsOfDescendants &&
        parent.config.any { (key, _) -> key.name == "HideFromAccessibility" }
    }

/** In an object, so that a screen without Compose UI doesn't load the Compose UI class. */
private object MergedChildrenHiding {
  /** Whether Compose keeps for each node if a merging parent hides it, as from Compose UI 1.13. */
  val isSupported: Boolean = try {
    Class.forName("androidx.compose.ui.semantics.AdjustedSemanticsNode")
      .getDeclaredField("isInMergingHiddenSubtree")
    true
  } catch (_: ReflectiveOperationException) {
    false
  }

  /** Only in Compose UI 1.13. */
  val flag: Field? = try {
    Class.forName("androidx.compose.ui.AndroidComposeUiFlags")
      .getField("isPropagateHideFromAccessibilityToMergingChildrenEnabled")
  } catch (_: ReflectiveOperationException) {
    null
  }
}

/**
 * InvisibleToUser, and HideFromAccessibility, which replaces it since Compose UI 1.8. Matched by
 * name, because HideFromAccessibility is missing before.
 */
internal val HIDDEN_KEYS = setOf("InvisibleToUser", "HideFromAccessibility")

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
 * The holder View of each AndroidView in [composeView] by its layout node: Compose gives the holder
 * to screen readers in place of the node of the AndroidView. Read from the holders, because the map
 * Compose keeps of them is gone in Compose UI 1.14.
 */
internal fun androidViewHolders(composeView: View): Map<LayoutInfo, View> {
  val handler = (composeView as? ViewGroup)?.let { group -> (0 until group.childCount).map(group::getChildAt) }
    ?.firstOrNull { it.javaClass.name == "androidx.compose.ui.platform.AndroidViewsHandler" } as? ViewGroup
    ?: return emptyMap()
  return (0 until handler.childCount).map(handler::getChildAt)
    .associateBy { it.javaClass.getMethod("getLayoutNode").invoke(it) as LayoutInfo }
}
