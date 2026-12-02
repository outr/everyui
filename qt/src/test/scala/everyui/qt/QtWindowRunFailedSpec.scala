package everyui.qt

import everyui.Window
import everyui.component.{Button, Component, Container, TextView}
import everyui.error.Errors
import everyui.event.{PointerEvent, PointerKind}
import everyui.i18n.Words
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A window whose content throws as it is made (the launch's `run`, for a window `Platform.openWindow` or a launch
  * handed to the running app opens: `QtDesktop.opened`): shown all the same, the error reported, and by default what
  * EveryUI shows in it (`Window.showRunFailed`: that it could not open, the error's message, Close, and nothing of what
  * `run` made before it threw); an app's own `Window.onRunFailed` in its place, with the window acting, which may close
  * it; and one that throws itself giving way to EveryUI's. On both editions; the launches' side is
  * QtWindowsProcessSpec's. */
class QtWindowRunFailedSpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterAll {
  QtLayerSpec.started

  private var problems: List[String] = Nil
  private var stopHearing: () => Unit = () => ()
  private var roots: List[Long] = Nil

  private def pump(ms: Double = 60.0): Unit = Abi.eui_test_pump(ms)

  private def until(seconds: Double)(f: => Boolean): Boolean = {
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (!f && System.nanoTime() < end) pump(20.0)
    f
  }

  override def beforeAll(): Unit = OnQtThread.run {
    stopHearing = Errors.onProblem(p => problems = problems :+ (p.where + ": " + p.message))
  }

  override def afterAll(): Unit = OnQtThread.run {
    Window.all.filterNot(_.number == 1).foreach(_.close())
    // each let go of by the layer before the spec ends, so nothing of them is left to the spec after this one
    until(10.0)(roots.forall { r =>
      val at = new Array[Int](5)
      Abi.eui_window_geometry(r, at)
      at.forall(_ == 0)
    })
    pump(200.0)
    QtDesktop.content = () => ()
    Window.onRunFailed((w, t) => Window.showRunFailed(w, t))
    stopHearing()
  }

  // everything in it, a button's own words not among them
  private def all(c: Component): List[Component] = c :: (c match {
    case _: Button => Nil
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })
  private def texts(w: Window): List[String] = all(w.root).collect { case t: TextView => t.content() }
  private def buttons(w: Window): List[Button] = all(w.root).collect { case b: Button => b }
  private def shown(w: Window): Boolean = QtWindow.of(w).facts5(4) == 1.0

  // what `run` makes before it throws
  private def failing(): Unit = {
    Window.current.root.children += TextView("made before it threw")
    throw new IllegalStateException("the content failed")
  }

  private def opened(content: () => Unit): Window = {
    QtDesktop.content = content
    val w = QtDesktop.opened("/fails")
    roots = roots :+ QtWindow.of(w).root
    w
  }

  "A window whose run throws" should {
    "be shown with what went wrong, Close closing it, and the error reported" in OnQtThread.run {
      problems = Nil
      val w = opened(() => failing())
      until(5.0)(shown(w)) shouldBe true
      w.isOpen shouldBe true
      Window.all.contains(w) shouldBe true
      texts(w) shouldBe List(Words("window.failed"), "the content failed")
      buttons(w).map(_.label()) shouldBe List(Words("close"))
      problems.exists(p => p.contains("run") && p.contains("the content failed")) shouldBe true
      buttons(w).head.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0)
      until(10.0)(!w.isOpen) shouldBe true
    }

    "be the app's to decide where it gives onRunFailed, with the window acting: closed" in OnQtThread.run {
      var heard: List[(Window, Window, String)] = Nil
      Window.onRunFailed { (failed, t) =>
        heard = heard :+ ((failed, Window.current, t.getMessage))
        failed.close()
      }
      val w = opened(() => failing())
      until(10.0)(!w.isOpen) shouldBe true
      heard shouldBe List((w, w, "the content failed"))
      Window.all.contains(w) shouldBe false
    }

    "or given content of its own" in OnQtThread.run {
      Window.onRunFailed { (failed, _) =>
        failed.root.children.clear()
        failed.root.children += TextView("the app's own")
      }
      val w = opened(() => failing())
      until(5.0)(shown(w)) shouldBe true
      texts(w) shouldBe List("the app's own")
      w.close()
      until(10.0)(!w.isOpen) shouldBe true
    }

    "show EveryUI's where the app's onRunFailed throws too" in OnQtThread.run {
      problems = Nil
      Window.onRunFailed((_, _) => throw new IllegalStateException("the handler failed"))
      val w = opened(() => failing())
      until(5.0)(shown(w)) shouldBe true
      texts(w) shouldBe List(Words("window.failed"), "the content failed")
      problems.exists(_.contains("the handler failed")) shouldBe true
      w.close()
      until(10.0)(!w.isOpen) shouldBe true
    }

    "leave a window whose run does not throw as it was" in OnQtThread.run {
      Window.onRunFailed((w, t) => Window.showRunFailed(w, t))
      val w = opened(() => Window.current.root.children += TextView("fine"))
      until(5.0)(shown(w)) shouldBe true
      texts(w) shouldBe List("fine")
      w.close()
      until(10.0)(!w.isOpen) shouldBe true
    }
  }
}
