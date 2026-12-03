package everyui.rich

import everyui.rich.BlockKind.*
import everyui.{FxSpec, ui}

/** The rich-text editor where the platform has no editing surface of its own (the desktop, for now): its Markdown
  * edited in a text area, and the commands an app's toolbar gives. */
class RichEditorFallbackSpec extends FxSpec {
  "The rich-text editor on the desktop" should {
    "edit the document as its Markdown, both ways, and undo what the app changed" in {
      val editor = fx {
        ui.children.clear()
        val e = new RichTextEditor(RichDoc.fromMarkdown("Hello **world**"))
        ui.children += e
        e
      }
      val area = fx(editor.children().collectFirst { case a: everyui.text.TextArea => a }.get)
      fx(area.value()) shouldBe "Hello **world**"
      fx(area.value @= "# Title\n\n- one")
      fx(editor.document().blocks.map(_.kind)) shouldBe Vector(Heading(1), Bullet(0))
      fx(editor.setMarkdown("plain"))
      fx(area.value()) shouldBe "plain"
      fx(editor.canUndo()) shouldBe true
      fx(editor.select(RichRange(RichPos(0, 0), RichPos(0, 5))))
      fx(editor.toggleMark(Mark.Bold))
      fx(editor.markdown) shouldBe "**plain**"
      fx(editor.marks()) shouldBe Set(Mark.Bold)
      fx(editor.undo())
      fx(editor.markdown) shouldBe "plain"
      fx(editor.redo())
      fx(editor.markdown) shouldBe "**plain**"
      fx(ui.children.clear())
    }
    "keep what is typed as it was typed, the caret with it, and write in only a change from outside" in {
      val editor = fx {
        ui.children.clear()
        val e = new RichTextEditor(minHeight = 40.0)
        ui.children += e
        e
      }
      val area = fx(editor.children().collectFirst { case a: everyui.text.TextArea => a }.get)
      val field = area.field.get
      val start = fx(editor.size.height())
      // each as typed at the caret: "one", Enter, "two", Enter, "three"
      List("one", "\n", "two", "\n", "three").foreach { w =>
        fx {
          val at = field.caret
          field.replace(at, at, w)
        }
      }
      fx(area.value()) shouldBe "one\ntwo\nthree"
      fx(field.caret) shouldBe 13
      fx(editor.document()) shouldBe RichDoc.fromTyped("one\ntwo\nthree")
      fx(editor.markdown) shouldBe "one\\\ntwo\\\nthree"
      fx(editor.size.height()) should be > start
      // the app's command: written in as its Markdown, its lines as typed, the caret kept
      fx(editor.select(RichRange(RichPos(0, 0), RichPos(0, 3))))
      fx(editor.toggleMark(Mark.Bold))
      fx(area.value()) shouldBe fx(editor.document().typed)
      fx(area.value()) should startWith("**one**")
      fx(field.caret) shouldBe 13
      fx(field.select(2, 5))
      fx(editor.setMarkdown("a new\n\ndocument"))
      fx(area.value()) shouldBe "a new\n\ndocument"
      fx((field.selection.start, field.selection.end)) shouldBe (2, 5)
      fx(ui.children.clear())
    }
    "keep lines and blank lines as typed in its Markdown, line for line, and back again" in {
      val editor = fx {
        ui.children.clear()
        val e = new RichTextEditor(minHeight = 40.0)
        ui.children += e
        e
      }
      val area = fx(editor.children().collectFirst { case a: everyui.text.TextArea => a }.get)
      val field = area.field.get
      val typed = "Dear Ann,\n\nThanks for the notes.\nSee you Tuesday,\nat ten.\n\nMatt"
      // as typed at the caret, a key at a time
      typed.foreach { c =>
        fx {
          val at = field.caret
          field.replace(at, at, c.toString)
        }
      }
      fx(area.value()) shouldBe typed
      val markdown = fx(editor.markdown)
      // each line of it a line typed, a break within a paragraph a hard one
      markdown.split("\n", -1).map(_.stripSuffix("\\")).toList shouldBe typed.split("\n", -1).toList
      fx(editor.document().html) should include("<br")
      // set back, the same document, the same Markdown and the same lines in the field
      fx(editor.setMarkdown(markdown))
      fx(editor.markdown) shouldBe markdown
      fx(area.value()) shouldBe typed
      fx(ui.children.clear())
    }
    "follow its own width, whatever it was made with" in {
      val editor = fx {
        ui.children.clear()
        val e = new RichTextEditor(width = 228.0)
        ui.children += e
        e
      }
      val area = fx(editor.children().collectFirst { case a: everyui.text.TextArea => a }.get)
      fx(area.size.width()) shouldBe 228.0
      fx(editor.size.width @= 790.0)
      fx(area.size.width()) shouldBe 790.0
      fx(area.field.get.size.width()) should be > 700.0
      fx(ui.children.clear())
    }
  }
}
