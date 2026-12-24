package everyui.qt

import everyui.Window
import everyui.app.screen.{ScreenManager, ScrollScreen}
import everyui.async.Task
import everyui.component.{Button, Component, Container, Modal, TextView}
import everyui.focus.Focus
import everyui.kit.Toast
import everyui.menu.{Menu, MenuItem}
import everyui.net.URLPath
import everyui.render.Platform
import everyui.tooltip.Tooltip
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Several windows in one runtime (`everyui.Window`), as `Platform.openWindow` and a launch handed to the running app
  * open them (`QtDesktop.opened`, its content made by the launch's `run` with it acting): each its own screens, focus,
  * paths and Back, dialogs, menus, toasts and tips, and rest, and a window closed leaving the others working. Keys and
  * presses go in through the layer to the window a spec chose (`eui_test_target`), as the system gives them to the
  * window in front. On both editions; QtWindowsProcessSpec has the launches and the process ending. */
class QtWindowsSpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterAll {
  QtLayerSpec.started

  // a window's screens, as an app's `run` makes them for each of its windows
  private class Page(val manager: ScreenManager, val id: String) extends ScrollScreen {
    override def title: String = id
    override def path: URLPath = URLPath("/" + id)
    val first = new Button(id + " first")
    val second = new Button(id + " second")
    override def defaultFocus(): Component = first
    override def createUI(): Task[Unit] = Task {
      body.children ++= List(first, second)
    }
  }

  private class Shown(val window: Window) {
    val manager: ScreenManager = new ScreenManager {}
    val home = new Page(manager, "home")
    val other = new Page(manager, "other")
  }

  private var shown = Map.empty[Window, Shown]

  private def pump(ms: Double = 60.0): Unit = Abi.eui_test_pump(ms)

  private def until(seconds: Double)(f: => Boolean): Boolean = {
    Progress.pumped(seconds)(f)
  }

  private def root(w: Window): Long = QtWindow.of(w).root

  // the windows the spec opens: two, then three, each made by the launch's `run` with it acting
  private lazy val opened: (Window, Window) = {
    QtDesktop.content = () => {
      val s = new Shown(Window.current)
      shown = shown + (s.window -> s)
      s.manager.run(s.home, s.other)
    }
    val two = QtDesktop.opened("/home")
    val three = QtDesktop.opened("/home")
    until(10.0)(shown.values.forall(s => s.manager.active().exists(_ eq s.home)))
    (two, three)
  }

  private def two: Window = opened._1
  private def three: Window = opened._2
  private def of(w: Window): Shown = shown(w)

  // a key or a chord, as the keyboard gives it to window `w` in front
  private def key(w: Window, name: String, modifiers: Int = 0): Int = {
    Abi.eui_test_target(root(w))
    try Abi.eui_test_chord(name, modifiers) finally Abi.eui_test_target(0L)
  }
  private def keyin(w: Window, name: String, modifiers: Int): Int = {
    Abi.eui_test_target(root(w))
    try Abi.eui_test_keyin(name, modifiers) finally Abi.eui_test_target(0L)
  }

  override def afterAll(): Unit = OnQtThread.run {
    val closing = Window.all.filterNot(_.number == 1)
    val roots = closing.map(root)
    closing.foreach(_.close())
    // each let go of by the layer, as its loop comes round (`letGo`: its root a window's no more), before the spec ends,
    // so nothing of them is left to the spec after this one (QtActivitySpec counted their calls), then what Qt deletes
    // later deleted
    until(10.0)(roots.forall { r =>
      val at = new Array[Int](5)
      Abi.eui_window_geometry(r, at)
      at.forall(_ == 0)
    })
    pump(200.0)
    QtDesktop.content = () => ()
    Abi.eui_test_target(0L)
  }

  "Windows in one runtime" should {
    "open as windows of the one process, each its own window of the layer's, beside the first" in OnQtThread.run {
      val (a, b) = opened
      Window.all.size shouldBe 3
      Window.all.contains(a) shouldBe true
      Window.all.contains(b) shouldBe true
      val roots = Window.all.map(root)
      roots.distinct.size shouldBe 3
      roots.forall(r => Abi.eui_window_of(r) == r) shouldBe true
      // each drawn by the renderer the app draws with: every one by Qt Quick where it draws (its own Surface and View)
      val drawn = roots.map(r => Abi.eui_get_str(r, Ids.Info))
      withClue(drawn.mkString(", ") + ": ") {
        drawn.forall(_.startsWith(if (QtOnDisplay.renderer == "quick") "Quick" else "Widgets")) shouldBe true
      }
      // each shown, its content its own root, each root its window's
      QtWindow.of(a).facts5(4) shouldBe 1.0
      QtWindow.of(b).facts5(4) shouldBe 1.0
      a.root.window shouldBe a
      of(a).home.first.window shouldBe a
      of(b).home.first.window shouldBe b
      Abi.eui_window_of(of(b).home.first.node.sg) shouldBe root(b)
      // what the launch's `run` made, made with its window acting: its path, its screens
      a.within(Platform.path()) shouldBe "/home"
      a.within(ScreenManager.running).exists(_ eq of(a).manager) shouldBe true
      b.within(ScreenManager.running).exists(_ eq of(b).manager) shouldBe true
    }

    "keep each window's screens its own: shown, and Back, in one alone" in OnQtThread.run {
      of(two).manager.show(of(two).other).startUnit()
      until(5.0)(of(two).manager.active().exists(_ eq of(two).other)) shouldBe true
      pump(200.0)
      of(three).manager.active().exists(_ eq of(three).home) shouldBe true
      // Back, as the keyboard's Back key gives it to window two, is two's alone
      key(two, "BrowserBack") shouldBe 1
      until(5.0)(of(two).manager.active().exists(_ eq of(two).home)) shouldBe true
      of(three).manager.active().exists(_ eq of(three).home) shouldBe true
      // and a key in three goes to three's screens, which have nothing to go back to
      of(three).manager.show(of(three).other).startUnit()
      until(5.0)(of(three).manager.active().exists(_ eq of(three).other)) shouldBe true
      key(three, "BrowserBack") shouldBe 1
      until(5.0)(of(three).manager.active().exists(_ eq of(three).home)) shouldBe true
      of(two).manager.active().exists(_ eq of(two).home) shouldBe true
    }

    "keep each window's focus its own: focused, and moved by Tab, in one alone" in OnQtThread.run {
      of(two).home.first.focus()
      of(three).home.second.focus()
      pump()
      two.focus.focused().exists(_ eq of(two).home.first) shouldBe true
      three.focus.focused().exists(_ eq of(three).home.second) shouldBe true
      of(two).home.first.focused() shouldBe true
      of(three).home.second.focused() shouldBe true
      // Tab in two moves two's focus on, and three's stays
      key(two, "Tab") shouldBe 1
      pump()
      two.focus.focused().exists(_ eq of(two).home.second) shouldBe true
      three.focus.focused().exists(_ eq of(three).home.second) shouldBe true
      // what `Focus` says is the window acting's
      two.within(Focus.focused()).exists(_ eq of(two).home.second) shouldBe true
      three.within(Focus.focused()).exists(_ eq of(three).home.second) shouldBe true
      // the focus held in a region of two (a coach mark's) holds nothing of three's
      val held = Focus.confine(of(two).home.first)
      try {
        of(three).home.first.focus()
        three.focus.focused().exists(_ eq of(three).home.first) shouldBe true
        Focus.admits(of(three).home.second) shouldBe true
        Focus.admits(of(two).home.second) shouldBe false
      } finally held()
    }

    "keep each window's paths, and Back and Forward through them, its own" in OnQtThread.run {
      two.within {
        Platform.pushPath("/two/a")
        Platform.pushPath("/two/b")
      }
      three.within(Platform.pushPath("/three/x"))
      var heardTwo = List.empty[String]
      var heardThree = List.empty[String]
      two.within(Platform.onPath(p => heardTwo = heardTwo :+ p))
      three.within(Platform.onPath(p => heardThree = heardThree :+ p))
      two.within(Platform.canGoBack()) shouldBe true
      two.within(Platform.canGoForward()) shouldBe false
      // Alt+Left, as the keyboard gives it to two (its screens have nothing to go back to): two's path back
      keyin(two, "ArrowLeft", 4) shouldBe 1
      two.within(Platform.path()) shouldBe "/two/a"
      three.within(Platform.path()) shouldBe "/three/x"
      heardTwo shouldBe List("/two/a")
      heardThree shouldBe Nil
      two.within(Platform.canGoForward()) shouldBe true
      three.within(Platform.canGoForward()) shouldBe false
      // and Alt+Right forward again, two's alone
      keyin(two, "ArrowRight", 4) shouldBe 1
      two.within(Platform.path()) shouldBe "/two/b"
      three.within(Platform.path()) shouldBe "/three/x"
      // back() in three steps three's (to the screen it showed before: its manager pushes its screens' paths)
      three.within(Platform.back()) shouldBe true
      three.within(Platform.path()) shouldBe "/other"
      two.within(Platform.path()) shouldBe "/two/b"
      heardThree shouldBe List("/other")
    }

    "put a dialog, a toast, a menu and a tip up in their own window, neither shown in nor holding the other" in OnQtThread.run {
      val panel = new Container {
        size.width @= 300.0
        size.height @= 200.0
      }
      val inside = new Button("Inside")
      panel.children += inside
      two.within(Modal.show(panel, inside))
      pump()
      def under(w: Window, c: Component): Boolean = Focus.within(c, w.root)
      under(two, panel) shouldBe true
      under(three, panel) shouldBe false
      two.within(Modal.showing) shouldBe true
      three.within(Modal.showing) shouldBe false
      two.focus.scope().nonEmpty shouldBe true
      three.focus.scope() shouldBe None
      // three works on beneath nothing: Tab moves its focus, Back goes back
      three.focus.focused @= Some(of(three).home.first)
      key(three, "Tab") shouldBe 1
      pump()
      three.focus.focused().exists(_ eq of(three).home.second) shouldBe true
      two.focus.focused().exists(_ eq inside) shouldBe true
      // a toast in two, a menu dropped from three's button, a tip on two's
      two.within(Toast.show("In two"))
      val menu = three.within(Menu.below(of(three).home.first, List(MenuItem("One", () => ()), MenuItem("Two", () => ()))))
      of(two).home.second.tipViewOf(() => TextView("A tip in two"))
      Tooltip.open(of(two).home.second)
      pump(100.0)
      def words(w: Window): List[String] = {
        var found = List.empty[String]
        var pending: List[Component] = List(w.root)
        while (pending.nonEmpty) {
          val c = pending.head
          pending = c.childComponents.toList ++ pending.tail
          c match {
            case t: TextView => found = t.content() :: found
            case _ => ()
          }
        }
        found
      }
      words(two).contains("In two") shouldBe true
      words(three).contains("In two") shouldBe false
      under(three, menu) shouldBe true
      under(two, menu) shouldBe false
      three.within(Modal.showing) shouldBe true
      two.within(Modal.top).exists(_ eq panel) shouldBe true
      Tooltip.plate shouldBe None   // (the window acting, one, shows none)
      two.within(Tooltip.plate).exists(p => under(two, p)) shouldBe true
      three.within(Tooltip.plate) shouldBe None
      // Escape in three closes three's menu, and two's dialog stays
      key(three, "Escape") shouldBe 1
      pump()
      three.within(Modal.showing) shouldBe false
      two.within(Modal.showing) shouldBe true
      // and Escape in two closes its tip first, then its dialog, the focus back where it was
      key(two, "Escape")
      key(two, "Escape")
      pump()
      two.within(Modal.showing) shouldBe false
      two.within(Toast.hide())
      Tooltip.hide()
      until(5.0)(!words(two).contains("In two") && two.within(Tooltip.plate).isEmpty) shouldBe true
    }

    "rest a window away by itself, the others drawn as ever" in OnQtThread.run {
      val inTwo = new TextView {
        content @= "two"
        font.size @= 14.0
      }
      val inThree = new TextView {
        content @= "three"
        font.size @= 14.0
      }
      of(two).home.first.parent().foreach(_.asContainer.foreach(_.children += inTwo))
      of(three).home.first.parent().foreach(_.asContainer.foreach(_.children += inThree))
      pump()
      // (counted once a tenth of a second has gone by with no call: `eui_calls` is every window's, and what earlier cases
      // put up and took away may still be being let go; what never rests is no window away)
      def calls(f: => Unit): Long = {
        def quiet: Boolean = {
          val before = Abi.eui_calls()
          pump(100.0)
          Abi.eui_calls() == before
        }
        withClue("the windows at rest: ") { Progress.pumped(10.0, 1.0)(quiet) shouldBe true }
        val before = Abi.eui_calls()
        f
        pump(100.0)
        Abi.eui_calls() - before
      }
      // (each window's away followed from before it goes)
      two.away() shouldBe false
      three.away() shouldBe false
      two.within(Platform.away())
      try {
        inTwo.isActive() shouldBe false
        inThree.isActive() shouldBe true
        two.away() shouldBe true
        three.away() shouldBe false
        val away = calls((1 to 20).foreach(i => inTwo.content @= "two " + i))
        withClue("two away " + two.away() + ", its words on the screen " + inTwo.node.getText() + ": ") { away shouldBe 0L }
        calls((1 to 20).foreach(i => inThree.content @= "three " + i)) should be > 0L
        inThree.node.getText() shouldBe "three 20"
      } finally two.within(Platform.resumed())
      pump()
      inTwo.isActive() shouldBe true
      inTwo.node.getText() shouldBe "two 20"
    }

    "close one, letting it go, and leave the others working" in OnQtThread.run {
      val gone = three
      val goneRoot = root(gone)
      val content = gone.root
      gone.close()
      until(5.0)(!gone.isOpen) shouldBe true
      pump(200.0)
      Window.all.contains(gone) shouldBe false
      Window.all.size shouldBe 2
      content.takenApart shouldBe true
      QtWindow.at(goneRoot) shouldBe None
      Abi.eui_window_of(goneRoot) shouldBe 0L
      ScreenManager.running.exists(_ eq of(gone).manager) shouldBe false
      // two goes on: its screens change, Tab moves its focus
      of(two).manager.show(of(two).other).startUnit()
      until(5.0)(of(two).manager.active().exists(_ eq of(two).other)) shouldBe true
      of(two).other.first.focus()
      key(two, "Tab") shouldBe 1
      pump()
      two.focus.focused().exists(_ eq of(two).other.second) shouldBe true
      QtWindow.of(two).facts5(4) shouldBe 1.0
    }
  }
}
