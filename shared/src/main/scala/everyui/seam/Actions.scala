package everyui.seam

import everyui.component.Component
import everyui.menu.MenuItem

/** What can be done to a part, as an ordered list of providers (`ActionProvider`), each giving its actions for the
  * part's context `C`. EveryUI's own (a code block's Copy, a message's Copy) are providers, so an app adds its own
  * among them, takes one away, or puts its first. As a Policy, an instance's list follows the app's until changed.
  *
  * {{{
  *   Transcript.messageActions.add(ActionProvider("share", m => List(Action.now("share", "Share")(() => share(m)))))
  *   Markdown.blockActions.remove("copy.quote")
  * }}} */
final class Actions[C](default: => List[ActionProvider[C]]) {
  /** The providers, in order. */
  val providers: Policy[List[ActionProvider[C]]] = new Policy(default)

  /** `p` put before the provider `before` (at the end where there is none), in place of one already here as its id.
    * The function returned takes it away. */
  def add(p: ActionProvider[C], before: String = ""): () => Unit = {
    providers @= Stack.insert(providers().filterNot(_.id == p.id), p, before)(_.id)
    () => if (providers().exists(_ eq p)) providers @= providers().filterNot(_ eq p)
  }

  /** The provider `id`, taken away. */
  def remove(id: String): Unit = providers @= providers().filterNot(_.id == id)

  /** Every action for `c`, in order. */
  def apply(c: C): List[Action] = {
    var all: List[Action] = Nil
    var left = providers()
    while (left.nonEmpty) {
      all = all ++ left.head.actions(c)
      left = left.tail
    }
    all
  }

  /** The actions for `c` that go in its menu (`Placement.Menu`) as a menu's entries, a rule between one provider's
    * and the next's. */
  def menu(c: C): List[MenuItem] = {
    var entries: List[MenuItem] = Nil
    providers().foreach { p =>
      val mine = p.actions(c).filter(_.placement == Placement.Menu).map(_.toMenuItem)
      if (mine.nonEmpty) entries = (if (entries.isEmpty) mine else (entries :+ MenuItem("", separator = true)) ++ mine)
    }
    entries
  }

  /** `owner`'s actions, following these until changed. */
  def derive(owner: Component): Actions[C] = {
    val a = new Actions[C](providers())
    owner.own(a.providers)
    a
  }
}
