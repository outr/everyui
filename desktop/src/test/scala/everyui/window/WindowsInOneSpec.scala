package everyui.window

import everyui.{FxSpec, Window}
import everyui.app.screen.{ScreenManager, ScrollScreen}
import everyui.async.Task
import everyui.component.{Button, Component, Container, Modal, TextView}
import everyui.desktop.Desktop
import everyui.focus.Focus
import everyui.kit.Toast
import everyui.menu.{Menu, MenuItem}
import everyui.net.URLPath
import everyui.render.{FxWindow, Platform}
import everyui.tooltip.Tooltip
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}

/** Several windows in one runtime on the JavaFX desktop (`everyui.Window`), as `Platform.openWindow` and a launch handed
  * to the running app open them (`Desktop.opened`: a stage of its own, its content made by the launch's `run` with it
  * acting): each its own screens, focus, paths and Back, dialogs, menus, toasts and tips, and rest, and a window closed
  * leaving the others working. Keys and the mouse's side buttons go in as real events on each window's scene. The
  * launches and the process ending are WindowsSpec's. */
class WindowsInOneSpec extends FxSpec {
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
  private var two: Window = null
  private var three: Window = null
  private def of(w: Window): Shown = shown(w)

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      // the toolkit kept as the stages close, as the launcher keeps it (`Desktop.launch`): its last stage shown closing
      // would otherwise end it, with specs still to run
      javafx.application.Platform.setImplicitExit(false)
      everyui.ui
      Desktop.content = () => {
        val s = new Shown(Window.current)
        shown = shown + (s.window -> s)
        s.manager.run(s.home, s.other)
      }
      two = Desktop.opened("/home")
      three = Desktop.opened("/home")
    }
    eventually(shown.values.forall(s => s.manager.active().exists(_ eq s.home))) shouldBe true
  }

  override def afterAll(): Unit = {
    fx {
      Window.all.filterNot(_.number == 1).foreach(_.close())
      Desktop.content = () => ()
    }
    eventually(Window.all.size == 1)
    super.afterAll()
  }

  // a key, as the keyboard gives it to window `w`'s scene
  private def key(w: Window, code: KeyCode, alt: Boolean = false): Unit = fx {
    val scene = FxWindow.of(w).scene
    javafx.event.Event.fireEvent(scene, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, alt, false))
    javafx.event.Event.fireEvent(scene, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, alt, false))
  }

  // a mouse's back button over window `w`
  private def back(w: Window): Unit = fx {
    val scene = FxWindow.of(w).scene
    List(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED).foreach { kind =>
      javafx.event.Event.fireEvent(scene, new MouseEvent(kind, 50.0, 50.0, 50.0, 50.0, MouseButton.BACK, 1, false, false,
        false, false, false, false, false, kind == MouseEvent.MOUSE_PRESSED, false, true, null))
    }
  }

  private def under(w: Window, c: Component): Boolean = Focus.within(c, w.root)

  "Windows in one runtime" should {
    "open as windows of the one process, each a stage of its own, beside the first" in {
      fx(Window.all.size) shouldBe 3
      fx(Window.all.map(w => FxWindow.of(w).scene).distinct.size) shouldBe 3
      fx(FxWindow.of(two).stage.isShowing && FxWindow.of(three).stage.isShowing) shouldBe true
      fx(of(two).home.first.window) shouldBe two
      fx(of(three).home.first.window) shouldBe three
      fx(two.within(Platform.path())) shouldBe "/home"
      fx(two.within(ScreenManager.running).exists(_ eq of(two).manager)) shouldBe true
      fx(three.within(ScreenManager.running).exists(_ eq of(three).manager)) shouldBe true
    }

    "keep each window's screens its own: shown, and Back, in one alone" in {
      fx(of(two).manager.show(of(two).other).startUnit())
      eventually(of(two).manager.active().exists(_ eq of(two).other)) shouldBe true
      fx(of(three).manager.active().exists(_ eq of(three).home)) shouldBe true
      back(two)
      eventually(of(two).manager.active().exists(_ eq of(two).home)) shouldBe true
      fx(of(three).manager.active().exists(_ eq of(three).home)) shouldBe true
    }

    "keep each window's focus its own: focused, and moved by Tab, in one alone" in {
      fx {
        of(two).home.first.focus()
        of(three).home.second.focus()
      }
      fx(two.focus.focused().exists(_ eq of(two).home.first)) shouldBe true
      fx(three.focus.focused().exists(_ eq of(three).home.second)) shouldBe true
      key(two, KeyCode.TAB)
      eventually(two.focus.focused().exists(_ eq of(two).home.second)) shouldBe true
      fx(three.focus.focused().exists(_ eq of(three).home.second)) shouldBe true
      fx(three.within(Focus.focused()).exists(_ eq of(three).home.second)) shouldBe true
    }

    "keep each window's paths, and Back and Forward through them, its own" in {
      fx {
        two.within {
          Platform.pushPath("/two/a")
          Platform.pushPath("/two/b")
        }
        three.within(Platform.pushPath("/three/x"))
        // (each window's app listening to its path, which the keys step only then)
        two.within(Platform.onPath(_ => ()))
        three.within(Platform.onPath(_ => ()))
      }
      key(two, KeyCode.LEFT, alt = true)
      fx(two.within(Platform.path())) shouldBe "/two/a"
      fx(three.within(Platform.path())) shouldBe "/three/x"
      fx(two.within(Platform.canGoForward())) shouldBe true
      fx(three.within(Platform.canGoForward())) shouldBe false
      key(two, KeyCode.RIGHT, alt = true)
      fx(two.within(Platform.path())) shouldBe "/two/b"
      fx(three.within(Platform.path())) shouldBe "/three/x"
    }

    "put a dialog, a toast, a menu and a tip up in their own window, neither shown in nor holding the other" in {
      val panel = fx(new Container {
        size.width @= 300.0
        size.height @= 200.0
      })
      val inside = fx(new Button("Inside"))
      fx {
        panel.children += inside
        two.within(Modal.show(panel, inside))
      }
      fx(under(two, panel)) shouldBe true
      fx(under(three, panel)) shouldBe false
      fx(two.within(Modal.showing)) shouldBe true
      fx(three.within(Modal.showing)) shouldBe false
      fx(three.focus.focused @= Some(of(three).home.first))
      key(three, KeyCode.TAB)
      eventually(three.focus.focused().exists(_ eq of(three).home.second)) shouldBe true
      fx(two.focus.focused().exists(_ eq inside)) shouldBe true
      val menu = fx {
        two.within(Toast.show("In two"))
        of(two).home.second.tipViewOf(() => TextView("A tip in two"))
        Tooltip.open(of(two).home.second)
        three.within(Menu.below(of(three).home.first, List(MenuItem("One", () => ()), MenuItem("Two", () => ()))))
      }
      fx(under(three, menu)) shouldBe true
      fx(under(two, menu)) shouldBe false
      fx(two.within(Tooltip.plate).exists(p => under(two, p))) shouldBe true
      fx(three.within(Tooltip.plate)) shouldBe None
      key(three, KeyCode.ESCAPE)
      eventually(!three.within(Modal.showing)) shouldBe true
      fx(two.within(Modal.showing)) shouldBe true
      key(two, KeyCode.ESCAPE)
      key(two, KeyCode.ESCAPE)
      eventually(!two.within(Modal.showing)) shouldBe true
      fx {
        two.within(Toast.hide())
        Tooltip.hide()
      }
    }

    "rest a window away by itself, the others drawn as ever" in {
      val (inTwo, inThree) = fx {
        val a = TextView("two")
        val b = TextView("three")
        of(two).home.first.parent().foreach(_.asContainer.foreach(_.children += a))
        of(three).home.first.parent().foreach(_.asContainer.foreach(_.children += b))
        two.away()
        three.away()
        (a, b)
      }
      fx(two.within(Platform.away()))
      fx(inTwo.isActive()) shouldBe false
      fx(inThree.isActive()) shouldBe true
      fx(two.away()) shouldBe true
      fx(three.away()) shouldBe false
      fx(everyui.component.Activity.isResting(inTwo)) shouldBe true
      fx(everyui.component.Activity.isResting(inThree)) shouldBe false
      fx(two.within(Platform.resumed()))
      fx(inTwo.isActive()) shouldBe true
    }

    "follow each window's place as it moves and resizes" in {
      val stage = fx(FxWindow.of(two).stage)
      fx {
        stage.setX(40.0)
        stage.setY(50.0)
        stage.setWidth(500.0)
        stage.setHeight(400.0)
      }
      eventually(two.geometry().exists(g => g.x == 40 && g.y == 50 && g.width == FxWindow.of(two).scene.getWidth.round.toInt &&
        g.height == FxWindow.of(two).scene.getHeight.round.toInt && g.width < 1000)) shouldBe true
      val first = fx(two.geometry().get)
      first.maximized shouldBe false
      first.screen.nonEmpty shouldBe true
      fx {
        stage.setX(70.0)
        stage.setWidth(420.0)
      }
      // (said once, as it holds: X without a window manager reports the earlier places and sizes it was given after the
      // later ones, so the geometry goes back and forth a few times before it settles, 420 wide, 500, then 420 again;
      // a look after this one could come in between)
      eventually(two.geometry().exists(g => g.x == 70 && g.width < first.width &&
        g.width == FxWindow.of(two).scene.getWidth.round.toInt)) shouldBe true
    }

    "bring a session of windows back with their paths, sizes and places" in {
      val kept = fx {
        val s = FxWindow.of(three).stage
        s.setWidth(300.0)
        s.setHeight(200.0)
        s.setX(200.0)
        s.setY(150.0)
        Windows.session.filter(p => p._1 != "/" && p._2.nonEmpty)
      }
      eventually(three.geometry().exists(g => g.x == 200 && g.width < 400)) shouldBe true
      val session = fx(List(two, three).map(w => (w.within(Platform.path()), w.geometry())))
      val back = fx(session.map((path, at) => Desktop.opened(path, at)))
      // each where it was, once X has reported the places it was given in turn (as above, they come back and forth)
      eventually(back.map(_.geometry()) == session.map(_._2)) shouldBe true
      fx(back.map(w => w.within(Platform.path()))) shouldBe session.map(_._1)
      kept.nonEmpty shouldBe true
      fx(back.foreach(_.close()))
      eventually(back.forall(!_.isOpen)) shouldBe true
    }

    "close one, letting it go, and leave the others working" in {
      val gone = three
      val content = fx(gone.root)
      fx(gone.close())
      eventually(!gone.isOpen) shouldBe true
      fx(Window.all.contains(gone)) shouldBe false
      fx(content.takenApart) shouldBe true
      fx(FxWindow.of(gone).stage.isShowing) shouldBe false
      fx(of(two).manager.show(of(two).other).startUnit())
      eventually(of(two).manager.active().exists(_ eq of(two).other)) shouldBe true
      fx(of(two).other.first.focus())
      key(two, KeyCode.TAB)
      eventually(two.focus.focused().exists(_ eq of(two).other.second)) shouldBe true
    }
  }
}
