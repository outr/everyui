package everyui.render

import everyui.component.RichText
import everyui.component.types.WhiteSpace
import everyui.focus.Focus
import everyui.text.TextRun
import everyui.{FxSpec, ui}

/** A paragraph of runs (`RichFlow`) laid out once before it has its width, as JavaFX does where a bounds query reaches
  * it first (each letter on a line of its own), then given its width: its words are on the lines they take whole, not
  * left broken where the narrow layout split them. Sized to its own words (a picker's row's name), a flow broke its
  * last piece onto a second line the row cut away, so that a capture showed the row's first letter and the tops of the
  * rest (1 capture in 9, then 1 in 2, of the picker demo under Xvfb). */
class FlowRelayoutSpec extends FxSpec {
  // names that broke so, and others
  private val names = Vector("llama-3.3-70b", "qwen2.5-coder-32b", "mistral-small-24b", "quill-large", "quill-medium",
    "quill-small", "orbit-5", "orbit-5-mini", "orbit-4-nano", "glint-v3", "glint-maverick", "glint-235b",
    "Choose a model", "No model chosen", "a.b-c.d-e.f-g", "W", "iiiiiiiiiiiiiiiiiiiii", "x-y-z 1.2.3 ffi fl")

  // the paragraph's lines, as the flow draws its runs: how many line tops its text's pieces have
  private def lines(flow: RichFlow): Int = {
    val text = flow.getChildren.get(0).asInstanceOf[javafx.scene.text.Text]
    val one = text.getFont.getSize * 1.6
    math.round(text.getBoundsInLocal.getHeight / one).toInt.max(1)
  }

  "A paragraph laid out narrow first" should {
    for (points <- List(13.0, 14.0, 16.0); wrap <- List(WhiteSpace.NoWrap, WhiteSpace.Normal)) {
      s"draw its words on one line at its own width ($points pt, $wrap)" in {
        val texts = fx {
          ui.children.clear()
          val made = names.map { name =>
            val r = new RichText
            r.whiteSpace @= wrap
            r.font.size @= points
            r.runs @= List(TextRun(name))
            r
          }
          ui.children ++= made
          made
        }
        try {
          val broken = fx(texts.flatMap { r =>
            val flow = r.node.fx.asInstanceOf[RichFlow]
            // measured (which leaves JavaFX's layout wrapping at its width, none yet), then laid out at no width, as a
            // bounds query before the first layout pass does
            flow.resize(0.0, 20.0)
            val own = flow.prefWidth(-1.0)
            flow.requestLayout()
            flow.layout()
            val narrow = lines(flow)
            // then given the width its words measured, as its parent's layout gives it, and laid out there
            flow.resize(own, flow.prefHeight(own))
            flow.requestLayout()
            flow.layout()
            if (lines(flow) == 1 && (narrow > 1 || r.runs().head.text.length == 1)) None
            else Some(r.runs().head.text + " (" + narrow.toString + " narrow, " + lines(flow).toString + " after)")
          })
          broken shouldBe Vector.empty
        } finally fx {
          ui.children.clear()
          Focus.focused @= None
        }
      }
    }
  }
}
