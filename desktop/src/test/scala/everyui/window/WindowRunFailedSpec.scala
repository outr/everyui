package everyui.window

import everyui.{FxSpec, Window}
import everyui.component.{Button, Component, Container, TextView}
import everyui.desktop.Desktop
import everyui.error.Errors
import everyui.event.{PointerEvent, PointerKind}
import everyui.i18n.Words
import everyui.render.FxWindow

/** A window whose content throws as it is made (the launch's `run`, for a window `Platform.openWindow` or a launch
  * handed to the running app opens: `Desktop.opened`) on the JavaFX desktop: shown all the same, the error reported, and
  * by default what EveryUI shows in it (`Window.showRunFailed`: that it could not open, the error's message, Close, and
  * nothing of what `run` made before it threw); an app's own `Window.onRunFailed` in its place, with the window acting,
  * which may close it; and one that throws itself giving way to EveryUI's. The launches' side is WindowsSpec's. */
class WindowRunFailedSpec extends FxSpec {
  private var problems: List[String] = Nil
  private var stopHearing: () => Unit = () => ()

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      javafx.application.Platform.setImplicitExit(false)
      everyui.ui
      stopHearing = Errors.onProblem(p => problems = problems :+ (p.where + ": " + p.message))
    }
  }

  override def afterAll(): Unit = {
    fx {
      Window.all.filterNot(_.number == 1).foreach(_.close())
      Desktop.content = () => ()
      Window.onRunFailed((w, t) => Window.showRunFailed(w, t))
      stopHearing()
    }
    eventually(Window.all.size == 1)
    super.afterAll()
  }

  // everything in it, a button's own words not among them
  private def all(c: Component): List[Component] = c :: (c match {
    case _: Button => Nil
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })
  private def texts(w: Window): List[String] = all(w.root).collect { case t: TextView => t.content() }
  private def buttons(w: Window): List[Button] = all(w.root).collect { case b: Button => b }
  private def shown(w: Window): Boolean = Option(FxWindow.of(w).stage).exists(_.isShowing)

  // what `run` makes before it throws
  private def failing(): Unit = {
    Window.current.root.children += TextView("made before it threw")
    throw new IllegalStateException("the content failed")
  }

  "A window whose run throws" should {
    "be shown with what went wrong, Close closing it, and the error reported" in {
      val w = fx {
        problems = Nil
        Desktop.content = () => failing()
        Desktop.opened("/fails")
      }
      eventually(shown(w)) shouldBe true
      fx {
        w.isOpen shouldBe true
        Window.all.contains(w) shouldBe true
        texts(w) shouldBe List(Words("window.failed"), "the content failed")
        buttons(w).map(_.label()) shouldBe List(Words("close"))
        problems.exists(p => p.contains("run") && p.contains("the content failed")) shouldBe true
      }
      fx(buttons(w).head.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
      eventually(!w.isOpen) shouldBe true
    }

    "be the app's to decide where it gives onRunFailed, with the window acting: closed" in {
      var heard: List[(Window, Window, String)] = Nil
      val w = fx {
        Window.onRunFailed { (failed, t) =>
          heard = heard :+ ((failed, Window.current, t.getMessage))
          failed.close()
        }
        Desktop.content = () => failing()
        Desktop.opened("/fails")
      }
      eventually(!w.isOpen) shouldBe true
      heard shouldBe List((w, w, "the content failed"))
      fx(Window.all.contains(w)) shouldBe false
    }

    "or given content of its own" in {
      val w = fx {
        Window.onRunFailed { (failed, _) =>
          failed.root.children.clear()
          failed.root.children += TextView("the app's own")
        }
        Desktop.content = () => failing()
        Desktop.opened("/fails")
      }
      eventually(shown(w)) shouldBe true
      fx(texts(w)) shouldBe List("the app's own")
      fx(w.close())
      eventually(!w.isOpen) shouldBe true
    }

    "show EveryUI's where the app's onRunFailed throws too" in {
      val w = fx {
        problems = Nil
        Window.onRunFailed((_, _) => throw new IllegalStateException("the handler failed"))
        Desktop.content = () => failing()
        Desktop.opened("/fails")
      }
      eventually(shown(w)) shouldBe true
      fx {
        texts(w) shouldBe List(Words("window.failed"), "the content failed")
        problems.exists(_.contains("the handler failed")) shouldBe true
        w.close()
      }
      eventually(!w.isOpen) shouldBe true
    }

    "leave a window whose run does not throw as it was" in {
      val w = fx {
        Window.onRunFailed((w, t) => Window.showRunFailed(w, t))
        Desktop.content = () => Window.current.root.children += TextView("fine")
        Desktop.opened("/fine")
      }
      eventually(shown(w)) shouldBe true
      fx(texts(w)) shouldBe List("fine")
      fx(w.close())
      eventually(!w.isOpen) shouldBe true
    }
  }
}
