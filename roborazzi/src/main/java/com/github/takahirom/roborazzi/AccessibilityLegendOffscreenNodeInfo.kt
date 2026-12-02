package com.github.takahirom.roborazzi

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Compose gives no node info for a node clipped out of view, such as one scrolled out of the
 * screen, but TalkBack scrolls to it, so build the node info Compose gives once it is in view.
 * Null for a node in view without node info, such as a link, which is read as part of its text,
 * and for a node that scrolling can't bring into view, which TalkBack can't reach.
 */
internal fun offscreenNodeInfo(node: SemanticsNode, view: View): AccessibilityNodeInfo? =
  if (node.boundsInWindow.isEmpty && canScrollIntoView(node)) composeNodeInfo(node, view) else null

/**
 * Whether scrolling can bring [node] into view. Going up from [node], a parent that scrolls can
 * move it anywhere in its own bounds along the axes it scrolls on, but not along the other axis,
 * where [node] must be in its bounds. A parent that clips and doesn't scroll moves nothing, so
 * [node] must be in its clip on both axes.
 */
internal fun canScrollIntoView(node: SemanticsNode): Boolean {
  // Where scrolling can put [node], in the coordinates of [from].
  var from = node.layoutInfo.coordinates
  var rect = Rect(Offset.Zero, from.size.toSize())
  var scrolls = false
  // A parent with scrolling turned off still has a scroll range, but no action to scroll with, and
  // a parent with nothing to scroll has a range of 0: either only clips, like a parent that doesn't
  // scroll.
  val scrollingParents = generateSequence(node.parent) { it.parent }.filter {
    it.config.contains(SemanticsActions.ScrollBy) && (scrollsHorizontally(it) || scrollsVertically(it))
  }
  for (scrolling in scrollingParents) {
    val to = scrolling.layoutInfo.coordinates
    rect = rectIn(to = to, from = from, rect = rect) ?: return false
    val scrollsHorizontally = scrollsHorizontally(scrolling)
    val scrollsVertically = scrollsVertically(scrolling)
    val width = to.size.width.toFloat()
    val height = to.size.height.toFloat()
    if (!scrollsHorizontally && (rect.right <= 0 || rect.left >= width)) return false
    if (!scrollsVertically && (rect.bottom <= 0 || rect.top >= height)) return false
    rect = Rect(
      left = if (scrollsHorizontally) 0f else rect.left.coerceAtLeast(0f),
      top = if (scrollsVertically) 0f else rect.top.coerceAtLeast(0f),
      right = if (scrollsHorizontally) width else rect.right.coerceAtMost(width),
      bottom = if (scrollsVertically) height else rect.bottom.coerceAtMost(height),
    )
    from = to
    scrolls = true
  }
  if (!scrolls) return false
  val root = from.findRootCoordinates()
  val inRoot = rectIn(to = root, from = from, rect = rect) ?: return false
  return inRoot.overlaps(Rect(Offset.Zero, root.size.toSize()))
}

/**
 * [rect] in the coordinates of [from] moved into the coordinates of [to], without what the parents
 * between them clip out. The coordinates of a node are inside its modifiers, so the clip of a
 * scrolling parent itself applies only from the parent above it.
 */
private fun rectIn(to: LayoutCoordinates, from: LayoutCoordinates, rect: Rect): Rect? {
  val clip = to.localBoundingBoxOf(from, clipBounds = true)
  if (clip.isEmpty) return null
  // Map each corner, so that a scale, a rotation or a flip between them moves [rect] as drawn.
  val corners = listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight)
    .map { to.localPositionOf(from, it) }
  val moved = Rect(
    left = corners.minOf { it.x },
    top = corners.minOf { it.y },
    right = corners.maxOf { it.x },
    bottom = corners.maxOf { it.y },
  )
  return moved.intersect(clip).takeUnless { it.isEmpty }
}

private fun scrollsHorizontally(node: SemanticsNode): Boolean =
  node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.let { it.maxValue() > 0f } == true

private fun scrollsVertically(node: SemanticsNode): Boolean =
  node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { it.maxValue() > 0f } == true

/**
 * The Compose nodes in view that [offscreenNodeInfoComparison] compared, and for each one where the
 * facts the TalkBack rules read differ between the node info Compose gives a screen reader and the
 * one [composeNodeInfo] builds, the facts that differ. Only the node info is compared: which nodes
 * [offscreenNodeInfo] builds it for is not.
 */
@InternalRoborazziApi
class OffscreenNodeInfoComparison(val compared: Int, val mismatches: List<String>)

/**
 * Compares, for each Compose node in view under [rootComponent] that has node info, the node info
 * Compose gives a screen reader with the one [composeNodeInfo] builds, which [offscreenNodeInfo]
 * uses for the node once it is out of view. They differ if Compose moves a part of its node info
 * out of the method [composeNodeInfo] calls, or if that method can't be called.
 */
@InternalRoborazziApi
fun offscreenNodeInfoComparison(rootComponent: RoboComponent.Screen): OffscreenNodeInfoComparison {
  val decorViews = rootComponent.windows.map { it.first }
  val context = decorViews.firstOrNull()?.context ?: return OffscreenNodeInfoComparison(0, emptyList())
  var compared = 0
  val mismatches = withScreenReader(context = context) {
    decorViews.flatMap(::composeRoots).flatMap { root ->
      val provider = root.view.accessibilityNodeProvider ?: return@flatMap emptyList()
      fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }
      root.semanticsOwner.unmergedRootSemanticsNode.descendants().mapNotNull { node ->
        val composed = provider.createAccessibilityNodeInfo(node.id)
          ?.takeIf { it.isVisibleToUser }?.let(::factsOf) ?: return@mapNotNull null
        compared++
        val built = composeNodeInfo(node, root.view)?.let(::factsOf)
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
 * The node info Compose gives [node] of [view] when it is in view, marked as out of view. Compose
 * builds it with its own code, so it follows each version of Compose. Null for a node Compose gives
 * no node info: a link, which is read as part of its text, a node hidden from screen readers, and
 * all nodes if that code can't be called.
 *
 * Compose skips the nodes it gives no node info before it builds one, and from Compose UI 1.13 it
 * marks a node without bounds, as every node out of view is, as invisible, so which nodes are
 * hidden is decided here, and the node info is marked as out of view whatever Compose marks it.
 */
internal fun composeNodeInfo(node: SemanticsNode, view: View): AccessibilityNodeInfo? {
  val config = node.config
  // Hidden from screen readers, so not read once in view either. Matched by name, because
  // HideFromAccessibility is missing before Compose UI 1.8.
  if (config.any { (key, _) -> key.name in HIDDEN_KEYS }) return null
  // Fully transparent, such as with alpha 0: Compose hides it as well.
  if (isTransparent(node)) return null
  // A link of a text: Compose gives it no node info, as its text has a span for it.
  if (config.any { (key, _) -> key.name == LINK_KEY }) return null
  val populate = PopulateMethod.lookup ?: return null
  val delegate = populate.delegateField.get(view) ?: return null
  @Suppress("DEPRECATION")
  val info = AccessibilityNodeInfoCompat.obtain()
  populate.method.invoke(delegate, node.id, info, node)
  return info.unwrap().apply { isVisibleToUser = false }
}

/**
 * The method that fills the node info of a node from its semantics, which Compose calls for a node
 * in view, after it sets the parent, the bounds and the visibility. Compose keeps it private, so it
 * is called by reflection; it is the same from Compose UI 1.7 to 1.13. In an object, so that a
 * screen without Compose UI doesn't load the Compose UI classes.
 */
internal object PopulateMethod {
  class Lookup(val delegateField: Field, val method: Method)

  val lookup: Lookup? = try {
    val delegateClass = Class.forName("androidx.compose.ui.platform.AndroidComposeViewAccessibilityDelegateCompat")
    Lookup(
      delegateField = Class.forName("androidx.compose.ui.platform.AndroidComposeView")
        .getDeclaredField("composeAccessibilityDelegate").apply { isAccessible = true },
      method = delegateClass.getDeclaredMethod(
        "populateAccessibilityNodeInfoProperties",
        Int::class.javaPrimitiveType,
        AccessibilityNodeInfoCompat::class.java,
        SemanticsNode::class.java,
      ).apply { isAccessible = true },
    )
  } catch (e: ReflectiveOperationException) {
    roborazziErrorLog(
      "Roborazzi can't build the node info of Compose nodes out of view with this version of " +
        "Compose UI, so the accessibility legend leaves them out: $e"
    )
    null
  }
}

/** The Compose roots in [view] and the Views in it. */
internal fun composeRoots(view: View): List<ViewRootForTest> = when (view) {
  is ViewRootForTest -> listOf(view)
  is ViewGroup -> (0 until view.childCount).flatMap { composeRoots(view.getChildAt(it)) }
  else -> emptyList()
}

/** InvisibleToUser, and HideFromAccessibility, which replaces it since Compose UI 1.8. */
internal val HIDDEN_KEYS = setOf("InvisibleToUser", "HideFromAccessibility")

// SemanticsProperties.LinkTestMarker, which Compose UI doesn't make public.
internal const val LINK_KEY = "LinkTestMarker"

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
