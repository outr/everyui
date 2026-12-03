package everyui.seam

import everyui.event.KeyEvent
import everyui.keymap.{Chord, Command}
import reactify.Var

/** A component kind's keys as commands (`KeyCommand`), app-wide on its companion and derived for each instance, which
  * an app rebinds or unbinds for every one of the kind or for one alone. A key on a component with the focus goes to
  * its keys first (`Component.keysFor`), then to what it keeps itself, and, where nothing there takes it, to the keys
  * of the components it is in, the nearest first; an app's shortcuts (`Keymap`: a dialog's layer, the screen's, the
  * global ones) come before them all.
  *
  * {{{
  *   object Board { val keys: Keys[Board] = Keys(KeyCommand[Board]("board.flip", () => "Flip", List(Chord("F")),
  *     b => Some(() => b.flip()))) }
  *   class Board extends Container {
  *     val keys: Keys[Board] = Board.keys.derive()
  *     override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  *   }
  *   Board.keys.rebind("board.flip", Chord("R"))    // every board
  *   board.keys.unbind("board.flip")                // this one: F passes on
  * }}} */
class Keys[C](parent: Option[Keys[C]]) {
  /** The commands added here, in the order they are asked; a derived one's come before its parent's. */
  val commands: Var[List[KeyCommand[C]]] = Var(Nil)
  /** The chords given here for a command by its id, in place of its parent's or its own: none, where it is unbound. */
  val bound: Var[Map[String, List[Chord]]] = Var(Map.empty)

  /** `c` added, in place of one already here as its id. */
  def add(c: KeyCommand[C]): Unit = commands @= commands().filterNot(_.id == c.id) :+ c

  /** The command `id`, taken away from here (a parent's stays). */
  def remove(id: String): Unit = commands @= commands().filterNot(_.id == id)

  /** The command `id` run by `chords` here from now on, in place of what ran it. */
  def rebind(id: String, chords: Chord*): Unit = bound @= bound().updated(id, chords.toList)

  /** The command `id` run by no key here: its keys pass on. */
  def unbind(id: String): Unit = rebind(id)

  /** The command `id` run by what it was before it was rebound or unbound here. */
  def reset(id: String): Unit = bound @= bound() - id

  /** The chords that run the command `id` here: as rebound here, else as the parent has them, else its own. */
  def chords(id: String): List[Chord] = all.find(_.id == id) match {
    case Some(c) => chordsOf(c)
    case None => Nil
  }

  // the chords that run `c` here: as rebound here, else as the parent has them, else its defaults
  private def chordsOf(c: KeyCommand[C]): List[Chord] = bound().get(c.id) match {
    case Some(chords) => chords
    case None => parent match {
      case Some(p) => p.chordsOf(c)
      case None => c.defaults
    }
  }

  /** Every command, this one's first and then its parent's that it does not replace. */
  def all: List[KeyCommand[C]] = parent match {
    case Some(p) =>
      val mine = commands()
      if (mine.isEmpty) p.all else mine ++ p.all.filterNot(c => mine.exists(_.id == c.id))
    case None => commands()
  }

  /** What `e` does on `ctx`: the first command one of whose chords it is and that applies there. */
  def find(e: KeyEvent, ctx: C): Option[() => Unit] = {
    var found: Option[() => Unit] = None
    var left = all
    while (found.isEmpty && left.nonEmpty) {
      val c = left.head
      if (Keys.any(chordsOf(c), e) && c.when()) found = c.run(ctx)
      left = left.tail
    }
    found
  }

  /** `find` among the commands `among` takes alone: a screen's keys but its Back (`UIScreen.keys`), heard last. */
  def findAmong(e: KeyEvent, ctx: C, among: KeyCommand[C] => Boolean): Option[() => Unit] = {
    var found: Option[() => Unit] = None
    var left = all
    while (found.isEmpty && left.nonEmpty) {
      val c = left.head
      if (among(c) && Keys.any(chordsOf(c), e) && c.when()) found = c.run(ctx)
      left = left.tail
    }
    found
  }

  /** Every command here that applies (`KeyCommand.when`) and has a chord, as a keymap command run on `ctx`: for a list of
    * shortcuts (`Keymap.listed`), a command palette. Made as it is asked. */
  def listed(ctx: C): List[Command] = all.filter(c => c.when() && chordsOf(c).nonEmpty)
    .map(c => new Command(c.id, c.label(), chordsOf(c), () => c.run(ctx).foreach(f => f())))

  /** An instance's keys, following these: rebound or unbound there alone, or as these are where they are not. It
    * listens to nothing, so it holds nothing once its component is gone. */
  def derive(): Keys[C] = new Keys[C](Some(this))
}

object Keys {
  /** Whether `e` is one of `chords`. */
  def any(chords: List[Chord], e: KeyEvent): Boolean = {
    var left = chords
    while (left.nonEmpty && !left.head.matches(e)) left = left.tail
    left.nonEmpty
  }

  /** A kind's keys, these commands to begin with. */
  def apply[C](commands: KeyCommand[C]*): Keys[C] = {
    val k = new Keys[C](None)
    k.commands @= commands.toList
    k
  }
}
