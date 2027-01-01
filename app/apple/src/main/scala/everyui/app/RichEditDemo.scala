package everyui.app

import everyui.component.{Button, ButtonStyle, Row, ScrollContainer, TextView}
import everyui.component.types.WhiteSpace
import everyui.render.Platform
import everyui.rich.{BlockKind, FormatBar, Mark, RichDoc, RichPos, RichRange, RichTextEditor}
import everyui.theme.{Palette, Theme}
import everyui.ui
import reactify.*

/** Writing on an iPhone and an iPad: a rich editor on the system's text view with its toolbar, a document of every kind of
  * block that is only read (a tap on its link is followed), a suggestion to take, and speech turned into words
  * (`theme=light`, `dictate=1` starts listening by itself). In a build made to be driven (-D EVERYUI_DRIVE) it works
  * the editor as a keyboard would, two seconds in (`check=0` keeps it from that), and logs `richedit ok`, or
  * `richedit wrong` with what was. What is said is never logged: how much of it was heard is. */
object RichEditDemo {
  private val sample = "## Every kind\n\nWords **bold**, *slanted*, <u>under</u>, ~~struck~~, `code` and " +
    "[a link](https://example.com).\n\n- a bullet\n  - one further in\n- another\n\n1. first\n2. second\n\n> A quote, " +
    "which goes on for long enough to be on two lines of a phone.\n\n```\nval x = 1\nval y = 2\n```\n\n---\n\n" +
    "![the mark](/images/everyui-mark.png)\n\nThe end."

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    ui.backgroundColor := Theme.background()
    val page = new ScrollContainer
    page.size.width := ui.size.width()
    page.size.height := ui.size.height()
    val wide = Val(math.min(700.0, ui.size.width() - 32.0))

    val editor = new RichTextEditor(RichDoc.empty, width = 320.0, minHeight = 96.0, maxHeight = 320.0)
    editor.placeholder @= "Write something"
    editor.size.width := wide()
    editor.linkAsked.attach(r => editor.setLink(Some("https://example.com"), r))
    editor.document.attach(d => Platform.log("richedit document " + d.blocks.length.toString + " blocks, " +
      d.plain.length.toString + " characters"))
    val bar = new FormatBar(editor, () => editor.linkAsked @= editor.selection())
    bar.maxWidth := wide()
    bar.position.left @= 16.0
    bar.position.top @= 16.0
    editor.position.left @= 16.0
    editor.position.top := bar.position.top() + bar.size.height() + 8.0

    val said = new TextView
    said.whiteSpace @= WhiteSpace.Normal
    said.color := Theme.muted()
    said.size.width := wide()
    said.content @= (if (Platform.dictation()) "Press Dictate and speak" else "No dictation here")
    var stop: Option[() => Unit] = None
    def dictate(): Unit = stop match {
      case Some(f) => f()
      case None =>
        Platform.log("dictation started")
        stop = Some(Platform.dictate((words, settled) => {
          Platform.log("dictation heard " + words.length.toString + " characters, settled " + settled.toString)
          said.content @= words
          if (settled) editor.replace(editor.selection(), words)
        }, () => {
          stop = None
          Platform.log("dictation ended")
        }))
    }
    val row = Row(8.0)(
      new Button("Dictate", () => dictate(), ButtonStyle.Outlined),
      new Button("Suggest", () => editor.suggestion @= Some(" and this is what might come next, on as many lines as it takes"),
        ButtonStyle.Outlined))
    row.position.left @= 16.0
    row.position.top := editor.position.top() + editor.size.height() + 12.0
    said.position.left @= 16.0
    said.position.top := row.position.top() + row.size.height() + 8.0

    val shown = new RichTextEditor(RichDoc.fromMarkdown(sample), width = 320.0, minHeight = 40.0, maxHeight = 2000.0)
    shown.readOnly @= true
    shown.size.width := wide()
    shown.linkPressed.attach(_ => Platform.log("richedit link pressed"))
    shown.position.left @= 16.0
    shown.position.top := said.position.top() + said.size.height() + 16.0

    page.content.children ++= List(bar, editor, row, said, shown)
    ui.children += page
    Platform.log("richedit surface " + Platform.richEditing().toString + " dictation " + Platform.dictation().toString)
    if (Platform.launchArg("dictate") == "1") Platform.after(1.0, () => dictate())
    if (Platform.richEditing() && Platform.launchArg("check") != "0") {
      Platform.after(1.5, () => editor.focus())
      Platform.after(2.0, () => check(editor, shown))
    }
  }

  // a document as its blocks' kinds and words
  private def shape(editor: RichTextEditor): String = editor.document().blocks.map { b =>
    val kind = b.kind match {
      case BlockKind.Bullet(d) => "b" + d.toString
      case BlockKind.Numbered(d) => "n" + d.toString
      case BlockKind.Paragraph => "p"
      case BlockKind.Code(_) => "c"
      case _ => "?"
    }
    kind + ":" + b.text
  }.mkString("|")

  private def check(editor: RichTextEditor, shown: RichTextEditor): Unit = {
    val node = editor.typedIn.node
    var wrong: List[String] = Nil
    def expect(what: String, now: String, wanted: String): Unit =
      if (now != wanted) wrong = wrong :+ (what + ": " + now.replace("\n", "\\n") + " for " + wanted.replace("\n", "\\n"))
    def keys(words: List[String]): Unit = words.foreach(w => node.attemptRich("type", w))
    keys(List("Hello"))
    if (node.attemptRich("look", "").isEmpty) Platform.log("richedit not checked: the build is not one to be driven")
    else {
      expect("typed", shape(editor), "p:Hello")
      keys(List("\n", "-", " ", "one", "\n", "two"))
      expect("a list", shape(editor), "p:Hello|b0:one|b0:two")
      keys(List("\n"))
      node.attemptRich("back", "")
      expect("a list ended", shape(editor), "p:Hello|b0:one|b0:two|p:")
      // an input method's words, left alone until they are done
      node.attemptRich("mark", "に")
      node.attemptRich("mark", "にほ")
      expect("composing", shape(editor), "p:Hello|b0:one|b0:two|p:")
      node.attemptRich("unmark", "")
      expect("composed", shape(editor), "p:Hello|b0:one|b0:two|p:にほ")
      expect("the view", node.attemptRich("look", ""), "Hello\none\ntwo\nにほ")
      editor.undo()
      expect("undone", shape(editor), "p:Hello|b0:one|b0:two|p:")
      editor.select(RichRange(RichPos(0, 0), RichPos(0, 5)))
      expect("chosen", node.richSelection().map(r => r == editor.selection()).getOrElse(false).toString, "true")
      editor.toggleMark(Mark.Bold)
      expect("bold", editor.markdown.startsWith("**Hello**").toString, "true")
      editor.select(RichRange.at(RichPos(0, 5)))
      keys(List("!"))
      expect("bold typed", editor.markdown.startsWith("**Hello!**").toString, "true")
      node.attemptRich("back", "")
      editor.select(RichRange.at(RichPos(1, 0)))
      node.attemptRich("back", "")
      expect("an item made a paragraph", shape(editor), "p:Hello|p:one|b0:two|p:")
      node.attemptRich("back", "")
      expect("two joined", shape(editor), "p:Helloone|b0:two|p:")
      // (each as tall as what it holds)
      expect("grown", (shown.size.height() > 400.0).toString, "true")
      Platform.log(if (wrong.isEmpty) "richedit ok" else "richedit wrong " + wrong.mkString("; "))
    }
  }
}
