package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect

/**
 * The order TalkBack reads the nodes under [trees] in, as the place of each [A11yNode.key].
 *
 * Compose gives a [A11yNode.traversalBefore] link only to the nodes it takes as elements, so the
 * links alone don't place every focus stop. This does what TalkBack does with them, in
 * OrderedTraversalController: start from the tree, and for each linked node in tree order, put the
 * node with its descendants in the place of its target, and the target under it as its last child.
 * A node with only a [A11yNode.traversalAfter] link goes under its target as the last child.
 * What has no link moves with the node it is in, or stays where it is. The siblings of the tree are
 * in the order of [ContentOrder] before that.
 */
internal fun talkBackOrder(trees: List<A11yNode>): Map<Any, Int> {
  val root = OrderNode(key = Any(), traversalBefore = null, traversalAfter = null)
  val nodes = LinkedHashMap<Any, OrderNode>()
  val contentOrder = ContentOrder()
  fun add(node: A11yNode, parent: OrderNode) {
    val orderNode = OrderNode(node.key, node.traversalBefore, node.traversalAfter)
    nodes[node.key] = orderNode
    orderNode.parent = parent
    parent.children += orderNode
    contentOrder.sorted(node.children, inContainer = isContainer(node)).forEach { add(it, orderNode) }
  }
  contentOrder.sorted(trees, inContainer = false).forEach { add(it, root) }
  nodes.values.forEach { node ->
    if (node.traversalBefore != null) {
      nodes[node.traversalBefore]?.let(node::moveBefore)
    } else {
      nodes[node.traversalAfter]?.let(node::moveAfter)
    }
  }

  // Not recursive: each move puts the target one level deeper, so a long screen is a deep tree.
  val order = mutableMapOf<Any, Int>()
  val left = ArrayDeque(listOf(root))
  while (left.isNotEmpty()) {
    val node = left.removeLast()
    order[node.key] = order.size
    node.children.asReversed().forEach(left::addLast)
  }
  return order
}

private class OrderNode(val key: Any, val traversalBefore: Any?, val traversalAfter: Any?) {
  var parent: OrderNode? = null
  val children = mutableListOf<OrderNode>()

  fun moveBefore(target: OrderNode) {
    if (target.isIn(this)) return
    val moved = withNodesPutBefore()
    val newParent = target.parent ?: return
    if (newParent.isIn(moved)) return
    moved.parent?.children?.remove(moved)
    newParent.children[newParent.children.indexOf(target)] = moved
    moved.parent = newParent
    children += target
    target.parent = this
  }

  fun moveAfter(target: OrderNode) {
    if (target.isIn(this)) return
    val moved = withNodesPutBefore()
    if (target.isIn(moved)) return
    moved.parent?.children?.remove(moved)
    target.children += moved
    moved.parent = target
  }

  /** The nodes already put before this one move with it: it is the last child of the nearest. */
  private fun withNodesPutBefore(): OrderNode {
    var moved = this
    while (true) moved = moved.parent?.takeIf { it.traversalBefore == moved.key } ?: return moved
  }

  private fun isIn(node: OrderNode): Boolean = generateSequence(this) { it.parent }.any { it === node }
}

/**
 * The order TalkBack reads siblings in, as ReorderedChildrenIterator of TalkBack does. It takes a
 * layout it doesn't stop at to be where its content is. So of two ComposeViews over each other, it
 * reads the one whose content starts higher first (F5c), and of two next to each other, it reads the
 * right one first when the content of the left one starts below all of it (F5d).
 */
private class ContentOrder {
  private val contentBounds = mutableMapOf<Any, Rect>()

  fun sorted(siblings: List<A11yNode>, inContainer: Boolean): List<A11yNode> {
    val nodes = siblings.toMutableList()
    for (index in nodes.lastIndex - 1 downTo 0) {
      val node = nodes[index]
      if (contentBounds(node, inContainer) == node.bounds) continue
      var next = index + 1
      while (next < nodes.size && isReadAfter(node, nodes[next], inContainer)) {
        nodes[next - 1] = nodes[next]
        nodes[next] = node
        next++
      }
    }
    return nodes
  }

  // TalkBack swaps two layouts only when their own bounds are in the order they are in now.
  private fun isReadAfter(node: A11yNode, next: A11yNode, inContainer: Boolean): Boolean =
    compare(contentBounds(node, inContainer), contentBounds(next, inContainer)) > 0 &&
      compare(node.bounds, next.bounds) < 0

  // A row of a list is a stop even when it isn't clickable, so it is where its own bounds are (F5f).
  private fun contentBounds(node: A11yNode, inContainer: Boolean): Rect = contentBounds.getOrPut(node.key) {
    // TalkBack takes a node that isn't visible, such as a transparent title, to be nowhere (F5g).
    if (!node.info.isVisibleToUser) return@getOrPut Rect()
    val content = if (isStop(node, inContainer)) emptyList() else {
      node.children.map { contentBounds(it, inContainer = isContainer(node)) }.filterNot { it.isEmpty }
    }
    if (content.isEmpty()) return@getOrPut node.bounds
    Rect(
      maxOf(node.bounds.left, content.minOf { it.left }),
      maxOf(node.bounds.top, content.minOf { it.top }),
      minOf(node.bounds.right, content.maxOf { it.right }),
      minOf(node.bounds.bottom, content.maxOf { it.bottom }),
    )
  }

  /** Above 0 when [a] is read after [b]: below it, or else more to the right, or lower. */
  private fun compare(a: Rect, b: Rect): Int = when {
    a.isEmpty || b.isEmpty -> -1
    a.bottom <= b.top -> -1
    a.top >= b.bottom -> 1
    a.left != b.left -> a.left - b.left
    a.top != b.top -> a.top - b.top
    a.height() != b.height() -> b.height() - a.height()
    a.width() != b.width() -> b.width() - a.width()
    else -> -1
  }
}
