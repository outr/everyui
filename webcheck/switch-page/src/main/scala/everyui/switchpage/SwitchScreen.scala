package everyui.switchpage

import everyui.chat.{ChatEntry, ChatView, Participant}
import everyui.component.{Button, Component, Container, TextView}
import everyui.component.types.TextOverflow
import everyui.font.MaterialIcon
import everyui.kit.{TabGroups, TabsAside}
import everyui.layout.LayoutPass
import everyui.list.{RichList, RichLook, RichSection}
import everyui.tooltip.{RichTip, RichTipLine}
import everyui.tree.{Tree, TreeModel}
import everyui.ui
import reactify.*

/** A screen shaped as Voidcraft's: a rail of workspace tiles, a sidebar shared by every workspace (its name, cut to
  * fit; its conversations, a `RichList` with a tip on every row; its Folders, one `Tree` whose listings are put back
  * as each workspace shows, hidden where it has none), and the workspace's tabs (`TabGroups`, set aside and put back
  * whole), each a kept conversation (`ChatView`) under a title cut to fit, beside an IDE's list of the workspace's
  * files (one `VirtualList` for every workspace, handed its files). A switch (`show`) is the press of a tile: everything
  * kept, nothing waited for. A bar under the tabs moves every frame while `working` (an agent at work), away from the
  * pointer resting on the rail. */
class SwitchScreen {
  val railWidth: Double = 56.0
  val sidebarWidth: Double = 300.0
  private val you = Participant("you", "You")
  private val agent = Participant("agent", "Agent")

  // the workspace shown, and each one's tabs and tree as it was left
  var current: Int = -1
  private var asides: Map[Int, TabsAside[String]] = Map.empty
  private var keptOpen: Map[Int, Set[String]] = Map.empty
  private var chats: Map[String, Component] = Map.empty

  val tiles: Vector[Button] = Workspaces.names.indices.toVector.map { w =>
    val b = new Button(Workspaces.names(w).take(2), () => show(w))
    b.position.left @= 6.0
    b.position.top @= 12.0 + w * 56.0
    b
  }
  tiles.foreach(_.event.pointer.over)
  /** The first two tiles change places, under a pointer resting on one of them (what a still pointer is over follows). */
  def swapTiles(): Unit = {
    val (a, b) = (tiles(0).position.top(), tiles(1).position.top())
    tiles(0).position.top @= b
    tiles(1).position.top @= a
  }
  /** The tiles the pointer is over. */
  def overTiles: Vector[Int] = tiles.indices.toVector.filter(i => tiles(i).event.pointer.over())

  private val rail = new Container {
    size.width @= railWidth
    size.height := ui.size.height()
    children ++= tiles
  }

  private val heading = new TextView {
    content @= ""
    font.size @= 16.0
    textOverflow @= TextOverflow.Ellipsis
    maxWidth @= sidebarWidth - 24.0
  }
  heading.position.left @= 12.0
  heading.position.top @= 12.0

  private val sections: Var[Vector[RichSection[Talk]]] = Var(Vector.empty)
  private val list = new RichList[Talk](sections, _.id, t => RichLook(t.title, Some(t.last),
    who = Some(Participant(t.persona.toLowerCase, t.persona)), time = Some(t.time), count = t.unread,
    unread = t.unread > 0, tip = Some(_ => new RichTip(t.title, None, List(RichTipLine(MaterialIcon.Chat,
      t.persona + ": " + t.last)), footer = Some("In " + Workspaces.names(math.max(0, t.workspace)))))), search = false)
  list.position.top @= 44.0
  list.size.width @= sidebarWidth
  list.size.height := ui.size.height() * 0.6

  private val model = new TreeModel[Entry](_.path)
  private val tree = new Tree[Entry](model, _.name)
  tree.position.top := list.position.top() + list.size.height()
  tree.size.width @= sidebarWidth
  tree.size.height := ui.size.height() - tree.position.top()

  private val sidebar = new Container {
    size.width @= sidebarWidth
    size.height := ui.size.height()
    children ++= List(heading, list, tree)
  }
  sidebar.position.left @= railWidth

  // the workspace's files, as an IDE lists them beside its tabs: one list for every workspace, handed its files
  val ideWidth: Double = 320.0
  private val files: Var[Vector[Entry]] = Var(Vector.empty)
  private val ide = everyui.list.VirtualList.text[Entry](files, _.path, e => e.name + " — " + e.path)
  ide.position.left := ui.size.width() - ideWidth
  ide.size.width @= ideWidth
  ide.size.height := ui.size.height()

  val tabs: TabGroups[String] = new TabGroups[String](k => k, k => chat(k), k => k)
  tabs.position.left @= railWidth + sidebarWidth
  tabs.size.width := ui.size.width() - railWidth - sidebarWidth - ideWidth
  tabs.size.height := ui.size.height()

  // an agent at work in the main area, its bar moved every frame, away from the pointer resting on the rail
  private val bar = new Container {
    size.height @= 3.0
    size.width @= 0.0
    backgroundColor @= everyui.Color.fromHex("#3d7bfd")
  }
  bar.position.left @= railWidth + sidebarWidth
  bar.position.top := ui.size.height() - 3.0
  private var phase = 0
  private var workingNow = false
  private def work(): Unit = if (workingNow) {
    phase = (phase + 1) % 240
    bar.size.width @= tabs.size.width() * phase / 240.0
    everyui.render.Platform.nextFrame(() => work())
  }
  /** The bar moved every frame from now (`on`), or still. */
  def working(on: Boolean): Unit = if (on != workingNow) {
    workingNow = on
    if (on) work()
  }

  ui.children ++= List(rail, sidebar, tabs, ide, bar)

  /** Workspace `w` shown, as a tile's press shows it: what shows set aside, `w`'s put back (made the first time). */
  def show(w: Int): Unit = if (w != current) LayoutPass.batch {
    if (current >= 0) {
      asides = asides.updated(current, tabs.setAside())
      keptOpen = keptOpen.updated(current, tree.expanded())
    }
    asides.get(w) match {
      case Some(a) =>
        asides = asides - w
        tabs.putBack(a)
      case None => Workspaces.tabsOf(w).foreach(k => tabs.open(k, focus = false))
    }
    heading.content @= Workspaces.names(w) + " workspace, with a name long enough to be cut short"
    val talks = Workspaces.talksOf(w)
    sections @= Vector(RichSection("unread", "Unread", talks.filter(_.unread > 0)),
      RichSection("recent", "Recent", talks.filter(_.unread == 0)))
    // the tree's listings put back, then what was open, as Voidcraft's FileTree.load does
    val (roots, listed, open) = Workspaces.foldersOf(w)
    model.batch {
      model.clear()
      model.setChildren(None, roots)
      listed.foreach { case (p, cs) => model.setChildren(Some(p), cs) }
    }
    tree.expanded @= keptOpen.getOrElse(w, open)
    tree.visible @= roots.nonEmpty
    files @= listed.flatMap(_._2) ++ Workspaces.filesOf(w)
    current = w
  }

  /** Two dozen tabs more opened in the workspace shown, more than its strip shows: its strip scrolls, with no
    * scrollbar over the tabs, and its "▾" lists them. */
  def manyTabs(): Unit = (0 until 24).foreach(i => tabs.open("extra-" + i.toString, focus = false))

  // a tab's kept conversation under its title, cut to fit
  private def chat(k: String): Component = chats.getOrElse(k, {
    val title = new TextView {
      content @= k + ": a conversation whose title runs on well past the width of its tab's box"
      font.size @= 15.0
      textOverflow @= TextOverflow.Ellipsis
    }
    title.position.left @= 16.0
    title.position.top @= 10.0
    val entries = Var[Vector[ChatEntry]]((0 until 24).toVector.map { i =>
      ChatEntry.message(k + "-" + i.toString, if (i % 2 == 0) you else agent, self = i % 2 == 0,
        "Message " + i.toString + " of " + k + ": the reconnect policy waits longer each time, up to thirty seconds, " +
          "with some jitter so a fleet of clients does not come back together and hammer the server it lost.",
        Some(1790000000000L + i.toLong * 60000L))
    })
    val view = new ChatView(entries)
    view.position.top @= 40.0
    val c = new Container {
      children ++= List(title, view)
    }
    c.size.width := tabs.size.width()
    c.size.height := tabs.size.height() - 40.0
    title.maxWidth := c.size.width() - 32.0
    view.size.width := c.size.width()
    view.size.height := c.size.height() - 40.0
    chats = chats.updated(k, c)
    c
  })
}
