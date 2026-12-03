package everyui.qt

import everyui.rich.{Mark, RichDoc, RichPos, RichRange, RichTextEditor}
import everyui.text.TextArea
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The rich-text editor on Qt, where it edits its document as Markdown in a box of lines (`Platform.richEditing` off):
  * what is typed stays as it was typed, Enter's line breaks and the caret with it, and the box grows with its lines
  * (Matt, 2026-12-03, writing an email: "one", Enter, "two", Enter, "three" came out "threewo one t", each keystroke's
  * Markdown written back into the field, the caret thrown to its start); a change to the document from outside is still
  * written in as its Markdown, the caret and what is chosen kept. Typed as the system hands a keyboard's keys to the
  * window (`eui_test_window_type`, `eui_test_window_key`), on both editions. */
class QtRichEditSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // an editor at the window's top left, focused, and let go after `test`
  private def onScreen(test: (RichTextEditor, TextArea) => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val editor = new RichTextEditor(width = 500.0, minHeight = 40.0, maxHeight = 400.0)
    editor.position.left @= 20.0
    editor.position.top @= 20.0
    everyui.ui.children += editor
    Abi.eui_test_pump(60.0)
    val area = editor.children().collectFirst { case a: TextArea => a }.get
    editor.focus()
    Abi.eui_test_pump(60.0)
    try test(editor, area)
    finally {
      everyui.ui.children -= editor
      editor.dispose()
      Abi.eui_test_pump(30.0)
    }
  }

  private def typed(words: String): Unit = {
    Abi.eui_test_window_type(words)
    Abi.eui_test_pump(30.0)
  }
  private def enter(): Unit = {
    Abi.eui_test_window_key("Enter", 0, 2)
    Abi.eui_test_pump(30.0)
  }

  "The rich-text editor edited as Markdown" should {
    "keep what is typed as it was typed, Enter's lines and the caret with it, and grow with them" in onScreen {
      (editor, area) =>
        val field = area.field.get
        area.editing() shouldBe true
        typed("one")
        val one = editor.size.height()
        enter()
        area.value() shouldBe "one\n"
        field.caret shouldBe 4
        typed("two")
        enter()
        typed("three")
        area.value() shouldBe "one\ntwo\nthree"
        field.caret shouldBe "one\ntwo\nthree".length
        editor.document() shouldBe RichDoc.fromTyped("one\ntwo\nthree")
        editor.markdown shouldBe "one\\\ntwo\\\nthree"
        Abi.eui_test_pump(60.0)
        editor.size.height() should be > one
        area.size.height() shouldBe editor.size.height()
    }
    "write a change from outside in as its Markdown, keeping the caret and what is chosen" in onScreen {
      (editor, area) =>
        val field = area.field.get
        typed("one")
        enter()
        typed("two")
        field.caret shouldBe 7
        // the app's own command, on the document: written in normalized, the caret where it was
        editor.select(RichRange(RichPos(0, 0), RichPos(0, 3)))
        editor.toggleMark(Mark.Bold)
        Abi.eui_test_pump(30.0)
        area.value() shouldBe editor.document().typed
        area.value() should startWith("**one**")
        field.caret shouldBe 7
        // and a range chosen in the field stays chosen
        field.select(2, 5)
        editor.setMarkdown("a new\n\ndocument of its own")
        Abi.eui_test_pump(30.0)
        area.value() shouldBe "a new\n\ndocument of its own"
        (field.selection.start, field.selection.end) shouldBe (2, 5)
        // typing on goes on from the caret
        field.moveCaret(area.value().length)
        typed(" here")
        area.value() shouldBe "a new\n\ndocument of its own here"
        field.caret shouldBe area.value().length
    }
    "keep lines and blank lines as typed in its Markdown, line for line, and back again" in onScreen { (editor, area) =>
      val typed = List("Dear Ann,", "", "Thanks for the notes.", "See you Tuesday,", "at ten.", "", "Matt")
      typed.zipWithIndex.foreach { (line, i) =>
        if (i > 0) enter()
        if (line.nonEmpty) this.typed(line)
      }
      area.value() shouldBe typed.mkString("\n")
      val markdown = editor.markdown
      // each line of it a line typed, a break within a paragraph a hard one
      markdown.split("\n", -1).map(_.stripSuffix("\\")).toList shouldBe typed
      editor.document().html should include("<br")
      editor.setMarkdown(markdown)
      Abi.eui_test_pump(30.0)
      editor.markdown shouldBe markdown
      area.value() shouldBe typed.mkString("\n")
    }
    "follow its own width, whatever it was made with" in onScreen { (editor, area) =>
      editor.size.width @= 228.0
      Abi.eui_test_pump(30.0)
      area.size.width() shouldBe 228.0
      editor.size.width @= 790.0
      Abi.eui_test_pump(30.0)
      area.size.width() shouldBe 790.0
      area.field.get.size.width() should be > 700.0
    }
  }
}
