package everyui.component

import everyui.motion.ReduceMotion
import everyui.render.{RenderNode, RichFlow}
import everyui.text.TextRun
import everyui.{FxSpec, ui}

/** When the pictures among a paragraph's words move (`RichText`, `RenderNode.setRunsPlaying`), the same on every
  * platform but a browser's: while it is on the screen and nobody has asked for less motion, and said to the node only
  * as that changes. Words with no picture that may move follow nothing. */
class RichTextPicturesSpec extends FxSpec {
  private class Told extends RenderNode(new RichFlow) {
    var said: List[Boolean] = Nil
    override def setRunsPlaying(on: Boolean): Unit = said = said :+ on
  }

  private val parrot = TextRun(":parrot:", image = "https://localhost:1/parrot.gif")

  private def shown(runs: List[TextRun])(f: (RichText, Told) => Unit): Unit = {
    val (text, node) = fx {
      val node = new Told
      val text = new RichText(node)
      text.runs @= runs
      (text, node)
    }
    try f(text, node)
    finally fx {
      ui.children.clear()
      text.dispose()
      ReduceMotion.on @= false
    }
  }

  "The pictures among a paragraph's words" should {
    "move while it is on the screen alone" in shown(List(TextRun("Hello "), parrot)) { (text, node) =>
      fx(node.said) shouldBe Nil
      fx(ui.children += text)
      fx(node.said) shouldBe List(true)
      fx(text.visible @= false)
      fx(node.said) shouldBe List(true, false)
      fx(text.visible @= true)
      fx(node.said) shouldBe List(true, false, true)
      fx(ui.children -= text)
      fx(node.said) shouldBe List(true, false, true, false)
    }

    "not be told again as the words are given again" in shown(List(parrot)) { (text, node) =>
      fx(ui.children += text)
      fx(text.runs @= List(parrot, TextRun(" and"), parrot))
      fx(text.runs @= List(parrot, TextRun(" and more"), parrot))
      fx(node.said) shouldBe List(true)
    }

    "hold still where less motion is asked for, and as it comes to be" in shown(List(parrot)) { (text, node) =>
      fx(ReduceMotion.on @= true)
      fx(ui.children += text)
      fx(node.said) shouldBe Nil
      fx(ReduceMotion.on @= false)
      fx(node.said) shouldBe List(true)
      fx(ReduceMotion.on @= true)
      fx(node.said) shouldBe List(true, false)
    }

    "be followed from the first that may move, and never for one that cannot" in
      shown(List(TextRun("Hello "), TextRun("a photo", image = "https://localhost:1/photo.jpg"))) { (text, node) =>
        fx(ui.children += text)
        fx(node.said) shouldBe Nil
        fx(text.runs @= List(TextRun("Hello "), parrot))
        fx(node.said) shouldBe List(true)
      }
  }
}
