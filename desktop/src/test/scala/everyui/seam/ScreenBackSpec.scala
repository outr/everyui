package everyui.seam

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Component, Modal}
import everyui.focus.Focus
import everyui.keymap.{Chord, Keymap}
import everyui.net.URLPath
import everyui.render.{Host, Nodes}
import everyui.task.Frames
import everyui.{FxSpec, ui}

/** The screen manager's Back as a screen's command ("screen.back" in `UIScreen.keys`) rather than a hook on the window:
  * by default back to the screen before, heard last of all (after a dialog's Back and the app's `Focus.onBack`, as it
  * always was), and with nothing focused too; NaboTV's requests done app-side: Settings' Back always home (its own
  * "screen.back" in place of EveryUI's), Home's Back the platform's (unbound there), and Escape going back on the
  * desktop as well (rebound for every screen). */
class ScreenBackSpec extends FxSpec {
  private def press(name: String): Boolean = fx(Focus.handBack(name))

  private def card(): Component = {
    val c = new Component(Nodes.container())
    c.focusable @= true
    c.size.width @= 100.0
    c.size.height @= 100.0
    c
  }

  private class Page(val manager: ScreenManager, name: String) extends UIScreen {
    override def title: String = name
    override def path: URLPath = URLPath("/back/" + name)
    val button: Component = card()
    override def defaultFocus(): Component = button
    override def createUI(): Task[Unit] = Task {
      container.children += button
    }
  }

  private object Manager extends ScreenManager

  "A screen's Back" should {
    "go back to the screen before, after a dialog's and the app's Back, rebound, unbound and replaced app-side" in {
      val was = fx(Host.args)
      fx(Host.args = was + ("remote" -> "true"))
      try {
        val (home, detail, settings) = fx((new Page(Manager, "home"), new Page(Manager, "detail"),
          new Page(Manager, "settings")))
        fx {
          ui.children.clear()
          Focus.focused @= None
          everyui.render.Platform.pushPath("/back/home")
          Manager.run(home, detail, settings)
        }
        eventually(Manager.active().exists(_ eq home) && Focus.focused().exists(_ eq home.button)) shouldBe true
        // at the first screen, Back is the platform's
        press("Back") shouldBe false
        def go(s: UIScreen): Unit = {
          fx(Manager.show(s).startUnit())
          eventually(Manager.active().exists(_ eq s)) shouldBe true
        }
        go(detail)
        fx(Manager.canGoBack) shouldBe true
        // by Back's other names, as before
        press("GoBack") shouldBe true
        eventually(Manager.active().exists(_ eq home)) shouldBe true
        go(detail)
        // the app's Back hook, newer than the manager's, before it, as before
        var hooked = 0
        val unhook = fx(Focus.onBack(_ => { hooked += 1; true }))
        press("Back") shouldBe true
        hooked shouldBe 1
        fx(Manager.active().exists(_ eq detail)) shouldBe true
        fx(unhook())
        // a dialog's Back first
        val dialog = fx(new everyui.component.Container { focusable @= true; size.width @= 50.0; size.height @= 50.0 })
        fx(Modal.over(dialog, dialog))
        press("Back") shouldBe true
        fx(Modal.showing) shouldBe false
        fx(Manager.active().exists(_ eq detail)) shouldBe true
        // nothing focused: the screen still goes back
        fx(Focus.focused @= None)
        press("Back") shouldBe true
        eventually(Manager.active().exists(_ eq home)) shouldBe true
        // Escape as well, on every screen (the desktop's)
        go(detail)
        fx(UIScreen.keys.rebind(UIScreen.back, (Chord("Escape") :: Chord.back)*))
        try {
          press("Escape") shouldBe true
          eventually(Manager.active().exists(_ eq home)) shouldBe true
        } finally fx(UIScreen.keys.reset(UIScreen.back))
        // Settings' Back always home, whatever came before: its own Back in place of EveryUI's
        go(detail)
        fx(settings.keys.add(new KeyCommand[UIScreen](UIScreen.back, () => "Home", Chord.back, s =>
          Some(() => s.manager.show(home).startUnit()))))
        go(settings)
        press("Back") shouldBe true
        eventually(Manager.active().exists(_ eq home)) shouldBe true
        // Home's Back the platform's, though there is somewhere to go back to
        go(detail)
        fx(Manager.back())
        eventually(Manager.active().exists(_ eq home)) shouldBe true
        fx(home.keys.unbind(UIScreen.back))
        go(detail)
        go(home)
        fx(Manager.canGoBack) shouldBe true
        press("Back") shouldBe false
        fx(Manager.active().exists(_ eq home)) shouldBe true
        // listed among the screen's shortcuts, in words
        fx(detail.keys.listed(detail).map(_.id)) should contain(UIScreen.back)
      }
      finally fx {
        while (Modal.showing) Modal.close()
        Manager.clearHistory()
        Frames.drive(_ => (), () => false, () => (), _ => ())
        ui.children.clear()
        Focus.focused @= None
        Focus.home @= (() => None)
        Focus.page @= (() => None)
        Keymap.shown @= (() => None)
        ScreenManager.running = None
        Host.args = was
      }
    }
  }
}
