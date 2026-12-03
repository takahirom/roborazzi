package com.github.takahirom.roborazzi.accessibility.legend

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.toRect
import androidx.compose.ui.unit.toSize
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.github.takahirom.roborazzi.RoboComponent
import com.github.takahirom.roborazzi.roborazziErrorLog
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
  private val uncoveredInScrollingParents = mutableMapOf<Int, Uncovered>()

  /**
   * What Compose leaves uncovered in the root, with the space of the screen that nodes drawn after
   * each scrolling node in view don't cover, where Compose gives node info to what it scrolls into
   * view.
   */
  private val uncoveredInRoot: Uncovered by lazy {
    uncovered(start = root, startSpace = root.boundsInRoot, bounds = { it.touchBoundsInRoot })
  }

  /**
   * What Compose leaves uncovered in [scrolling], in its coordinates: bounds clipped by the parents
   * between them only, as [scrolling] moves its content into view.
   */
  private fun uncoveredIn(scrolling: SemanticsNode): Uncovered = uncoveredInScrollingParents.getOrPut(scrolling.id) {
    val coordinates = scrolling.layoutInfo.coordinates
    uncovered(
      start = scrolling,
      startSpace = null,
      bounds = {
        if (it.id == scrolling.id) Rect(Offset.Zero, coordinates.size.toSize())
        else semanticsBounds(it)?.let { bounds -> bounds.rectIn(coordinates) } ?: Rect.Zero
      },
    )
  }

  private fun uncovered(start: SemanticsNode, startSpace: Rect?, bounds: (SemanticsNode) -> Rect): Uncovered {
    val spaces = mutableMapOf<Int, List<IntRect>>()
    val ids = uncoveredNodeIds(
      start = start,
      startSpace = startSpace,
      bounds = bounds,
      isImportant = ::isImportant,
      onVisit = { node, uncovered -> if (node.id != start.id && isScrolling(node)) spaces[node.id] = uncovered },
    )
    return Uncovered(ids, spaces)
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
    val scrolling = scrollingParents(node).toList()
    if (node.id !in uncoveredIn(scrolling.first()).ids || !canScrollOutFromUnder(node, scrolling)) return null
    // TalkBack scrolls a covered node in view out from under what covers it, so the legend reads it
    // as in view, with no offscreen marker.
    return composeNodeInfo(node, view)?.apply { isVisibleToUser = !node.boundsInWindow.isEmpty }
  }

  /**
   * Whether the [scrolling] parents of [node], the nearest first, can move it to where nodes drawn
   * after them don't cover it, as TalkBack scrolls each only as far as it can. Going out from the
   * nearest, each scrolling parent sweeps the parts of [node] that can be uncovered so far along
   * the axis it scrolls on, back by the distance scrolled so far and on by the distance left,
   * within its own bounds, and keeps the parts that the nodes drawn after it don't cover. Those
   * nodes are taken where they are in the next scrolling parent out, which moves them with it, such
   * as a button in a page of a pager, or on the screen for the last. A lazy list has no exact
   * scroll range, as it doesn't lay out the items out of view, so it sweeps any distance in each
   * direction it can still scroll.
   */
  private fun canScrollOutFromUnder(node: SemanticsNode, scrolling: List<SemanticsNode>): Boolean {
    val bounds = semanticsBounds(node) ?: return false
    var from = bounds.coordinates
    var parts = listOf(bounds.rect)
    scrolling.forEachIndexed { index, parent ->
      val outer = scrolling.getOrNull(index + 1)
      val to = outer?.layoutInfo?.coordinates ?: from.findRootCoordinates()
      val uncovered = if (outer == null) {
        uncoveredInRoot.spaces[parent.id] ?: return parent.boundsInRoot.isEmpty
      } else {
        uncoveredIn(outer).spaces[parent.id] ?: return false
      }
      val viewport = if (outer == null) parent.boundsInRoot else semanticsBounds(parent)?.rectIn(to) ?: return false
      // Not clipped, as [parent] moves the parts it clips out into view.
      parts = parts.mapNotNull { rectIn(to = to, from = from, rect = it, clipFrom = to) }
        .map { swept(it, parent).intersect(viewport) }
        .filterNot { it.isEmpty }
        .flatMap { part -> uncovered.map { it.toRect().intersect(part) }.filterNot { it.isEmpty } }
      if (parts.isEmpty()) return false
      from = to
    }
    return true
  }

  private fun isImportant(node: SemanticsNode): Boolean =
    (infos[node.id] ?: composeNodeInfo(node, view))?.isImportantForAccessibility == true
}

/** The nodes under a node that Compose gives node info, and the [spaces] left uncovered at each scrolling node. */
private class Uncovered(val ids: Set<Int>, val spaces: Map<Int, List<IntRect>>)

/** [rect] moved by [scrolling] as far as it can along the axes it scrolls on. */
private fun swept(rect: Rect, scrolling: SemanticsNode): Rect {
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
  return Rect(
    left = horizontal?.first ?: rect.left,
    top = vertical?.first ?: rect.top,
    right = horizontal?.second ?: rect.right,
    bottom = vertical?.second ?: rect.bottom,
  )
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
 * Where the parents of [node] that scroll can move [rect], a part of [node] in the coordinates of
 * its layout, such as a View in an AndroidView, in the coordinates of the root, and whether any
 * scrolls it, or null if [node] is not placed. Each parent that scrolls can move it anywhere in its
 * own bounds along the axes it scrolls on. Unlike [canScrollIntoView], nothing clips it: a View
 * can't see where Compose clips it, and tells TalkBack that it is visible wherever it is on the
 * screen.
 */
internal fun scrollIntoRoot(node: SemanticsNode, rect: Rect): Pair<Rect, Boolean>? {
  // Where scrolling can put [rect], in the coordinates of [from].
  var from = semanticsBounds(node)?.coordinates ?: return null
  var moved = rect
  var scrolls = false
  for (scrolling in scrollingParents(node)) {
    val to = scrolling.layoutInfo.coordinates
    moved = rectIn(to = to, from = from, rect = moved, clipFrom = to) ?: return null
    val scrollsHorizontally = scrollsHorizontally(scrolling)
    val scrollsVertically = scrollsVertically(scrolling)
    moved = Rect(
      left = if (scrollsHorizontally) 0f else moved.left,
      top = if (scrollsVertically) 0f else moved.top,
      right = if (scrollsHorizontally) to.size.width.toFloat() else moved.right,
      bottom = if (scrollsVertically) to.size.height.toFloat() else moved.bottom,
    )
    from = to
    scrolls = true
  }
  val root = from.findRootCoordinates()
  return rectIn(to = root, from = from, rect = moved, clipFrom = root)?.let { it to scrolls }
}

/**
 * Compose clips [rect], a part of [node] in the coordinates of its layout, out of view, or places it
 * out of the screen.
 */
internal fun isClippedOut(node: SemanticsNode, rect: Rect): Boolean {
  val bounds = semanticsBounds(node) ?: return true
  val root = bounds.coordinates.findRootCoordinates()
  val inRoot = rectIn(to = root, from = bounds.coordinates, rect = rect, clipFrom = bounds.clipFrom) ?: return true
  return !inRoot.overlaps(Rect(Offset.Zero, root.size.toSize()))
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
 * of [from] and of [clipFrom] up to [to] clip out. The coordinates of a node are inside its
 * modifiers, so the clip of a scrolling parent itself applies only from the parent above it.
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
 * Compares, for each Compose node in view under [rootComponent] that has node info, the node info
 * Compose gives a screen reader with the one [composeNodeInfo] builds, which [OffscreenNodeInfos]
 * uses for the node once it is out of view. They differ if Compose moves a part of its node info
 * out of the method [composeNodeInfo] calls, or if that method can't be called.
 */
internal fun offscreenNodeInfoComparison(
  rootComponent: RoboComponent.Screen,
): AccessibilityLegendOffscreenNodeInfoComparison {
  val decorViews = rootComponent.windows.map { it.first }
  val context = decorViews.firstOrNull()?.context
    ?: return AccessibilityLegendOffscreenNodeInfoComparison(0, emptyList())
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
  return AccessibilityLegendOffscreenNodeInfoComparison(compared, mismatches)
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

/**
 * The Compose roots in [view] and the Views in it, with those in the AndroidViews of a Compose root.
 */
internal fun composeRoots(view: View): List<ViewRootForTest> {
  val children = (view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { composeRoots(group.getChildAt(it)) } }.orEmpty()
  return listOfNotNull(view as? ViewRootForTest) + children
}

/** InvisibleToUser, and HideFromAccessibility, which replaces it since Compose UI 1.8. */
internal val HIDDEN_KEYS = setOf("InvisibleToUser", "HideFromAccessibility")

/**
 * Hidden from screen readers but not its children: hideFromAccessibility or invisibleToUser on a
 * node that doesn't merge them (B9b). Compose hides the children of a node made transparent.
 */
internal fun hidesOnlyItself(node: SemanticsNode): Boolean =
  node.config.any { (key, _) -> key.name in HIDDEN_KEYS } &&
    !node.config.isMergingSemanticsOfDescendants &&
    !isTransparent(node)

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
internal fun uncoveredNodeMismatches(rootComponent: RoboComponent.Screen): List<String> {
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
