package everyui.event

import everyui.component.*
import everyui.debug.{Debug, DebugCategory, DebugLine}
import everyui.focus.Focus
import everyui.{FxSpec, ui}

/** What FocusMoves keeps of a move of the focus (what had it before, told for a press's length) costs an app left alone
  * nothing: the move asks for no timer, which woke it a second after every move (QtIdleSpec saw it, run after a spec
  * whose field left the screen with the focus), and what had the focus is let go of once it leaves the screen, or not
  * kept where it had left it already. */
class FocusMovesSpec extends FxSpec {
  private class Box extends Container {
    focusable @= true
  }

  private var heard: List[DebugLine] = Nil
  private var listening: reactify.reaction.Reaction[DebugLine] = null

  override def afterAll(): Unit = {
    fx {
      Debug.disable()
      Debug.toLog = true
      if (listening != null) Debug.lines.reactions -= listening
      ui.children.clear()
      Focus.focused @= None
    }
    super.afterAll()
  }

  "A move of the focus" should {
    "ask for no timer" in {
      FocusMoves.watch()
      val (a, b) = fx {
        val a = new Box
        val b = new Box
        ui.children.clear()
        ui.children ++= List(a, b)
        Focus.focused @= Some(a)
        (a, b)
      }
      fx {
        Debug.toLog = false
        if (listening == null) listening = Debug.lines.attach(l => heard = heard :+ l)
        Debug.enable(DebugCategory.Events)
        Debug.report()
        heard = Nil
        Focus.focused @= Some(b)
        Debug.report()
      }
      val timers = fx(heard).filter(_.reason == "timers asked").map(_.field("by"))
      fx(Debug.disable())
      timers.filter(_.contains("FocusMoves")) shouldBe Nil
      fx(FocusMoves.before) shouldBe Some(a)
    }
    "let go of what had the focus before once it leaves the screen" in {
      FocusMoves.watch()
      val (a, b, c) = fx {
        val a = new Box
        val b = new Box
        val c = new Box
        ui.children.clear()
        ui.children ++= List(a, b, c)
        Focus.focused @= Some(a)
        Focus.focused @= Some(b)
        (a, b, c)
      }
      fx(FocusMoves.before) shouldBe Some(a)
      fx(ui.children -= c)   // something else leaving keeps it
      fx(FocusMoves.before) shouldBe Some(a)
      fx(ui.children -= a)
      fx(FocusMoves.before) shouldBe None
      fx {
        ui.children.clear()
        List(a, b, c).foreach(_.dispose())
      }
    }
    "keep nothing that left the screen before the focus moved from it" in {
      FocusMoves.watch()
      val (a, b) = fx {
        val a = new Box
        val b = new Box
        ui.children.clear()
        ui.children ++= List(a, b)
        Focus.focused @= Some(a)
        (a, b)
      }
      // taken off and apart with the focus on it, which then goes elsewhere in the same turn
      fx {
        ui.children -= a
        a.dispose()
        Focus.focused @= Some(b)
      }
      fx(FocusMoves.before) shouldBe None
      fx {
        ui.children.clear()
        b.dispose()
      }
    }
  }
}
