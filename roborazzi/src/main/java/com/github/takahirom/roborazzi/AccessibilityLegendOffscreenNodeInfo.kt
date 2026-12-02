package com.github.takahirom.roborazzi

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Compose gives no node info for a node clipped out of view, such as one scrolled out of the
 * screen, but TalkBack scrolls to it, so this builds the node info Compose gives once it is in view.
 * [infos] is the node info Compose gives the nodes in view of [view].
 */
internal class OffscreenNodeInfos(
  private val view: View,
  private val root: SemanticsNode,
  private val infos: Map<Int, AccessibilityNodeInfo>,
) {
  private val uncoveredByScrollingParent = mutableMapOf<Int, Set<Int>>()

  /**
   * For each scrolling node in view, the space of the screen that nodes drawn after it don't cover,
   * where Compose gives node info to what it scrolls into view.
   */
  private val uncoveredOverScrollingParents: Map<Int, List<IntRect>> by lazy {
    val spaces = mutableMapOf<Int, List<IntRect>>()
    uncoveredNodeIds(
      start = root,
      startSpace = root.boundsInRoot,
      bounds = { it.touchBoundsInRoot },
      isImportant = ::isImportant,
      onVisit = { node, uncovered -> if (isScrolling(node)) spaces[node.id] = uncovered },
    )
    spaces
  }

  /**
   * Null for a node in view without node info, such as a link, which is read as part of its text,
   * for a node that scrolling can't bring into view, which TalkBack can't reach, and for a node
   * Compose gives no node info once in view: one its layout doesn't place, and one that nodes drawn
   * after it cover. A node in view that nodes drawn after its scrolling parent cover, such as a
   * button over a scrolling Column, gets the node info too if scrolling moves it out from under
   * them (F6c).
   */
  fun nodeInfo(node: SemanticsNode): AccessibilityNodeInfo? {
    if (!canScrollIntoView(node)) return null
    if (generateSequence(node) { it.parent }.any { !it.layoutInfo.isPlaced || !it.layoutInfo.isAttached }) return null
    val scrolling = scrollingParents(node).first()
    val uncovered = uncoveredByScrollingParent.getOrPut(scrolling.id) {
      // Bounds in the scrolling parent, clipped by the parents between them only, as the node is
      // in view once the scrolling parent moves it there.
      val coordinates = scrolling.layoutInfo.coordinates
      uncoveredNodeIds(
        start = scrolling,
        startSpace = null,
        bounds = {
          if (it.id == scrolling.id) Rect(Offset.Zero, coordinates.size.toSize())
          else semanticsBounds(it)?.let { bounds -> bounds.rectIn(coordinates) } ?: Rect.Zero
        },
        isImportant = ::isImportant,
      )
    }
    if (node.id !in uncovered || !canScrollOutFromUnder(node, scrolling)) return null
    // TalkBack scrolls a covered node in view out from under what covers it, so the legend reads it
    // as in view, with no offscreen marker.
    return composeNodeInfo(node, view)?.apply { isVisibleToUser = !node.boundsInWindow.isEmpty }
  }

  /**
   * Whether [scrolling] can move [node] to where nodes drawn after [scrolling] don't cover it, as
   * TalkBack scrolls only as far as [scrolling] can: [node] sweeps along the axis [scrolling]
   * scrolls on, back by the distance scrolled so far and on by the distance left, within the bounds
   * of [scrolling] in view. A lazy list has no exact scroll range, as it doesn't lay out the items
   * out of view, so [node] can go any distance in each direction it can still scroll.
   *
   * A scrolling parent around [scrolling], such as a pager around a page, moves [scrolling] with the
   * nodes around it that cover it, so they cover the same part of it wherever it is. Not checked
   * when that parent shows only a part of [scrolling], which it may then move out from under nodes
   * drawn outside of it, nor for [scrolling] out of view.
   */
  private fun canScrollOutFromUnder(node: SemanticsNode, scrolling: SemanticsNode): Boolean {
    val uncovered = uncoveredOverScrollingParents[scrolling.id] ?: return scrolling.boundsInRoot.isEmpty
    val viewport = scrolling.boundsInRoot
    val bounds = semanticsBounds(node) ?: return false
    val rootCoordinates = bounds.coordinates.findRootCoordinates()
    if (scrollingParents(scrolling).any()) {
      val scrollingBounds = semanticsBounds(scrolling) ?: return true
      val whole = rectIn(to = rootCoordinates, from = scrollingBounds.coordinates, rect = scrollingBounds.rect, clipFrom = rootCoordinates)
      if (whole == null || whole.roundToIntRect() != viewport.roundToIntRect()) return true
    }
    // Not clipped, as [scrolling] moves the parts it clips out into view.
    val rect = rectIn(to = rootCoordinates, from = bounds.coordinates, rect = bounds.rect, clipFrom = rootCoordinates) ?: return false
    val isLazy = scrolling.config.contains(SemanticsActions.ScrollToIndex)
    fun sweep(range: ScrollAxisRange, rtl: Boolean, start: Float, end: Float): Pair<Float, Float> {
      val scrolled = if (isLazy && range.value() > 0) Float.POSITIVE_INFINITY else range.value()
      val left = if (isLazy && range.value() < range.maxValue()) Float.POSITIVE_INFINITY else range.maxValue() - range.value()
      // Scrolling on moves the content toward the start, unless it scrolls in reverse.
      return if (range.reverseScrolling != rtl) start - scrolled to end + left else start - left to end + scrolled
    }
    val vertical = scrolling.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
      ?.takeIf { scrollsVertically(scrolling) }
      ?.let { sweep(it, rtl = false, start = rect.top, end = rect.bottom) }
    // Compose scrolls a horizontal scroller in reverse in a layout from right to left.
    val horizontal = scrolling.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
      ?.takeIf { scrollsHorizontally(scrolling) }
      ?.let { sweep(it, rtl = scrolling.layoutInfo.layoutDirection == LayoutDirection.Rtl, start = rect.left, end = rect.right) }
    val swept = Rect(
      left = horizontal?.first ?: rect.left,
      top = vertical?.first ?: rect.top,
      right = horizontal?.second ?: rect.right,
      bottom = vertical?.second ?: rect.bottom,
    ).intersect(viewport)
    if (swept.isEmpty) return false
    val reachable = swept.roundToIntRect()
    return uncovered.any { it.overlapsWith(reachable) }
  }

  private fun isImportant(node: SemanticsNode): Boolean =
    (infos[node.id] ?: composeNodeInfo(node, view))?.isImportantForAccessibility == true
}

/**
 * The ids of the nodes under [start] that Compose gives node info, as Compose decides: going
 * through the children from the last drawn, a node gets node info if a part of its [bounds] is not
 * covered yet, and its children are visited only then; after its children, a node important for
 * accessibility covers its bounds. A node its layout doesn't place gets none, nor do its children.
 * [startSpace] is the space nothing covers at first, everywhere if null.
 *
 * Compose checks its touch bounds, which a small clickable node extends to the minimum touch
 * target. In Compose UI 1.13 they also cover the outline of its shape, such as the indicator of a
 * navigation bar item with no width (C5b), and are clipped to the screen, so for a node out of
 * view, [bounds] are the bounds of its semantics modifier, without the minimum touch target or
 * the outline.
 */
internal fun uncoveredNodeIds(
  start: SemanticsNode,
  startSpace: Rect?,
  bounds: (SemanticsNode) -> Rect,
  isImportant: (SemanticsNode) -> Boolean,
  onVisit: (node: SemanticsNode, uncovered: List<IntRect>) -> Unit = { _, _ -> },
): Set<Int> {
  val ids = mutableSetOf<Int>()
  // The parts of the space nothing covers yet.
  var uncovered = listOf(startSpace?.roundToIntRect() ?: IntRect(Int.MIN_VALUE, Int.MIN_VALUE, Int.MAX_VALUE, Int.MAX_VALUE))
  fun visit(node: SemanticsNode) {
    if (!node.layoutInfo.isPlaced || !node.layoutInfo.isAttached) return
    if (uncovered.isEmpty() && node.id != start.id) return
    val nodeBounds = bounds(node).roundToIntRect()
    if (uncovered.none { it.overlapsWith(nodeBounds) }) return
    ids += node.id
    onVisit(node, uncovered)
    // Compose leaves out the children whose semantics a node clears.
    val children = if (node.config.isClearingSemantics) emptyList() else node.children
    children.asReversed().forEach { child ->
      // A link of a text: Compose leaves it out with what is under it.
      if (child.config.none { (key, _) -> key.name == LINK_KEY }) visit(child)
    }
    if (isImportant(node)) uncovered = uncovered.flatMap { it.minus(nodeBounds) }
  }
  visit(start)
  return ids
}

private fun IntRect.overlapsWith(other: IntRect): Boolean =
  left < other.right && other.left < right && top < other.bottom && other.top < bottom

/** The parts of this rectangle outside of [other]. */
private fun IntRect.minus(other: IntRect): List<IntRect> {
  if (!overlapsWith(other)) return listOf(this)
  return listOf(
    IntRect(left, top, right, other.top),
    IntRect(left, other.bottom, right, bottom),
    IntRect(left, maxOf(top, other.top), other.left, minOf(bottom, other.bottom)),
    IntRect(other.right, maxOf(top, other.top), right, minOf(bottom, other.bottom)),
  ).filter { it.left < it.right && it.top < it.bottom }
}

/** The parents of [node] that scroll, the nearest first. */
private fun scrollingParents(node: SemanticsNode): Sequence<SemanticsNode> =
  generateSequence(node.parent) { it.parent }.filter(::isScrolling)

private fun isScrolling(node: SemanticsNode): Boolean =
  node.config.contains(SemanticsActions.ScrollBy) && (scrollsHorizontally(node) || scrollsVertically(node))

/**
 * Whether scrolling can bring [node] into view. Going up from [node], a parent that scrolls can
 * move it anywhere in its own bounds along the axes it scrolls on, but not along the other axis,
 * where [node] must be in its bounds. A parent that clips and doesn't scroll moves nothing, so
 * [node] must be in its clip on both axes.
 */
internal fun canScrollIntoView(node: SemanticsNode): Boolean {
  // Where scrolling can put [node], in the coordinates of [from].
  val bounds = semanticsBounds(node) ?: return false
  var from = bounds.coordinates
  var rect = bounds.rect
  var clipFrom = bounds.clipFrom
  var scrolls = false
  // A parent with scrolling turned off still has a scroll range, but no action to scroll with, and
  // a parent with nothing to scroll has a range of 0: either only clips, like a parent that doesn't
  // scroll.
  for (scrolling in scrollingParents(node)) {
    val to = scrolling.layoutInfo.coordinates
    rect = rectIn(to = to, from = from, rect = rect, clipFrom = clipFrom) ?: return false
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
    clipFrom = to
    scrolls = true
  }
  if (!scrolls) return false
  val root = from.findRootCoordinates()
  val inRoot = rectIn(to = root, from = from, rect = rect, clipFrom = clipFrom) ?: return false
  return inRoot.overlaps(Rect(Offset.Zero, root.size.toSize()))
}

/**
 * The bounds Compose gives [node]: those of its semantics modifier, which include what the
 * modifiers after it add, such as padding, as a [rect] in the [coordinates] of [node]. Those
 * coordinates are inside all of its modifiers, so they can be smaller, even empty, and only the
 * layout that holds [node] can clip it, from [clipFrom].
 */
private class SemanticsBounds(val coordinates: LayoutCoordinates, val rect: Rect, val clipFrom: LayoutCoordinates) {
  fun rectIn(to: LayoutCoordinates): Rect? = rectIn(to = to, from = coordinates, rect = rect, clipFrom = clipFrom)
}

private fun semanticsBounds(node: SemanticsNode): SemanticsBounds? {
  val parent = node.layoutInfo.parentInfo?.coordinates ?: return null
  val coordinates = node.layoutInfo.coordinates
  val topLeft = coordinates.localPositionOf(coordinates.findRootCoordinates(), node.positionInRoot)
  return SemanticsBounds(coordinates, Rect(topLeft, node.size.toSize()), clipFrom = parent)
}

/**
 * [rect] in the coordinates of [from] moved into the coordinates of [to], without what the parents
 * of [from] and of [clipFrom] up to [to] clip out. The coordinates of a node are inside its modifiers, so the
 * clip of a scrolling parent itself applies only from the parent above it.
 */
private fun rectIn(to: LayoutCoordinates, from: LayoutCoordinates, rect: Rect, clipFrom: LayoutCoordinates): Rect? {
  // Both bounds are inside what the parents clip, and a node can be drawn out of a parent that
  // doesn't clip, so the clip covers the parts of both in view.
  val clip = if (clipFrom === to) null else listOf(clipFrom, from)
    .map { to.localBoundingBoxOf(it, clipBounds = true) }
    .filterNot { it.isEmpty }
    .reduceOrNull { a, b -> Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
    ?: return null
  // Map each corner, so that a scale, a rotation or a flip between them moves [rect] as drawn.
  val corners = listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight)
    .map { to.localPositionOf(from, it) }
  val moved = Rect(
    left = corners.minOf { it.x },
    top = corners.minOf { it.y },
    right = corners.maxOf { it.x },
    bottom = corners.maxOf { it.y },
  )
  return (clip?.let(moved::intersect) ?: moved).takeUnless { it.isEmpty }
}

private fun scrollsHorizontally(node: SemanticsNode): Boolean =
  node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.let { it.maxValue() > 0f } == true

private fun scrollsVertically(node: SemanticsNode): Boolean =
  node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { it.maxValue() > 0f } == true

/**
 * The Compose nodes in view that [offscreenNodeInfoComparison] compared, and for each one where the
 * facts the TalkBack rules read differ between the node info Compose gives a screen reader and the
 * one [composeNodeInfo] builds, the facts that differ. [uncoveredNodeMismatches] compares which
 * nodes get node info.
 */
@InternalRoborazziApi
class OffscreenNodeInfoComparison(val compared: Int, val mismatches: List<String>)

/**
 * Compares, for each Compose node in view under [rootComponent] that has node info, the node info
 * Compose gives a screen reader with the one [composeNodeInfo] builds, which [OffscreenNodeInfos]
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
  try {
    populate.method.invoke(delegate, node.id, info, node)
  } catch (e: InvocationTargetException) {
    // Thrown by Compose itself: throw what it threw, not the wrapper of reflection.
    throw e.cause ?: e
  }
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

/**
 * For each Compose root under [rootComponent], the nodes in view [uncoveredNodeIds] picks where they
 * differ from the nodes Compose gives node info, which [OffscreenNodeInfos] picks the same way for
 * nodes out of view. They differ if Compose changes how it picks them. It gives [uncoveredNodeIds]
 * the touch bounds Compose checks, so that only how it picks the nodes is compared.
 */
@InternalRoborazziApi
fun uncoveredNodeMismatches(rootComponent: RoboComponent.Screen): List<String> {
  val decorViews = rootComponent.windows.map { it.first }
  val context = decorViews.firstOrNull()?.context ?: return emptyList()
  return withScreenReader(context = context) {
    decorViews.flatMap(::composeRoots).mapNotNull { root ->
      val provider = root.view.accessibilityNodeProvider ?: return@mapNotNull null
      val unmergedRoot = root.semanticsOwner.unmergedRootSemanticsNode
      val composed = composeNodeInfos(unmergedRoot, provider).keys
      val ported = uncoveredNodeIds(
        start = unmergedRoot,
        startSpace = unmergedRoot.boundsInRoot,
        bounds = { it.touchBoundsInRoot },
        isImportant = { composeNodeInfo(it, root.view)?.isImportantForAccessibility == true },
      )
      "Compose ${composed - ported} only, ported ${ported - composed} only".takeIf { composed != ported }
    }
  }
}
