package everyui.example

import everyui.app.screen.ScreenManager
import everyui.component.TextView
import everyui.focus.Focus
import everyui.keymap.Keymap
import everyui.task.Frames
import everyui.{FxSpec, ui}

/** The example app's first screen (AnimationExample) runs its animations once and rests: youi's ran them for ever, so
  * the screen asked for a frame every frame for as long as it showed, its AnimateIn tasks setting positions each time
  * (Debug's events said so on every backend). Shown in the window, it moves, and once its last animation (the picture's
  * turn, 20 s) is over the frame loop idles, and nothing asks it for a frame (a wake, a request, a hold) or runs one for
  * three seconds; its labels rest where youi's came back to. (The frame-rate measurement, `fps=1`, keeps them going.) */
class AnimationRestSpec extends FxSpec {
  @volatile private var asked = 0
  private var watched = false
  private var watcher: String => Unit = (_: String) => ()

  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
    fx {
      ui.children.clear()
      Focus.focused @= None
      watched = Frames.watched
      watcher = Frames.watcher
      Frames.watcher = (_: String) => asked += 1
      Frames.watched = true
      ExampleApp.run(ExampleApp.animation)
    }
  }

  override def afterAll(): Unit = {
    fx {
      Frames.watched = watched
      Frames.watcher = watcher
      Frames.drive(_ => (), () => false, () => (), _ => ())
      ui.children.clear()
      Focus.focused @= None
      Focus.home @= (() => None)
      Focus.page @= (() => None)
      Keymap.shown @= (() => None)
      ScreenManager.running = None
    }
    offStage()
    super.afterAll()
  }

  /** `check` true on the FX thread within `seconds`: a bound only a screen that never gets there reaches. */
  private def within(seconds: Int)(check: => Boolean): Boolean = {
    val until = System.currentTimeMillis() + seconds * 1000L
    var held = fx(check)
    while (!held && System.currentTimeMillis() < until) {
      Thread.sleep(50L)
      held = fx(check)
    }
    held
  }

  private def labels: List[TextView] = ExampleApp.animation.screenRoot.childComponents.toList.collect {
    case t: TextView => t
  }

  "The example's animation screen" should {
    "move once it is shown" in {
      within(30)(ExampleApp.active().exists(_ eq ExampleApp.animation) && labels.nonEmpty) shouldBe true
      within(30)(labels.exists(_.position.left() > 50.0)) shouldBe true
      fx(Frames.running) shouldBe true
    }
    "rest once its animations are over, asking for no frames" in {
      // the picture turns for 20 s; a screen that animates for ever never gets here
      within(120)(!Frames.running && !ExampleApp.animation.needsFrames) shouldBe true
      val (stepped, before) = fx((Frames.stepped, asked))
      Thread.sleep(3000L)
      fx {
        Frames.running shouldBe false
        Frames.stepped shouldBe stepped
        asked shouldBe before
        ExampleApp.animation.needsFrames shouldBe false
        all(labels.map(_.position.left())) shouldBe 50.0 +- 0.001
      }
    }
  }
}
