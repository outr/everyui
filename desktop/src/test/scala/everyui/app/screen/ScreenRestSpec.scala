package everyui.app.screen

import everyui.async.Task
import everyui.component.{Activity, Button, Component, TextView}
import everyui.focus.Focus
import everyui.keymap.Keymap
import everyui.net.URLPath
import everyui.render.Host
import everyui.task.Frames
import everyui.{FxSpec, ui}

/** A screen left for another and kept for Back is not active and rests: what it is told meanwhile (a clock, a count)
  * is drawn once, as it is shown again, with the latest of it. */
class ScreenRestSpec extends FxSpec {
  private class Page(val manager: ScreenManager, val id: Int) extends ScrollScreen {
    override def title: String = "Page " + id
    override def path: URLPath = URLPath("/rest/" + id)
    val first = new Button("First")
    val words = new TextView

    override def defaultFocus(): Component = first

    override def createUI(): Task[Unit] = Task {
      words.content @= "page " + id
      body.children ++= List(first, words)
    }
  }

  private object Manager extends ScreenManager

  private lazy val home = new Page(Manager, 0)
  private var was: (String, everyui.app.PathHistory) = ("", null)

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      was = (Host.path, Host.history)
      Host.path = "/rest/0"
      Host.history = null
      ui.children.clear()
      Focus.focused @= None
      Manager.run(home)
    }
    eventually(Manager.active().exists(_ eq home)) shouldBe true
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

  "A screen left and kept for Back" should {
    "not be active, rest, and show the latest of what it was told as it comes back" in {
      fx(home.words.isActive()) shouldBe true
      val next = fx(new Page(Manager, 1))
      fx(Manager.show(next).startUnit())
      eventually(Manager.active().exists(_ eq next)) shouldBe true
      fx(home.words.isActive()) shouldBe false
      fx(Activity.isResting(home.words)) shouldBe true
      fx(home.words.content @= "told while away")
      fx(home.words.node.getText()) shouldBe "page 0"
      fx(Manager.back()) shouldBe true
      eventually(Manager.active().exists(_ eq home)) shouldBe true
      fx(home.words.isActive()) shouldBe true
      fx(Activity.isResting(home.words)) shouldBe false
      fx(home.words.node.getText()) shouldBe "told while away"
    }
  }
}
