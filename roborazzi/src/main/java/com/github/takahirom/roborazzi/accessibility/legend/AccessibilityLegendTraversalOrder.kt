package com.github.takahirom.roborazzi.accessibility.legend

/**
 * The order TalkBack reads the nodes under [trees] in, as the place of each [A11yNode.key].
 *
 * Compose gives a [A11yNode.traversalBefore] link only to the nodes it takes as elements, so the
 * links alone don't place every focus stop. This does what TalkBack does with them, in
 * OrderedTraversalController: start from the tree, and for each linked node in tree order, put the
 * node with its descendants in the place of its target, and the target under it as its last child.
 * What has no link moves with the node it is in, or stays where it is.
 */
internal fun talkBackOrder(trees: List<A11yNode>): Map<Any, Int> {
  val root = OrderNode(key = Any(), traversalBefore = null)
  val nodes = LinkedHashMap<Any, OrderNode>()
  fun add(node: A11yNode, parent: OrderNode) {
    val orderNode = OrderNode(key = node.key, traversalBefore = node.traversalBefore)
    nodes[node.key] = orderNode
    orderNode.parent = parent
    parent.children += orderNode
    node.children.forEach { add(it, orderNode) }
  }
  trees.forEach { add(it, root) }
  nodes.values.forEach { node -> nodes[node.traversalBefore]?.let(node::moveBefore) }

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

private class OrderNode(val key: Any, val traversalBefore: Any?) {
  var parent: OrderNode? = null
  val children = mutableListOf<OrderNode>()

  fun moveBefore(target: OrderNode) {
    if (target.isIn(this)) return
    // The nodes already put before this one, which has become the last child of the nearest, move
    // with it.
    var moved = this
    while (true) moved = moved.parent?.takeIf { it.traversalBefore == moved.key } ?: break
    val newParent = target.parent ?: return
    if (newParent.isIn(moved)) return
    moved.parent?.children?.remove(moved)
    newParent.children[newParent.children.indexOf(target)] = moved
    moved.parent = newParent
    children += target
    target.parent = this
  }

  private fun isIn(node: OrderNode): Boolean = generateSequence(this) { it.parent }.any { it === node }
}
