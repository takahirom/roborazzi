package com.github.takahirom.roborazzi

import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.RecyclerView

internal fun buildViewTree(view: View): A11yNode? {
  // TalkBack doesn't reach a View with alpha 0 or its descendants, even by scrolling to it. The
  // parent may be a transparent View that is not important for accessibility, which the tree skips.
  if (view.visibility != View.VISIBLE || isTransparent(view)) return null
  if (hasCompose && view is ViewRootForTest) {
    return buildComposeTree(startNode = view.semanticsOwner.unmergedRootSemanticsNode)
  }
  val clippedOut = isClippedOut(view)
  // TalkBack reaches a View clipped out of view only when it can scroll the View into view.
  if (clippedOut && !canScrollIntoView(view)) return null
  val location = IntArray(2).also(view::getLocationInWindow)
  // An accessibility node provider can give no node for its View, and then TalkBack reaches
  // neither the View nor what is in it.
  val info = view.createAccessibilityNodeInfo() ?: return null
  if (hasRecyclerView) RecyclerViewItems.addItemInfo(item = view, info = info)
  return A11yNode(
    info = factsOf(info),
    // A View clipped out of a scroll view gets empty bounds, as a Compose node does: TalkBack
    // scrolls to it.
    bounds = if (clippedOut) {
      Rect()
    } else {
      Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    },
    children = childrenForAccessibility(view).flatMap(::nodesOf),
    source = NodeSource.View(
      text = (view as? TextView)?.text,
      labeledBy = if (info.isEditable) labeledBy(view) else null,
    ),
  )
}

/**
 * The nodes [view] gives its parent. A View with no size is not visible to the user, and scrolling
 * doesn't give it a size, so TalkBack never moves to it, but its children may be drawn outside of
 * it, and they take its place.
 */
private fun nodesOf(view: View): List<A11yNode> =
  if (view.visibility == View.VISIBLE && (view.width == 0 || view.height == 0)) {
    childrenForAccessibility(view).flatMap(::nodesOf)
  } else {
    listOfNotNull(buildViewTree(view))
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
 * A scroll view [view] is in can scroll it into view. Scrolling moves [view] only along the axes
 * the scroll view scrolls on, so [view] must be in view on the other axis, in the scroll view and
 * in the part of the scroll view that is in view. A View between them that clips its children and
 * doesn't scroll keeps [view] out of view if [view] is outside of it. When none of the scroll view
 * is in view, another scroll view must scroll it into view first.
 */
internal fun canScrollIntoView(view: View): Boolean {
  for (ancestor in generateSequence(view.parent as? ViewGroup) { it.parent as? ViewGroup }) {
    val rect = rectIn(ancestor = ancestor, view = view)
    val scrollsHorizontally = ancestor.canScrollHorizontally(1) || ancestor.canScrollHorizontally(-1)
    val scrollsVertically = ancestor.canScrollVertically(1) || ancestor.canScrollVertically(-1)
    if (scrollsHorizontally || scrollsVertically) {
      val inScrollView = (scrollsHorizontally || rect.right > 0 && rect.left < ancestor.width) &&
        (scrollsVertically || rect.bottom > 0 && rect.top < ancestor.height)
      if (!inScrollView) return false
      val shown = Rect()
      if (!ancestor.getGlobalVisibleRect(shown)) return canScrollIntoView(ancestor)
      val root = view.rootView as? ViewGroup ?: return true
      val inRoot = rectIn(ancestor = root, view = view)
      return (scrollsHorizontally || inRoot.right > shown.left && inRoot.left < shown.right) &&
        (scrollsVertically || inRoot.bottom > shown.top && inRoot.top < shown.bottom)
    }
    if (ancestor.clipChildren && !RectF.intersects(rect, RectF(0f, 0f, ancestor.width.toFloat(), ancestor.height.toFloat()))) {
      return false
    }
  }
  return false
}

/**
 * Where [view] is drawn in the visible area of [ancestor], with the transformations of the Views
 * between them, such as a translation, as Android works out the visible rectangle.
 */
internal fun rectIn(ancestor: ViewGroup, view: View): RectF {
  val rect = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
  var current = view
  while (current !== ancestor) {
    if (!current.matrix.isIdentity) current.matrix.mapRect(rect)
    val parent = current.parent as ViewGroup
    rect.offset((current.left - parent.scrollX).toFloat(), (current.top - parent.scrollY).toFloat())
    current = parent
  }
  return rect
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
      return (label.contentDescription ?: (label as? TextView)?.text).toLabel()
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

  /** Like [ViewGroup.addChildrenForAccessibility], with the items RecyclerView makes important. */
  fun addChildrenForAccessibility(list: View, children: ArrayList<View>) {
    list as RecyclerView
    (0 until list.childCount).map(list::getChildAt).forEach { item ->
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
