package everyui.motion

import everyui.component.{Component, Container}
import everyui.debug.{Debug, DebugCategory, DebugLine}
import everyui.kit.Spinner
import everyui.{FxSpec, ui}

/** A motion is run by the platform only while what it moves is in a window (`Component.motion`): a spinner made in a row
  * that is not yet anywhere starts nothing until the row is put in the window, and starts then, once, however deep in it;
  * taken out with what it is in, it stops, and starts again as that comes back; moved from one container in the window
  * to another, it goes on; and a spinner made in no window and taken apart there never started at all. Voidcraft built
  * rows of spinners for lists it rebuilt, 512 of them started out of any window in fifteen minutes. Read from the
  * platform's own calls (each said as `motion started` and `motion stopped` with the debug events on), as they are made. */
class MotionWindowSpec extends FxSpec {
  private var heard: List[DebugLine] = Nil
  private var listening: reactify.reaction.Reaction[DebugLine] = null

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      Debug.enable(DebugCategory.Events)
      listening = Debug.lines.attach(l => heard = heard :+ l)
    }
  }
  override def afterAll(): Unit = {
    fx {
      Debug.lines.reactions -= listening
      Debug.disable()
    }
    super.afterAll()
  }

  /** What `f` (on the FX thread) had the platform start and stop: each `motion started` or `motion stopped`. */
  private def moved(f: => Unit): List[String] = {
    fx { heard = Nil }
    fx(f)
    fx(())
    fx(heard.map(_.reason).filter(r => r == "motion started" || r == "motion stopped"))
  }

  private def row(): (Container, Spinner) = {
    val spinner = new Spinner(18.0)
    val inner = new Container {
      size.width @= 100.0
      size.height @= 30.0
      children += spinner
    }
    val outer = new Container {
      size.width @= 100.0
      size.height @= 30.0
      children += inner
    }
    (outer, spinner)
  }

  "A motion" should {
    "start nothing on a component in no window, and start as what it is in is put in the window" in {
      var made: (Container, Spinner) = null
      moved { made = row() } shouldBe Nil
      val (outer, spinner) = made
      fx(Component.inWindow(spinner)) shouldBe false
      moved(ui.children += outer) shouldBe List("motion started")
      fx(Component.inWindow(spinner)) shouldBe true
      moved(ui.children -= outer) shouldBe List("motion stopped")
      moved(ui.children += outer) shouldBe List("motion started")
      moved(outer.dispose()) shouldBe List("motion stopped")
    }

    "go on without starting again as it moves from one container in the window to another" in {
      val (outer, _) = fx(row())
      val other = fx(new Container)
      fx(ui.children ++= List(outer, other))
      val inner = fx(outer.children().head)
      moved(other.children += inner) shouldBe Nil
      moved {
        ui.children -= outer
        ui.children -= other
      } shouldBe List("motion stopped")
      fx {
        outer.dispose()
        other.dispose()
      }
    }

    "never start on one made, changed and taken apart in no window" in {
      moved {
        val (outer, spinner) = row()
        spinner.motion @= Nil
        spinner.motion @= List(Track(Track.Opacity, 1.0, List(Keyframe(0.0, 1.0), Keyframe(1.0, 0.2))))
        outer.dispose()
      } shouldBe Nil
    }

    "start and stop at once where it is set and cleared in the window" in {
      val (outer, spinner) = fx(row())
      fx(ui.children += outer)
      moved(spinner.motion @= Nil) shouldBe List("motion stopped")
      moved(spinner.motion @= List(Track(Track.Rotation, 2.0, List(Keyframe(0.0, 0.0), Keyframe(1.0, 6.283))))) shouldBe
        List("motion started")
      fx(outer.dispose())
    }
  }
}
