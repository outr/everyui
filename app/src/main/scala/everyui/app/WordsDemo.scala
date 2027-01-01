package everyui.app

import everyui.clipboard.Clipboard
import everyui.component.{Container, RichText, TextView}
import everyui.render.Platform
import everyui.text.{TextArea, TextRun}
import everyui.theme.{Palette, Theme}
import everyui.ui
import reactify.*

/** Links in words, words selected and copied, and where given words lie (`demo=words`): a paragraph with a link that
  * wraps, a mention of the app's own, code words and a marked passage; two more paragraphs the selection runs on into,
  * the second in a list's item; words under a menu of the app's own, which a hold opens while two taps select; a line
  * blurred; and code with tabs in a field and in a label under it, their columns to be one under the other.
  *
  * It looks for itself, once it is drawn, whether the link's letters are found where they are said to be and, where the
  * platform selects text, whether all of it selected reads and copies as it should, and logs `words ok`, or `words
  * WRONG: ...` with what was not so. Each link followed is logged as `words followed <href>`, a tap on the paragraph
  * that is on no link as `words clicked`. By hand on a phone: tap the link and the mention; hold the link (its menu);
  * hold a word, drag on, move the handles into the next paragraph, Copy; scroll from the words; tap outside.
  * `theme=light` for the light palette. */
object WordsDemo {
  private val link: String = "https://everyui.com/docs"
  private val told: String = "Read the guide to words, which is long enough to wrap on a phone"

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    ui.backgroundColor := Theme.background()
    val wide = math.min(340.0, ui.size.width() - 32.0)
    val accent = Theme.accent().toHex
    val first = RichText(List(
      TextRun("Code: "), TextRun("val x = 1", family = "Roboto Mono", background = "#80808040"), TextRun(". "),
      TextRun(told, color = accent, underline = true, href = link, title = "The guide"),
      TextRun(" or ask "), TextRun("@ann", color = accent, weight = 700, href = RichText.action + "ann"),
      TextRun(", and "), TextRun("this passage is marked", mark = "#ffb30060", markLine = "#ffb300"), TextRun(".")),
      wide, 16.0, 1.5)
    first.follow = href => Platform.log("words followed " + href)
    val second = RichText(List(TextRun("A second paragraph, with "), TextRun("bold", weight = 700),
      TextRun(" in it, for the selection to run on into.")), wide, 16.0, 1.5)
    val third = RichText(List(TextRun("And an item of a list.")), wide, 16.0, 1.5)
    first.copyAs @= "p"
    second.copyAs @= "p"
    val page = new Container
    page.selectable @= true
    page.position.left @= 16.0
    page.position.top @= 16.0
    page.size.width @= wide
    second.position.top := first.size.height() + 12.0
    val item = new Container
    item.copyAs @= "li"
    item.children += third
    item.size.width @= wide
    item.size.height := third.size.height()
    val list = new Container
    list.copyAs @= "ul"
    list.size.width @= wide
    list.size.height := item.size.height()
    list.position.top := second.position.top() + second.size.height() + 12.0
    list.children += item
    page.size.height := list.position.top() + list.size.height()
    page.children += first
    page.children += second
    page.children += list

    val held = RichText(List(TextRun("Held, these words have the app's menu; two taps select one.")), wide, 16.0, 1.5)
    held.selectable @= true
    held.position.left @= 16.0
    held.position.top := page.position.top() + page.size.height() + 20.0
    everyui.menu.Menu.context(held)(List(everyui.menu.MenuItem("The app's own", () => Platform.log("words menu"))))

    val soft = new TextView {
      content @= "Blurred on its own"
      font.size @= 20.0
      color := Theme.text()
      blur @= 3.0
    }
    soft.position.left @= 16.0
    soft.position.top := held.position.top() + held.size.height() + 20.0

    val code = "a\tb\tc\n\tb\tc"
    val field = new TextArea("Code", wide)
    field.code @= true
    field.value @= code
    field.position.left @= 16.0
    field.position.top := soft.position.top() + soft.size.height() + 20.0
    val under = new TextView {
      content @= code
      font.family @= TextArea.codeFace
      font.size @= 14.0
      tabSize @= TextArea.codeTabs
      color := Theme.text()
    }
    under.position.left @= 26.0
    under.position.top := field.position.top() + field.size.height() + 12.0
    // (what answers a click cannot be selected itself: the click is heard by what the page is in)
    val around = new Container
    around.size.width := ui.size.width()
    around.size.height := page.position.top() + page.size.height()
    around.children += page
    around.event.click.attach(_ => Platform.log("words clicked"))
    List(around, held, soft, field, under).foreach(c => ui.children += c)
    Platform.after(1.0, () => look(page, first))
  }

  private def look(page: Container, first: RichText): Unit = {
    var wrong: List[String] = Nil
    def check(what: String, holds: Boolean): Unit = if (!holds) wrong = what :: wrong
    val before = "Code: val x = 1. ".length
    val boxes = first.wordBoxes(before, before + told.length)
    if (Platform.nativeInput() || boxes.nonEmpty) {
      check("the link's boxes", boxes.size > 1)
      boxes.foreach { b =>
        val found = first.linkAt(b.x + b.width / 2.0, b.y + b.height / 2.0)
        check("the link in its box", found.exists(l => l.href == link && l.text == told))
      }
      check("nothing beside the words", first.linkAt(-4.0, 4.0).isEmpty)
    }
    if (Platform.selectsText()) {
      page.node.selectText()
      val words = Platform.selectedText()
      check("the selection's words", words.contains(told) && words.contains("A second paragraph, with bold in it"))
      check("the selection held", page.node.holdsSelection())
      val rich = Clipboard.selection()
      check("the HTML", rich.exists(r => r._1.contains("<strong>bold</strong>") && r._1.contains("<code>val x = 1</code>") &&
        r._1.contains("href=\"" + link + "\"") && r._1.contains("<li>")))
      Platform.log("words copy as " + rich.map(_._2).getOrElse("nothing"))
    }
    Platform.log(if (wrong.isEmpty) "words ok" else "words WRONG: " + wrong.reverse.mkString("; "))
  }
}
