package everyui.app.screen

import everyui.{FxSpec, Window}
import everyui.async.Task
import everyui.component.{Button, Component}
import everyui.desktop.Desktop
import everyui.net.URLPath

/** A window closed while its screen manager loads its first screen leaves nothing of it behind: the manager, its load
  * done after the window has gone, never joins the app's frame loop, whose head it became for good, its clock the
  * loop's and the loop never at rest (FrameLoopSpec, run after WindowsInOneSpec closed the windows it brought back as
  * their screens loaded, counted no frame of its own and never saw the loop stop). */
class ClosedEarlySpec extends FxSpec {
  // a page whose build waits until the spec lets it finish
  private class Page(val manager: ScreenManager) extends ScrollScreen {
    override def title: String = "Page"
    override def path: URLPath = URLPath("/page")
    val first = new Button("First")
    override def defaultFocus(): Component = first
    override def createUI(): Task[Unit] = Task.async[Unit] { done =>
      builds = builds :+ (() => {
        body.children += first
        done(())
      })
    }
  }

  private var managers = List.empty[ScreenManager]
  // each page's build, waiting
  private var builds = List.empty[() => Unit]

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      // the toolkit kept as the stages close, as the launcher keeps it (`Desktop.launch`)
      javafx.application.Platform.setImplicitExit(false)
      everyui.ui
      Desktop.content = () => {
        val m = new ScreenManager {}
        managers = managers :+ m
        m.run(new Page(m))
      }
    }
  }

  override def afterAll(): Unit = {
    fx {
      Window.all.filterNot(_.number == 1).foreach(_.close())
      Desktop.content = () => ()
    }
    eventually(Window.all.size == 1)
    super.afterAll()
  }

  "A window closed as its first screen loads" should {
    "leave its manager out of the frame loop" in {
      val gone = fx(Desktop.opened("/page"))
      // its manager started, its first screen building
      eventually(builds.size == 1) shouldBe true
      fx(gone.close())
      eventually(!gone.isOpen) shouldBe true
      fx(builds.head())
      // another window, its screen built as well: in the loop, as every open window's manager is
      val other = fx(Desktop.opened("/page"))
      eventually(builds.size == 2) shouldBe true
      fx(builds(1)())
      eventually(ScreenManager.looping.exists(_.window eq other)) shouldBe true
      fx(ScreenManager.looping.exists(_.window eq gone)) shouldBe false
      fx(other.close())
    }
  }
}
