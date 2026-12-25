package everyui.app.screen

import everyui.async.Task
import everyui.component.{Component, TextView, Treatment}
import everyui.focus.Focus
import everyui.keymap.Keymap
import everyui.net.URLPath
import everyui.spatial.Rect
import everyui.task.Frames
import everyui.{Color, FxSpec, Gradient, WindowRoot, ui}

/** What is behind the screens of an app on a phone, whose window reaches past the screen the app is laid out in
  * (`WindowRoot.box`, a phone's here): the picture and its washes are the window's size, about the screen, and drawn past
  * the screen's edges only while there is something of them to see. Where the window is the screen they are the
  * screen's, as they were. */
class PastScreenSpec extends FxSpec {
  private class Page(manages: () => ScreenManager, name: String, picture: String, wash: List[Gradient],
                     own: Option[Color]) extends UIScreen {
    override def manager: ScreenManager = manages()
    override def title: String = name
    override def path: URLPath = URLPath("/" + name)
    background @= Some(picture)
    treatment @= Treatment(0.0, 0.0, wash)
    private val words = {
      val t = TextView(name)
      t.focusable @= true
      t
    }
    override def defaultFocus(): Component = words
    override def createUI(): Task[Unit] = Task {
      own.foreach(c => container.backgroundColor @= c)
      container.children += words
    }
  }

  private class Manager extends ScreenManager

  private val dim = List(Gradient(180.0, Color.Black.withAlpha(0.2), Color.Black.withAlpha(0.8)))

  private var was: () => Option[Rect] = null
  private var edges: Option[Rect] = None

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      was = WindowRoot.box
      WindowRoot.box = () => edges
    }
  }

  private def clear(): Unit = {
    Frames.drive(_ => (), () => false, () => (), _ => ())
    ui.children.clear()
    Focus.focused @= None
    Focus.home @= (() => None)
    Focus.page @= (() => None)
    Keymap.shown @= (() => None)
    ScreenManager.running = None
  }

  override def afterAll(): Unit = {
    fx {
      clear()
      WindowRoot.box = was
    }
    super.afterAll()
  }

  private def running(first: ScreenManager => Page): (Manager, Page) = {
    val (m, page) = fx {
      clear()
      val m = new Manager
      val page = first(m)
      m.run(page)
      (m, page)
    }
    eventually(m.active().exists(_ eq page)) shouldBe true
    (m, page)
  }

  private def show(m: Manager, page: Page): Unit = {
    fx(m.show(page).startUnit())
    eventually(m.active().exists(_ eq page)) shouldBe true
  }

  private def box(c: Component): (Double, Double, Double, Double) =
    fx((c.position.left(), c.position.top(), c.size.width(), c.size.height()))

  "What is behind an app's screens" should {
    "be the screen's size where the window is the screen, and never drawn past it" in {
      fx { edges = None }
      val (m, _) = running(m => new Page(() => m, "home", "/images/poster.jpg", dim, None))
      val (w, h) = fx((ui.size.width(), ui.size.height()))
      box(m.backdrop) shouldBe (0.0, 0.0, w, h)
      box(m.washes) shouldBe (0.0, 0.0, w, h)
      m.drawnPast shouldBe empty
      m.backdrop.pastScreen shouldBe false
    }
    "be the window's on a phone, about the screen, the screens left as they are" in {
      val (w, h) = fx((ui.size.width(), ui.size.height()))
      fx { edges = Some(Rect(-10.0, -40.0, w + 20.0, h + 64.0)) }
      val (m, page) = running(m => new Page(() => m, "home", "/images/poster.jpg", dim, None))
      // (its size measured again, as a phone's insets have it measured: the root's own is kept between managers)
      fx(ui.size.height @= h - 1.0)
      fx(ui.size.height @= h)
      box(m.backdrop) shouldBe (-10.0, -40.0, w + 20.0, h + 64.0)
      box(m.washes) shouldBe (-10.0, -40.0, w + 20.0, h + 64.0)
      fx(m.washes.children().map(_.size.height()).distinct) shouldBe Vector(h + 64.0)
      fx((page.screenRoot.size.width(), page.screenRoot.size.height())) shouldBe (w, h)
      // a keyboard takes from the screen and not from the window
      fx(ui.size.height @= h - 300.0)
      box(m.backdrop) shouldBe (-10.0, -40.0, w + 20.0, h + 64.0)
      fx(page.screenRoot.size.height()) shouldBe h - 300.0
      // turned over: the cutout on the other side
      fx {
        edges = Some(Rect(-40.0, 0.0, w + 40.0, h + 24.0))
        ui.size.height @= h
      }
      box(m.backdrop) shouldBe (-40.0, 0.0, w + 40.0, h + 24.0)
    }
    "be drawn past the screen only while there is something of it to see" in {
      fx { edges = Some(Rect(0.0, -40.0, ui.size.width(), ui.size.height() + 64.0)) }
      val (m, _) = running(m => new Page(() => m, "plain", "", Nil, None))
      def past: Vector[Boolean] = fx(m.drawnPast.map(_.get))
      past shouldBe Vector(false, false)
      show(m, new Page(() => m, "pictured", "/images/poster.jpg", Nil, None))
      past shouldBe Vector(true, false)
      // a screen of its own black over it, as a player's
      show(m, new Page(() => m, "black", "/images/poster.jpg", Nil, Some(Color.Black)))
      past shouldBe Vector(false, false)
      // one of a colour seen through leaves it seen
      show(m, new Page(() => m, "veiled", "/images/poster.jpg", Nil, Some(Color.Black.withAlpha(0.5))))
      past shouldBe Vector(true, false)
      show(m, new Page(() => m, "none", "", Nil, None))
      past shouldBe Vector(false, false)
    }
  }
}
