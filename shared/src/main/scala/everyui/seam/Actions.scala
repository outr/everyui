package everyui.seam

import everyui.component.Component
import everyui.menu.MenuItem

/** What can be done to a part, as an ordered list of providers (`ActionProvider`), each giving its actions for the
  * part's context `C`. EveryUI's own (a code block's Copy, a message's Copy) are providers, so an app adds its own
  * among them, takes one away, or puts its first. As a Policy, an instance's list follows the app's until changed.
  *
  * Where each is offered is one rule for every list (`Placement`, `placeOf`): where the action says, else in the menu
  * where its provider's id starts "menu.", else where this list puts its actions (`natural`: beside a message, in a
  * block's corner, in the "+" menu, on a paused queue's line, on a queued message's chip).
  *
  * {{{
  *   Transcript.messageActions.add(ActionProvider("share", m => List(Action.now("share", "Share")(() => share(m)))))
  *   Markdown.blockActions.remove("copy.quote")
  * }}} */
final class Actions[C](default: => List[ActionProvider[C]], val natural: Placement = Placement.Menu) {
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

  /** Where `a`, one of provider `p`'s, is offered: where it says (`Action.placement`), else in the menu where `p`'s id
    * starts "menu." (`Actions.inMenu`), else where this list puts its actions (`natural`). Never `Default`. */
  def placeOf(p: ActionProvider[C], a: Action): Placement =
    if (a.placement != Placement.Default) a.placement
    else if (Actions.inMenu(p.id)) Placement.Menu
    else if (natural == Placement.Default) Placement.Menu
    else natural

  /** The actions for `c` that are shown on its part (`Inline` or `Hover`, `placeOf`), in order. */
  def shown(c: C): List[Action] =
    providers().flatMap(p => p.actions(c).filter(a => placeOf(p, a) != Placement.Menu))

  /** The actions for `c` that go in its menu (`Menu`, `placeOf`), a list for each provider that gives any. */
  def menuGroups(c: C): List[List[Action]] =
    providers().map(p => p.actions(c).filter(a => placeOf(p, a) == Placement.Menu)).filter(_.nonEmpty)

  /** The actions for `c` that go in its menu (`menuGroups`) as a menu's entries, a rule between one provider's and the
    * next's. */
  def menu(c: C): List[MenuItem] = Actions.entries(menuGroups(c))

  /** `owner`'s actions, following these until changed, offered where these are. */
  def derive(owner: Component): Actions[C] = {
    val a = new Actions[C](providers(), natural)
    owner.own(a.providers)
    a
  }
}

object Actions {
  /** Whether a provider of id `id` gives its part's menu, where its actions do not say otherwise: its id starts
    * "menu.". */
  def inMenu(id: String): Boolean = id.startsWith("menu.")

  /** `groups` of actions as a menu's entries, a rule between one group and the next. */
  def entries(groups: List[List[Action]]): List[MenuItem] = {
    var out: List[MenuItem] = Nil
    groups.foreach { g =>
      val mine = g.map(_.toMenuItem)
      if (mine.nonEmpty) out = if (out.isEmpty) mine else (out :+ MenuItem.separator) ++ mine
    }
    out
  }
}
