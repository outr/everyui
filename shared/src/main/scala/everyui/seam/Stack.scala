package everyui.seam

import everyui.component.Component

/** An ordered set of places for content around a part (what is over a message's bubble, under it, the chips before
  * a composer's field), in the order they show, which is the order the focus goes through them. EveryUI's own are
  * items too, so the app can take one away, put its own before one, or reorder them. As a Policy, an instance's list
  * follows the app's until it is changed.
  *
  * {{{
  *   MessageView.under.add(StackItem("reactions", m => reactions(m)), before = "replies")
  *   MessageView.under.remove("direction")
  * }}} */
final class Stack[C](default: => List[StackItem[C]]) {
  /** The places, in order. */
  val items: Policy[List[StackItem[C]]] = new Policy(default)

  /** `item` put before the place `before` (at the end where there is none), in place of one already here as its id.
    * The function returned takes it away. */
  def add(item: StackItem[C], before: String = ""): () => Unit = {
    items @= Stack.insert(items().filterNot(_.id == item.id), item, before)(_.id)
    () => if (items().exists(_ eq item)) items @= items().filterNot(_ eq item)
  }

  /** The place `id`, taken away. */
  def remove(id: String): Unit = items @= items().filterNot(_.id == id)

  /** What each place shows for `c`, in order. */
  def views(c: C): List[Component] = {
    // no closure over `shown`: a captured var is a box made at every call, which only the JIT's escape analysis takes
    // away, and only once it has compiled this (not yet, on a busy machine)
    var shown: List[Component] = Nil
    var left = items()
    while (left.nonEmpty) {
      left.head.view(c) match {
        case Some(v) => shown = v :: shown
        case None =>
      }
      left = left.tail
    }
    shown.reverse
  }

  /** A stack of `owner`'s that follows this one until it is changed. */
  def derive(owner: Component): Stack[C] = {
    val s = new Stack[C](items())
    owner.own(s.items)
    s
  }
}

object Stack {
  /** `item` in `list` before the one whose id (`id`) is `before`, or at the end where none is. */
  def insert[A](list: List[A], item: A, before: String)(id: A => String): List[A] = {
    val at = if (before.isEmpty) -1 else list.indexWhere(a => id(a) == before)
    if (at < 0) list :+ item else list.take(at) ++ (item :: list.drop(at))
  }
}
