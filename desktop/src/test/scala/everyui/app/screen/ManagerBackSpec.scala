package everyui.app.screen

import everyui.async.Task
import everyui.component.{Button, Component}
import everyui.focus.Focus
import everyui.keymap.Keymap
import everyui.net.URLPath
import everyui.render.Host
import everyui.task.Frames
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}

/** A screen manager takes Back only while it is its window's: one run in its place, or one let go of
  * (`ScreenManager.running = None`), goes back through its screens no more, though it has screens to go back to.
  * (BackAddressSpec's manager, let go of with a page on its history, took the Alt+Left HistoryKeysSpec pressed
  * next.) */
class ManagerBackSpec extends FxSpec {
  private class Page(val manager: ScreenManager, val id: Int) extends ScrollScreen {
    override def title: String = "Page " + id
    override def path: URLPath = URLPath("/page/" + id)
    val first = new Button("First")

    override def defaultFocus(): Component = first

    override def createUI(): Task[Unit] = Task {
      body.children += first
    }
  }

  private class Manager extends ScreenManager

  private var was: (String, everyui.app.PathHistory) = ("", null)

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      was = (Host.path, Host.history)
      Host.path = "/page/0"
      Host.history = null
      ui.children.clear()
      Focus.focused @= None
    }
  }

  override def afterAll(): Unit = {
    fx {
      Frames.drive(_ => (), () => false, () => (), _ => ())
      ui.children.clear()
      Focus.focused @= None
      Focus.home @= (() => None)
      Focus.page @= (() => None)
      Keymap.shown @= (() => None)
      ScreenManager.running = None
      Host.path = was._1
      Host.history = was._2
    }
    super.afterAll()
  }

  // Back as the desktop's keys give it (Alt+Left), on the window
  private def back(): Unit = fx {
    List(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED).foreach { kind =>
      javafx.event.Event.fireEvent(window, new KeyEvent(kind, "", "", KeyCode.LEFT, false, false, true, false))
    }
  }

  // a manager run at its first page, then shown its second: one screen to go back to
  private def ranOnTwo(): (Manager, Page) = {
    val (m, one) = fx {
      val m = new Manager
      val zero = new Page(m, 0)
      m.run(zero)
      (m, new Page(m, 1))
    }
    eventually(m.active().exists(_.isInstanceOf[Page])) shouldBe true
    fx(m.show(one).startUnit())
    eventually(m.active().exists(_ eq one)) shouldBe true
    (m, one)
  }

  "A screen manager" should {
    "go back while it is its window's" in {
      val (m, one) = ranOnTwo()
      back()
      eventually(!m.active().exists(_ eq one)) shouldBe true
    }
    "take no Back once let go of, though it has a screen to go back to" in {
      val (m, one) = ranOnTwo()
      fx(ScreenManager.running = None)
      back()
      fx(())
      fx(m.active().exists(_ eq one)) shouldBe true
    }
    "take no Back once another runs in its window in its place" in {
      val (m, one) = ranOnTwo()
      val other = fx {
        val o = new Manager
        o.run(new Page(o, 5))
        o
      }
      eventually(other.active().nonEmpty) shouldBe true
      // the new one at its first screen leaves Back to what comes after it, which is not the one it replaced
      back()
      fx(())
      fx(m.active().exists(_ eq one)) shouldBe true
    }
  }
}
