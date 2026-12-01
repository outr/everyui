package everyui.tooltip

import everyui.component.{Container, RichText}
import everyui.render.LazyTip
import everyui.text.TextRun
import everyui.{FxSpec, ui}

/** What a plain tip costs before anything shows it (`Component.tooltip`): a chat's every message has one on its time,
  * and JavaFX's `Tooltip` is a popup window's worth of objects, so the desktop makes it only as the pointer first comes
  * over the node (`LazyTip`). Counted in bytes allocated on the FX thread (the least of three runs, warmed once). */
class TipCostSpec extends FxSpec {
  private val bean =
    java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
  private val count = 100

  // the least of three runs of `f`, warmed once first: what the JIT allocates as it compiles again is not the work's
  private def least(f: () => Long): Long = {
    f()
    math.min(f(), math.min(f(), f()))
  }

  // the pointer come over `n`, as JavaFX tells it
  private def enter(n: javafx.scene.Node): Unit = javafx.event.Event.fireEvent(n, new javafx.scene.input.MouseEvent(
    javafx.scene.input.MouseEvent.MOUSE_ENTERED, 1, 1, 1, 1, javafx.scene.input.MouseButton.NONE, 0, false, false,
    false, false, false, false, false, false, false, false, null))

  // the words of the JavaFX tip installed on `n`: "" where none is
  private def made(n: javafx.scene.Node): String = n.getProperties.get("javafx.scene.control.Tooltip") match {
    case t: javafx.scene.control.Tooltip => t.getText
    case _ => ""
  }

  private def boxes(): Vector[Container] = fx {
    val made = Vector.fill(count) {
      val c = new Container
      c.size.width @= 60.0
      c.size.height @= 20.0
      c
    }
    ui.children.clear()
    ui.children ++= made
    made
  }

  "A plain tip" should {
    "cost a few hundred bytes until the pointer comes over its node" in {
      var round = 0
      val each = least { () =>
        val made = boxes()
        round += 1
        try {
          val id = fx(Thread.currentThread().threadId())
          fx(())
          val before = bean.getThreadAllocatedBytes(id)
          fx(made.foreach(_.tooltip @= "Sent 12:0" + (round % 10)))
          fx(())
          (bean.getThreadAllocatedBytes(id) - before) / count
        } finally fx {
          ui.children.clear()
          made.foreach(_.dispose())
        }
      }
      info(s"a tip set: $each bytes on the FX thread (24,977 when JavaFX's Tooltip was made at once)")
      each should be < 2000L
    }
    "be made as the pointer first comes over its node, with its words as they are then" in {
      val c = fx {
        val c = new Container
        c.size.width @= 60.0
        c.size.height @= 20.0
        c.tooltip @= "Sent 12:01"
        ui.children.clear()
        ui.children += c
        c
      }
      try {
        fx(LazyTip.made(c.node.fx)) shouldBe false
        fx(made(c.node.fx)) shouldBe ""
        fx(LazyTip.words(c.node.fx)) shouldBe "Sent 12:01"
        fx(c.tooltip @= "Sent 12:02")
        fx(enter(c.node.fx))
        fx(LazyTip.made(c.node.fx)) shouldBe true
        fx(made(c.node.fx)) shouldBe "Sent 12:02"
        // its words changed once made, and taken away
        fx(c.tooltip @= "Sent 12:03")
        fx(made(c.node.fx)) shouldBe "Sent 12:03"
        fx(c.tooltip @= "")
        fx(made(c.node.fx)) shouldBe ""
        fx(LazyTip.words(c.node.fx)) shouldBe ""
      } finally fx {
        ui.children.clear()
        c.dispose()
      }
    }
    "be made for a picture in styled words only as the pointer comes over it" in {
      val r = fx {
        val r = new RichText
        val mark = new java.io.File("assets/images/everyui-mark.png").toURI.toString
        r.runs @= List(TextRun("Fine "), TextRun("thumbs up", image = mark, title = "Thumbs up"))
        ui.children.clear()
        ui.children += r
        r
      }
      try {
        def found = r.node.fx.asInstanceOf[javafx.scene.Parent].getChildrenUnmodifiable.toArray.collectFirst {
          case p: javafx.scene.layout.StackPane => p
        }
        eventually(found.nonEmpty) shouldBe true
        val picture = fx(found.get)
        fx(LazyTip.words(picture)) shouldBe "Thumbs up"
        fx(made(picture)) shouldBe ""
        fx(enter(picture))
        fx(LazyTip.made(picture)) shouldBe true
      } finally fx {
        ui.children.clear()
        r.dispose()
      }
    }
  }
}
