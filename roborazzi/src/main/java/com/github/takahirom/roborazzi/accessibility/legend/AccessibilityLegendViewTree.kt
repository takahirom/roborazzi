package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.RecyclerView
import com.github.takahirom.roborazzi.hasCompose

private fun buildViewTree(view: View, composeHolder: ComposeHolder?): A11yNode? {
  // TalkBack doesn't reach a View with alpha 0 or its descendants, even by scrolling to it. The
  // parent may be a transparent View that is not important for accessibility, which the tree skips.
  if (view.visibility != View.VISIBLE || isTransparent(view)) return null
  if (hasCompose && view is ViewRootForTest) {
    // The root node is never an AndroidView, so it gives one tree at most.
    return buildComposeTree(startNode = view.semanticsOwner.unmergedRootSemanticsNode, outerHolder = composeHolder).singleOrNull()
  }
  // TalkBack reaches a View clipped out of view only when it can scroll the View into view. Where
  // Compose clips the holder of an AndroidView, the Views in it can't see it and tell TalkBack that
  // they are visible, so TalkBack stops at them, though they are not drawn.
  if (isClippedOut(view) && !canScrollIntoView(view, composeHolder)) return null
  val clippedOut = isClippedOut(view) || composeHolder?.clipsOut(rectIn(composeHolder.view, view)) == true
  val location = IntArray(2).also(view::getLocationInWindow)
  // An accessibility node provider can give no node for its View, and then TalkBack reaches
  // neither the View nor what is in it.
  val info = view.createAccessibilityNodeInfo() ?: return null
  if (hasRecyclerView) RecyclerViewItems.addItemInfo(item = view, info = info)
  return A11yNode(
    info = factsOf(info),
    // A View clipped out of view gets empty bounds, as a Compose node does: it is not drawn, and
    // TalkBack scrolls to it or stops at it there.
    bounds = if (clippedOut) {
      Rect()
    } else {
      Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    },
    children = childrenForAccessibility(view).flatMap { viewNodes(it, composeHolder) },
    source = NodeSource.View(
      text = (view as? TextView)?.text,
      labeledBy = if (info.isEditable) labeledBy(view) else null,
    ),
  )
}

/**
 * The nodes [view] gives the tree, wherever it is found: captured, in an AndroidView, or as a
 * child. A View with no size is not visible to the user, and scrolling doesn't give it a size, so
 * TalkBack never moves to it, but its children may be drawn outside of it, and they take its place.
 * [composeHolder] is the AndroidView that [view] is in, if any.
 */
internal fun viewNodes(view: View, composeHolder: ComposeHolder? = null): List<A11yNode> =
  if (view.visibility == View.VISIBLE && (view.width == 0 || view.height == 0)) {
    childrenForAccessibility(view).flatMap { viewNodes(it, composeHolder) }
  } else {
    listOfNotNull(buildViewTree(view, composeHolder))
  }

/**
 * The Compose node of an AndroidView, which places, clips and scrolls its holder [view], where the
 * Views in the holder can't see it. A rect is in the coordinates of [view].
 */
internal interface ComposeHolder {
  val view: View

  /** Compose clips [rect] out of view, or places it out of the screen. */
  fun clipsOut(rect: RectF): Boolean

  /** The View that Compose draws in, whose coordinates the root of Compose has. */
  val composeView: View

  /** The AndroidView that [composeView] is in, if any, as when a ComposeView is in an AndroidView. */
  val outer: ComposeHolder?

  /**
   * Where the parents in Compose that scroll can move [rect], in the coordinates of [composeView],
   * or null if they can't place it. The Views can't see where Compose clips them, so that doesn't
   * matter.
   */
  fun scrollIntoComposeView(rect: RectF): ComposeScroll?
}

/** A [rect] that Compose places, and whether a parent in Compose [scrolls] it there. */
internal class ComposeScroll(val rect: RectF, val scrolls: Boolean)

/** The bounds of [view] in the coordinates of [ancestor], as drawn. */
private fun rectIn(ancestor: View, view: View): RectF {
  val rect = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
  var current = view
  while (current !== ancestor) {
    val parent = current.parent as? View ?: break
    if (!current.matrix.isIdentity) current.matrix.mapRect(rect)
    rect.offset((current.left - parent.scrollX).toFloat(), (current.top - parent.scrollY).toFloat())
    current = parent
  }
  return rect
}

private fun childrenForAccessibility(view: View): List<View> {
  val children = ArrayList<View>()
  if (hasRecyclerView && RecyclerViewItems.isList(view)) {
    RecyclerViewItems.addChildrenForAccessibility(list = view, children = children)
  } else if (view is ViewGroup) {
    view.addChildrenForAccessibility(children)
  }
  return children
}

/** [view] or a View it is in has alpha 0. */
internal fun isTransparent(view: View): Boolean =
  generateSequence(view) { it.parent as? View }.any { it.alpha <= 0f }

/**
 * [view] is shown and has a size, but none of it is in view: an ancestor, such as a scroll view,
 * clips it out.
 */
internal fun isClippedOut(view: View): Boolean {
  if (view.width == 0 || view.height == 0 || !view.isShown) return false
  return !view.getGlobalVisibleRect(Rect())
}

/**
 * Scrolling can bring [view] into view. Going up from [view], a scroll view can move it anywhere
 * in its own bounds along the axes it scrolls on, but not along the other axis, where [view] must
 * be in its bounds. A View that clips its children and doesn't scroll moves nothing, so [view] must
 * be in its bounds on both axes. Between the holder of [composeHolder] and the View that Compose
 * draws in, Compose places and scrolls [view], within the bounds of that View, which clips what is
 * drawn out of it, and from there the Views above do, up to the AndroidView it is in, if any.
 */
internal fun canScrollIntoView(view: View, composeHolder: ComposeHolder? = null): Boolean {
  var holder = composeHolder
  // Where scrolling can put [view], in the coordinates of [current].
  val rect = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
  var current = view
  var scrolls = false
  while (true) {
    if (holder != null && current === holder.view) {
      val placed = holder.scrollIntoComposeView(rect) ?: return false
      rect.set(placed.rect)
      scrolls = scrolls || placed.scrolls
      current = holder.composeView
      if (!rect.intersect(0f, 0f, current.width.toFloat(), current.height.toFloat())) return false
      holder = holder.outer
      continue
    }
    val parent = current.parent as? ViewGroup ?: return scrolls
    if (!current.matrix.isIdentity) current.matrix.mapRect(rect)
    rect.offset((current.left - parent.scrollX).toFloat(), (current.top - parent.scrollY).toFloat())
    val scrollsHorizontally = parent.canScrollHorizontally(1) || parent.canScrollHorizontally(-1)
    val scrollsVertically = parent.canScrollVertically(1) || parent.canScrollVertically(-1)
    if (scrollsHorizontally || scrollsVertically || parent.clipChildren) {
      val width = parent.width.toFloat()
      val height = parent.height.toFloat()
      if (!scrollsHorizontally && (rect.right <= 0 || rect.left >= width)) return false
      if (!scrollsVertically && (rect.bottom <= 0 || rect.top >= height)) return false
      rect.set(
        if (scrollsHorizontally) 0f else rect.left.coerceAtLeast(0f),
        if (scrollsVertically) 0f else rect.top.coerceAtLeast(0f),
        if (scrollsHorizontally) width else rect.right.coerceAtMost(width),
        if (scrollsVertically) height else rect.bottom.coerceAtMost(height),
      )
      scrolls = scrolls || scrollsHorizontally || scrollsVertically
    }
    current = parent
  }
}

/**
 * The text of the View that names [view] with android:labelFor. Like Android, look for it in the
 * subtree of [view] first, then in the subtree of each ancestor in turn, so the nearest one wins.
 */
internal fun labeledBy(view: View): String? {
  if (view.id == View.NO_ID) return null
  fun find(start: View, skip: View?): View? {
    if (start.labelFor == view.id) return start
    if (start !is ViewGroup) return null
    return (0 until start.childCount).map(start::getChildAt)
      .firstNotNullOfOrNull { child -> if (child === skip) null else find(child, skip = null) }
  }
  var start = view
  var skip: View? = null
  while (true) {
    find(start, skip)?.let { label ->
      return label.contentDescription.toLabel() ?: (label as? TextView)?.text.toLabel()
    }
    skip = start
    start = start.parent as? View ?: return null
  }
}

internal val hasRecyclerView = try {
  Class.forName("androidx.recyclerview.widget.RecyclerView")
  true
} catch (e: ClassNotFoundException) {
  false
}

/**
 * RecyclerView makes its items important for accessibility and gives them their position only
 * when it binds them while a screen reader is on, as TalkBack always is. A test binds them with no
 * screen reader on, so this does what RecyclerView would have done then.
 *
 * Only this object refers to RecyclerView, which the app may not have.
 */
internal object RecyclerViewItems {
  fun isList(view: View): Boolean = view is RecyclerView

  /**
   * Like [ViewGroup.addChildrenForAccessibility], with the items RecyclerView makes important. The
   * items are in the order the framework sorts them by where they are, which TalkBack reads, such
   * as from the top for a list laid out from the bottom (E11d).
   */
  fun addChildrenForAccessibility(list: View, children: ArrayList<View>) {
    list as RecyclerView
    // The framework sorts the children of each View, and adds the descendants of a child together.
    val sorted = ArrayList<View>().also(list::addChildrenForAccessibility).map { descendant ->
      generateSequence(descendant) { view -> (view.parent as? View)?.takeIf { it !== list } }.last()
    }.distinct()
    val items = sorted + (0 until list.childCount).map(list::getChildAt).filter { it !in sorted }
    items.forEach { item ->
      if (isImportant(item)) children += item else item.addChildrenForAccessibility(children)
    }
  }

  /** Adds what RecyclerView gives [item] for screen readers to its [info]. */
  fun addItemInfo(item: View, info: AccessibilityNodeInfo) {
    val list = item.parent as? RecyclerView ?: return
    if (isImportant(item)) info.isImportantForAccessibility = true
    if (info.collectionItemInfo != null) return
    val itemInfo = AccessibilityNodeInfoCompat.obtain()
    list.compatAccessibilityDelegate?.itemDelegate?.onInitializeAccessibilityNodeInfo(item, itemInfo)
    info.collectionItemInfo = itemInfo.unwrap().collectionItemInfo
  }

  /** RecyclerView makes an item with the default importance important. */
  private fun isImportant(item: View): Boolean = item.isImportantForAccessibility ||
    item.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
}
