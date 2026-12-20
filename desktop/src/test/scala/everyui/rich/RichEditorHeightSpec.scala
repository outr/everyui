package everyui.rich

import everyui.chat.{ComposerAction, ComposerField, ComposerRichField}
import everyui.text.TextArea
import everyui.{FxSpec, ui}

/** The rich-text editor's height on the desktop, where its document is edited as Markdown in a text area: it follows
  * the words both ways (Voidcraft's composer, 2026-12-19: on the web it grew and never came back), and a composer's
  * one-line rich field sits in its line as the plain field does. */
class RichEditorHeightSpec extends FxSpec {
  private def made(): (RichTextEditor, TextArea) = fx {
    ui.children.clear()
    val e = new RichTextEditor(minHeight = 40.0, maxHeight = 360.0)
    ui.children += e
    (e, e.area.get)
  }

  private def typeIn(area: TextArea, words: String*): Unit = words.foreach { w =>
    fx {
      val f = area.field.get
      val at = f.caret
      f.replace(at, at, w)
    }
  }

  "The rich-text editor's height" should {
    "grow with lines typed and come back as they are sent or deleted" in {
      val (editor, area) = made()
      val start = fx(editor.size.height())
      start shouldBe 40.0 +- 1.0
      typeIn(area, "one", "\n", "two", "\n", "three")
      fx(editor.size.height()) should be > start + 20.0
      // sent: the field emptied by what holds it
      fx(area.value @= "")
      fx(editor.size.height()) shouldBe start
      typeIn(area, "one", "\n", "two", "\n", "three")
      fx(editor.size.height()) should be > start + 20.0
      // deleted: every line taken out
      fx {
        val f = area.field.get
        f.replace(0, area.value().length, "")
      }
      fx(editor.markdown) shouldBe ""
      fx(editor.size.height()) shouldBe start
      fx(ui.children.clear())
    }
    "come back as the app sets shorter words, and stay a line after a long suggestion goes" in {
      val (editor, _) = made()
      val start = fx(editor.size.height())
      fx(editor.setMarkdown("one\n\ntwo\n\nthree\n\nfour"))
      fx(editor.size.height()) should be > start + 20.0
      fx(editor.setMarkdown("one"))
      fx(editor.size.height()) shouldBe start
      fx(editor.suggestion @= Some("Alpha\n\nBeta\n\nGamma\n\nDelta"))
      fx(editor.suggestion @= None)
      fx(editor.size.height()) shouldBe start
      fx(editor.setMarkdown("", atEnd = true))
      fx(editor.size.height()) shouldBe start
      fx(ui.children.clear())
    }
  }

  "A composer's one-line rich field" should {
    "sit in its line as the plain field does, empty and with a line typed" in {
      val (rich, plain) = fx {
        ui.children.clear()
        val r = new ComposerRichField(40.0, 360.0, 15.0)
        val p = new ComposerField(_ => ComposerAction.Pass, _ => (), true, 40.0, 360.0, 15.0)
        ui.children ++= List(r, p)
        (r, p)
      }
      val area = fx(rich.editor.area.get)
      // where the middle of its words is in its box, and how tall the box is
      def middle(a: TextArea): (Double, Double) = fx {
        val f = a.field.get
        (f.position.top() + f.size.height() / 2.0, a.size.height())
      }
      def level(): Unit = {
        val (r, rh) = middle(area)
        val (p, ph) = middle(plain)
        rh shouldBe ph +- 1.0
        r shouldBe rh / 2.0 +- 1.0
        p shouldBe ph / 2.0 +- 1.0
        r shouldBe p +- 1.0
      }
      fx(rich.size.height()) shouldBe 40.0 +- 1.0
      level()
      typeIn(area, "Hello")
      typeIn(plain, "Hello")
      level()
      fx(ui.children.clear())
    }
  }
}
