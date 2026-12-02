package everyui.seam

import everyui.component.Component

/** What is drawn for one part of a component (a message's bubble, a table's cell, a menu's row, a tab), replaceable
  * or decorated. `C` is the part's context, which carries the item itself, so a new look reads the app's own data from
  * it and needs no new field. EveryUI's own drawing is the default `render`; an app replaces it, or decorates what it
  * draws (`decorate`: wrapped, marked, changed), keeping EveryUI's.
  *
  * The companion's Part is the app's (`Transcript.parts.message`); an instance derives its own from it (`derive`),
  * which follows the app's until it is given its own `render`, and draws the app's decorators and then its own.
  *
  * {{{
  *   Transcript.parts.message.decorate("rail") { (m, drawn) => Rail(m.entry, drawn) }   // every transcript
  *   transcript.parts.message.render @= (m => MyBubble(m))                               // this one
  * }}} */
final class Part[C](default: => (C => Component), decorated: => List[Decorator[C]] = Nil) {
  /** What is drawn for the part: EveryUI's own, or the app's from its parent, until it is set. */
  val render: Policy[C => Component] = new Policy(default)
  /** This one's own decorators, in order (EveryUI's own first, `decorated`, where it has some: a message's rail); a
    * derived part's come after its parent's. */
  val decorators: Policy[List[Decorator[C]]] = new Policy(decorated)
  private var parent: Option[Part[C]] = None

  /** `f` applied to what is drawn, after the decorators before it; one already here as `id` is replaced, keeping its
    * place, and a derived part's in place of its parent's of the same id (one instance draws the app's rail its own
    * way, or not at all with `(_, drawn) => drawn`). The function returned takes it away. */
  def decorate(id: String)(f: (C, Component) => Component): () => Unit = {
    val d = Decorator(id, f)
    val now = decorators()
    decorators @= (if (now.exists(_.id == id)) now.map(o => if (o.id == id) d else o) else now :+ d)
    () => if (decorators().exists(_ eq d)) decorators @= decorators().filterNot(_ eq d)
  }

  /** The decorator `id`, taken away. */
  def remove(id: String): Unit = decorators @= decorators().filterNot(_.id == id)

  /** Every decorator drawn, in order: the parent's (this one's own in place of one of the same id), then the rest of
    * this one's own. */
  def all: List[Decorator[C]] = parent match {
    case Some(p) =>
      val mine = decorators()
      if (mine.isEmpty) p.all
      else {
        val theirs = p.all
        theirs.map(d => mine.find(_.id == d.id).getOrElse(d)) ++ mine.filterNot(o => theirs.exists(_.id == o.id))
      }
    case None => decorators()
  }

  /** What is drawn for `c`: `render`'s, then each decorator in order. */
  def apply(c: C): Component = {
    var drawn = render()(c)
    var left = all
    while (left.nonEmpty) {
      drawn = left.head.f(c, drawn)
      left = left.tail
    }
    drawn
  }

  /** EveryUI's own drawing again (or the parent's), and of this one's decorators only EveryUI's own. */
  def reset(): Unit = {
    render.reset()
    decorators.reset()
  }

  /** A part of `owner`'s that follows this one: its `render` until set, and its decorators before its own. */
  def derive(owner: Component): Part[C] = {
    val p = new Part[C](render())
    p.parent = Some(this)
    owner.own(p.render)
    p
  }
}
