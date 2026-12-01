package everyui.markdown

import everyui.component.{Component, Container}
import reactify.*

/** How wide the blocks in `groups` would be drawn on their own (see `MarkdownView.natural`): the widest, past `extra`,
  * or none where one takes all the width there is. Kept as it changes by hearing each block's own width and what each
  * group holds, rather than by one value reading them all: that kept a set of everything it read, as many as the
  * blocks, made again at every token of an answer streaming in. `follow` hears the blocks as they now are: those heard
  * already, in the order they were, kept as they are, so a block added at the end (an answer going on) is the one
  * heard anew. */
private[markdown] final class NaturalWidth(owner: Component, groups: () => Vector[Container], extra: Double) {
  /** The widest, as the blocks say now. */
  val width: Var[Option[Double]] = owner.own(Var[Option[Double]](None))
  // the blocks heard, in order across the groups, and what lets go of each (null for one whose width does not change);
  // the groups whose children are heard (as long as they live)
  private var heardBlocks: Vector[Component] = Vector.empty
  private var stops: Vector[() => Unit] = Vector.empty
  private var held: Vector[Container] = Vector.empty

  /** The blocks heard as they are now (one added or gone), and the widest worked out again. */
  def follow(): Unit = {
    val all = groups()
    // (the place in the blocks heard: those that are as they were kept, from the first that is not heard anew)
    var k = 0
    var g = 0
    while (g < all.size) {
      val group = all(g)
      if (!held.exists(_ eq group)) {
        held = held :+ group
        group.children.attach(_ => follow())
      }
      val blocks = group.children.get
      var i = 0
      while (i < blocks.size) {
        val block = blocks(i)
        if (!(k < heardBlocks.size && (heardBlocks(k) eq block))) {
          cut(k)
          heardBlocks = heardBlocks :+ block
          stops = stops :+ hear(block)
        }
        k += 1
        i += 1
      }
      g += 1
    }
    cut(k)
    again()
  }

  // `block`'s width heard, and what lets go of it: null where it has none that changes
  private def hear(block: Component): () => Unit = MarkdownBlocks.naturalOf(block) match {
    case Some(v) =>
      val r = v.attach(_ => again())
      () => v.reactions -= r
    case None => null
  }

  // the blocks heard from `k` on let go
  private def cut(k: Int): Unit = if (k < heardBlocks.size) {
    var j = k
    while (j < stops.size) {
      if (stops(j) != null) stops(j)()
      j += 1
    }
    heardBlocks = heardBlocks.take(k)
    stops = stops.take(k)
  }

  // the widest worked out again, from what each block says now
  private def again(): Unit = {
    val all = groups()
    var widest = 0.0
    var whole = false
    var g = 0
    while (!whole && g < all.size) {
      val blocks = all(g).children.get
      var i = 0
      while (!whole && i < blocks.size) {
        MarkdownBlocks.naturalNow(blocks(i)) match {
          case Some(w) => widest = math.max(widest, w)
          case None => whole = true
        }
        i += 1
      }
      g += 1
    }
    val now = if (whole) None else Some(widest + extra)
    if (now != width.get) width @= now
  }
}
