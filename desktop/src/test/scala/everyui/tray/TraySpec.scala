package everyui.tray

import everyui.{Color, FxSpec}
import everyui.menu.MenuItem
import reactify.*

import java.util.concurrent.{CompletableFuture, ConcurrentLinkedQueue, TimeUnit}

/** The tray on a bus of the spec's own, with a panel's watcher, a panel and a notification server played by
  * connections of the spec's: none without a watcher; an icon registered, read, badged and told to look at; its menu
  * laid out, chosen from, updated in place and laid out again; registered again as a new watcher starts; and a
  * notification's action run. Nothing reaches the desktop's own session. */
class TraySpec extends FxSpec {
  private lazy val bus = new PrivateBus
  private val registered = new ConcurrentLinkedQueue[String]()
  private val signals = new ConcurrentLinkedQueue[DBusMessage]()

  override def beforeAll(): Unit = {
    super.beforeAll()
    Tray.busPath = Some(bus.path)
  }

  override def afterAll(): Unit = {
    Tray.busPath = None
    bus.stop()
    super.afterAll()
  }

  // `name` taken by `c`, not queued: a panel that starts again finds its name free (`free`), or is told it is not
  private def own(c: DBusConnection, name: String): Unit =
    c.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su", List(name, 4))
      .flatMap(_.body.headOption) shouldBe Some(1)

  // whether `name` has no owner: a connection closed is let go by the bus a moment later, not as it closes
  private def free(name: String): Boolean = !panel.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus,
    "NameHasOwner", "s", List(name)).flatMap(_.body.headOption).contains(true)

  // a panel's watcher: it takes the name, and keeps each item registered with it
  private def watcher(): DBusConnection = {
    val w = bus.connect()
    w.serve(TrayIcon.WatcherPath) { m =>
      if (m.member == "RegisterStatusNotifierItem") {
        registered.add(m.body.head.toString)
        Some(("", Nil))
      }
      else None
    }
    // (the one of the test before is closed, and the bus lets go of its name a moment after)
    eventually(free(TrayIcon.Watcher)) shouldBe true
    own(w, TrayIcon.Watcher)
    w
  }

  // a panel: it hears the items' and menus' signals
  private lazy val panel: DBusConnection = {
    val p = bus.connect()
    p.onSignal(m => signals.add(m))
    p.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "AddMatch", "s",
      List("type='signal',interface='org.kde.StatusNotifierItem'"))
    p.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "AddMatch", "s",
      List("type='signal',interface='com.canonical.dbusmenu'"))
    p
  }

  private def ask(name: String, path: String, interface: String, member: String, sig: String = "",
                  args: List[Any] = Nil): DBusMessage =
    panel.ask(name, path, interface, member, sig, args).getOrElse(fail("no answer to " + member))

  private def prop(name: String, p: String): Any =
    ask(name, TrayIcon.Path, TrayMenu.Properties, "Get", "ss", List(TrayIcon.Interface, p)).body.head
      .asInstanceOf[DBusVariant].value

  private def heard(member: String): Boolean =
    eventually(signals.toArray.exists(_.asInstanceOf[DBusMessage].member == member))

  "The tray" should {
    "not be supported with no panel's watcher on the bus" in {
      Tray.supported shouldBe false
      Tray.show(TrayImage.disc(Color.Red, 16), "nothing") shouldBe None
    }
    "register an icon with the watcher, and say what it shows" in {
      val w = watcher()
      try {
        Tray.supported shouldBe true
        val t = Tray.show(TrayImage.disc(Color.Red, 16), "All well").get
        try {
          eventually(registered.contains(t.name)) shouldBe true
          prop(t.name, "Status") shouldBe "Active"
          prop(t.name, "Menu") shouldBe DBusPath(TrayMenu.Path)
          val pixmaps = prop(t.name, "IconPixmap").asInstanceOf[Vector[DBusStruct]]
          pixmaps.head.fields.take(2) shouldBe List(16, 16)
          prop(t.name, "ToolTip").asInstanceOf[DBusStruct].fields.drop(2) shouldBe List(everyui.render.Host.app,
            "All well")
          signals.clear()
          fx(t.badge @= Some(Color.Green))
          heard("NewIcon") shouldBe true
          val badged = prop(t.name, "IconPixmap").asInstanceOf[Vector[DBusStruct]]
          badged.head.fields(2) should not be pixmaps.head.fields(2)
          fx(t.attention @= true)
          heard("NewStatus") shouldBe true
          prop(t.name, "Status") shouldBe "NeedsAttention"
        } finally t.hide()
      } finally w.close()
    }
    "serve its menu, run what is chosen, and tell the panel of each change" in {
      val w = watcher()
      try {
        val t = Tray.show(TrayImage.disc(Color.Red, 16), "menu").get
        try {
          val stopped = new CompletableFuture[Boolean]()
          val paused = Var(false)
          def entries(cpu: Int): List[MenuItem] = List(
            MenuItem("CPU " + cpu + "%", enabled = false),
            MenuItem.separator,
            MenuItem.toggle("Paused", paused, p => paused @= p),
            MenuItem.sub("More", List(MenuItem("Stop", () => stopped.complete(true)))))
          fx(t.menu @= entries(43))
          val layout = ask(t.name, TrayMenu.Path, TrayMenu.Interface, "GetLayout", "iias", List(0, -1, Vector.empty))
          val root = layout.body(1).asInstanceOf[DBusStruct]
          val kids = root.fields(2).asInstanceOf[Vector[DBusVariant]].map(_.value.asInstanceOf[DBusStruct])
          def label(s: DBusStruct): Any = s.fields(1).asInstanceOf[Vector[(String, DBusVariant)]].toMap
            .get("label").map(_.value).getOrElse("")
          kids.map(label) shouldBe Vector("CPU 43%", "", "Paused", "More")
          val sub = kids(3).fields(2).asInstanceOf[Vector[DBusVariant]].map(_.value.asInstanceOf[DBusStruct])
          sub.map(label) shouldBe Vector("Stop")
          // chosen from the submenu: its action runs
          ask(t.name, TrayMenu.Path, TrayMenu.Interface, "Event", "isvu",
            List(sub.head.fields.head, "clicked", DBusVariant("i", 0), 0))
          stopped.get(5, TimeUnit.SECONDS) shouldBe true
          // the live line changed: told as properties, where an open menu shows it
          signals.clear()
          fx(t.menu @= entries(51))
          heard("ItemsPropertiesUpdated") shouldBe true
          // a tick changed elsewhere: told as well
          signals.clear()
          fx(paused @= true)
          heard("ItemsPropertiesUpdated") shouldBe true
          // an entry more: a new layout
          signals.clear()
          fx(t.menu @= entries(51) :+ MenuItem("Quit"))
          heard("LayoutUpdated") shouldBe true
        } finally t.hide()
      } finally w.close()
    }
    "keep each id the kind it was as the menu grows and shrinks, and choose nothing by an id it no longer has" in {
      // (Voidcraft's: short until its client is reached, then longer, then short again as it is lost; Plasma kept what
      // it had of each id, so an id that had been a separator and became an entry was drawn a heading on a line)
      val w = watcher()
      try {
        val t = Tray.show(TrayImage.disc(Color.Red, 16), "grows").get
        try {
          val ran = new ConcurrentLinkedQueue[String]()
          def entry(name: String): MenuItem = MenuItem(name, () => ran.add(name))
          val short = List(entry("Start the client"), MenuItem.separator, entry("Quit"))
          // (an entry where the short one has its separator, and a separator where it has an entry, as Voidcraft's has)
          val long = List(MenuItem("Connected", enabled = false), entry("Stop the client"), MenuItem.separator,
            entry("Open"), MenuItem.separator, entry("Quit"))
          // each id laid out, with what it is: a separator, or an entry by its words
          def laidOut(): Map[Int, String] = {
            val root = ask(t.name, TrayMenu.Path, TrayMenu.Interface, "GetLayout", "iias", List(0, -1, Vector.empty))
              .body(1).asInstanceOf[DBusStruct]
            root.fields(2).asInstanceOf[Vector[DBusVariant]].map(_.value.asInstanceOf[DBusStruct]).map { s =>
              val p = s.fields(1).asInstanceOf[Vector[(String, DBusVariant)]].toMap
              s.fields.head.asInstanceOf[Int] -> (if (p.contains("type")) "separator" else p("label").value.toString)
            }.toMap
          }
          val layouts = List(short, long, short).map { m =>
            fx(t.menu @= m)
            laidOut()
          }
          layouts.map(_.values.toList.sorted) shouldBe List(short, long, short)
            .map(_.map(m => if (m.separator) "separator" else m.label).sorted)
          // an id is a separator in every layout it is in, or in none
          val seen = layouts.flatMap(_.toList).groupBy(_._1).view.mapValues(_.map(_._2 == "separator").distinct)
          seen.filter(_._2.size > 1).keys shouldBe empty
          // "Open"'s id, from the long menu, is not in the short one shown now: choosing it runs nothing
          def click(id: Int): Unit =
            ask(t.name, TrayMenu.Path, TrayMenu.Interface, "Event", "isvu", List(id, "clicked", DBusVariant("i", 0), 0))
          val open = layouts(1).collectFirst { case (id, "Open") => id }.get
          layouts(2).contains(open) shouldBe false
          click(open)
          click(layouts(2).collectFirst { case (id, "Start the client") => id }.get)
          eventually(ran.contains("Start the client")) shouldBe true
          ran.toArray.toList shouldBe List("Start the client")
        } finally t.hide()
      } finally w.close()
    }
    "register again with a watcher that starts after it (the panel restarted)" in {
      val w = watcher()
      val t = Tray.show(TrayImage.disc(Color.Red, 16), "again").get
      try {
        eventually(registered.contains(t.name)) shouldBe true
        w.close()
        // (the old one gone first: asked while the bus still held its name, the new one took nothing)
        eventually(free(TrayIcon.Watcher)) shouldBe true
        registered.clear()
        val again = watcher()
        try eventually(registered.contains(t.name)) shouldBe true
        finally again.close()
      } finally t.hide()
    }
    "show a notification, and run the action chosen on it" in {
      val server = bus.connect()
      try {
        val shown = new CompletableFuture[DBusMessage]()
        server.serve("/org/freedesktop/Notifications") { m =>
          if (m.member == "Notify") {
            shown.complete(m)
            Some(("u", List(7)))
          }
          else None
        }
        own(server, Tray.Notifications)
        val ran = new CompletableFuture[String]()
        val leave = new CompletableFuture[Option[String]]()
        Tray.desktopEntry @= "client"
        fx(Tray.notify("Client stopped", "Start it again?", List("Start" -> { () =>
          leave.complete(Tray.activation())
          ran.complete("start")
        })))
        val m = shown.get(5, TimeUnit.SECONDS)
        (m.body(3), m.body(4), m.body(5)) shouldBe ("Client stopped", "Start it again?", Vector("a0", "Start"))
        // the action comes once the reply with its id has been heard
        eventually(Tray.knows(7)) shouldBe true
        m.body(6).asInstanceOf[Vector[(String, DBusVariant)]].toMap.get("desktop-entry").map(_.value) shouldBe Some("client")
        server.signal("/org/freedesktop/Notifications", Tray.Notifications, "ActivationToken", "us", List(7, "button-token"))
        server.signal("/org/freedesktop/Notifications", Tray.Notifications, "ActionInvoked", "us", List(7, "a0"))
        ran.get(5, TimeUnit.SECONDS) shouldBe "start"
        leave.get(5, TimeUnit.SECONDS) shouldBe Some("button-token")
      } finally {
        Tray.desktopEntry @= ""
        server.close()
      }
    }
    "hand on the token a panel gives with a choice: once, to the app or to its window as it is raised" in {
      val w = watcher()
      val was = (everyui.Window.activation, everyui.Window.offered)
      try {
        val told = new ConcurrentLinkedQueue[String]()
        val read = new ConcurrentLinkedQueue[Option[String]]()
        everyui.Window.activation = t => told.add(t)
        val t = fx(Tray.show(TrayImage.disc(Color.Red, 16), "token")).get
        try {
          eventually(registered.contains(t.name)) shouldBe true
          fx(t.activated.attach(_ => read.add(t.activation())))
          def token(s: String) = ask(t.name, TrayIcon.Path, TrayIcon.Interface, "ProvideXdgActivationToken", "s", List(s))
          def click() = ask(t.name, TrayIcon.Path, TrayIcon.Interface, "Activate", "ii", List(1, 1))
          token("first")
          click()
          click()
          token("not a token")
          click()
          read.toArray.toList shouldBe List(Some("first"), None, None)
          // not read by the app: its window's as it is raised, once
          token("second")
          fx {
            everyui.Window.current.raise()
            everyui.Window.current.raise()
          }
          told.toArray.toList shouldBe List("second")
        } finally fx(t.hide())
      } finally {
        everyui.Window.activation = was._1
        everyui.Window.offered = was._2
        w.close()
      }
    }
  }
}
