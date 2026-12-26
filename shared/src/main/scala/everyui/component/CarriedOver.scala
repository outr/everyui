package everyui.component

import everyui.render.Platform

/** Views that go on where what they are in is taken apart and made again a moment later, as a transcript does with a
  * message's row when the message comes anew from the server: a video playing in it goes on playing, on the one player it
  * had, rather than a second one opening the film from its start.
  *
  * {{{
  *   val film = CarriedOver("film " + message.id, again = (v: VideoView) => v.muted @= quiet()) {
  *     val v = new VideoView
  *     v.source @= address
  *     v
  *   }
  *   box.children += film
  * }}}
  *
  * The first time for a key it is made, and `again` is not run; while that view lives, the same key gives the same view,
  * `again` run on it. Taken apart with what it is in, it is kept for `CarriedOver.moment` seconds first, out of every
  * container, and taken apart then where nothing has asked for it. `dispose()` on the view itself is for good at once. */
object CarriedOver {
  /** How many seconds a view is kept once what it was in is taken apart. */
  val moment: Double = 1.0

  private var held: Map[String, Component] = Map.empty

  /** The view for `key`: a key is one place on the screen (a message's id with what is shown of it), since a view is in
    * one place at a time and goes to whoever asked last. What `make` binds it to is to live as long as the view does, not
    * as long as the row it is first made in; what belongs to the row is given in `again`. */
  def apply[C <: Component](key: String, again: C => Unit = (_: C) => ())(make: => C): C = held.get(key) match {
    case Some(c) if !c.takenApart =>
      c.carriedParks += 1   // (a parting under way is called off)
      val view = c.asInstanceOf[C]
      again(view)
      view
    case _ =>
      val made = Component.heldAside(make)
      made.carried = true
      held = held.updated(key, made)
      made.onDispose(() => if (held.get(key).exists(_ eq made)) held = held - key)
      made
  }

  /** Those in `from`, however deep, taken out of it as it is about to be taken apart, each kept for a moment. */
  private[everyui] def takeOut(from: Container): Unit = if (held.nonEmpty) held.values.foreach { c =>
    if (!c.takenApart && within(c, from)) {
      c.parent().foreach {
        case p: Container => p.children -= c
        case _ => ()
      }
      parks(c)
    }
  }

  private def within(c: Component, from: Container): Boolean = {
    var at = c.parent()
    while (at.nonEmpty && !(at.get eq from)) at = at.get.parent()
    at.nonEmpty
  }

  /** `c`, no longer in what is taken apart: kept for a moment where it is one of these, true then. */
  private[everyui] def parks(c: Component): Boolean = if (!c.carried || c.takenApart) false else {
    c.carriedParks += 1
    val mine = c.carriedParks
    Platform.after(moment, () => if (!c.takenApart && c.carriedParks == mine && c.parent().isEmpty) c.dispose())
    true
  }

  /** How many are alive, for a spec. */
  private[everyui] def alive: Int = held.size
}
