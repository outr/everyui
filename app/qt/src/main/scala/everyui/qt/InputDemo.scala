package everyui.qt

import everyui.component.types.{PasteAction, TextRange}
import everyui.component.{Column, Container, InputView, ScrollContainer, TextInput}
import everyui.render.Platform
import everyui.text.TextArea
import everyui.ui

/** `--demo=input` (the Qt example only): what a person does with the pointer, the wheel, a finger, the keys and an input
  * method, for the check that it reaches the app alike whichever renderer draws the window (QtWindowInputSpec, its walk
  * handing everything to the window as the system does). At their places in a 900 by 640 window (`at`): a card that
  * takes the focus and shows a pointing hand, logging the pointer's down, up, click, enter, leave, move and menu, and files dropped on it;
  * labelled fields (TextInput: "alpha beta gamma", a password, a read-only "fixed words here") and a code box, each
  * logging its words (the password's length alone) and its editor's selection; and, on a page that scrolls, a box of
  * forty lines logging how far its words and the page have scrolled and whether its thin bar shows. Logs `input ids
  * <name>=<node> ...` (the editors' nodes) and `input up` once drawn, `input path <path>` as Back and Forward step, and
  * `input pasted <words>` for a paste the field is offered (which it takes in capitals), and `input tapped Shift` as a
  * double-tap of Shift runs its command. */
object InputDemo {
  /** Each part's box in the window: left, top, width, height (a labelled field's own editor, inside its frame). */
  val at: Map[String, (Double, Double, Double, Double)] = Map(
    "card" -> (20.0, 20.0, 200.0, 80.0),
    "field" -> (34.0, 136.0, 292.0, 22.0),
    "secret" -> (34.0, 202.0, 292.0, 22.0),
    "readonly" -> (34.0, 268.0, 292.0, 22.0),
    "code" -> (20.0, 320.0, 300.0, 100.0),
    "page" -> (360.0, 20.0, 500.0, 300.0),
    // the box of lines on the page, 40 below its top, as the page shows it unscrolled
    "area" -> (360.0, 60.0, 300.0, 120.0))

  private def placed(c: everyui.component.Component, name: String): Unit = {
    val (l, t, w, h) = at(name)
    c.position.left @= l
    c.position.top @= t
    c.size.width @= w
    c.size.height @= h
  }

  private def editorOf(t: TextInput): Option[InputView] = t.children().collectFirst { case v: InputView => v }

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#f4f4f4")
    def log(words: String): Unit = Platform.log("input " + words)
    val card = new Container
    placed(card, "card")
    card.backgroundColor @= everyui.Color.fromHex("#c8d4e8")
    card.radius @= 8.0
    card.focusable @= true
    card.cursor @= "pointer"
    val p = card.event.pointer
    p.down.attach(e => log("card down " + e.x.round + " " + e.y.round))
    p.up.attach(e => log("card up " + e.x.round + " " + e.y.round))
    p.enter.attach(_ => log("card enter"))
    p.leave.attach(_ => log("card leave"))
    p.move.attach(e => log("card move " + e.x.round + " " + e.y.round))
    p.menu.attach { e =>
      log("card menu " + e.x.round + " " + e.y.round)
      e.consume()
    }
    card.event.click.attach(_ => log("card click"))
    everyui.file.Files.dropTarget(card)(over => log("card over " + over))(files => log("card dropped " + files.map(_.name).mkString(",")))

    // a labelled field (TextInput), its editor at its box (its frame 14 to the left and 26 above it)
    def field(name: String, secure: Boolean, words: String): TextInput = {
      val (l, t, w, _) = at(name)
      val f = new TextInput(name, secure, w + 28.0)
      f.position.left @= l - 14.0
      f.position.top @= t - 26.0
      f.value @= words
      f.value.attach(v => log(name + " value " + (if (secure) v.length.toString else v)))
      editorOf(f).foreach(_.selected.attach((r: TextRange) => log(name + " selected " + r.start + " " + r.end)))
      f
    }
    val plain = field("field", secure = false, "alpha beta gamma")
    plain.pasted @= Some { words =>
      log("pasted " + words)
      PasteAction.InsertText(words.toUpperCase)
    }
    val secret = field("secret", secure = true, "")
    val fixed = field("readonly", secure = false, "fixed words here")
    fixed.readOnly @= true

    val code = new TextArea(width = at("code")._3, minHeight = at("code")._4, maxHeight = at("code")._4)
    code.position.left @= at("code")._1
    code.position.top @= at("code")._2
    code.code @= true
    code.value @= "def main = 1"
    code.value.attach(t => log("code value " + t.replace("\t", "\\t").replace("\n", "\\n")))

    val area = new TextArea(width = at("area")._3, minHeight = at("area")._4, maxHeight = at("area")._4)
    area.value @= (1 to 40).map(i => "line " + i).mkString("\n")
    val above = new Container
    above.size.width @= 100.0
    above.size.height @= 40.0
    val below = new Container
    below.size.width @= 100.0
    below.size.height @= 900.0
    val page = new ScrollContainer
    placed(page, "page")
    page.content.children += Column(0.0)(above, area, below)

    ui.children ++= List(card, plain, secret, fixed, code, page)
    // a double-tap of Shift, as Voidcraft binds Search Everywhere to it, logged as it runs; its window long, so a tap a
    // loaded machine draws out still counts, and what keeps one from running is a key or words between, never the clock
    everyui.keymap.Keymap.doubleTapWindow @= 10000.0
    everyui.keymap.Keymap.global.add("tapped", "Search", everyui.keymap.Chord.parse("Shift Shift"))(log("tapped Shift"))
    // the editors' nodes, by which the walk's `focus` names what has the keyboard
    val names = List("field" -> editorOf(plain), "secret" -> editorOf(secret), "readonly" -> editorOf(fixed),
      "code" -> code.field, "area" -> area.field).collect { case (n, Some(v)) => n -> v }
    Platform.onPath(path => log("path " + path))
    Platform.pushPath("/input/a")
    Platform.pushPath("/input/b")

    // what is read rather than heard, said as it changes: the box's words and the page scrolled, the thin bar shown
    var said = ""
    def watch(): Unit = {
      val bar = new Array[Double](5)
      area.field.foreach(f => Abi.eui_test_area_bar(f.node.sg, 0, bar))
      val now = "scrolled " + area.field.map(_.scrolled().round).getOrElse(0L) + " page " + page.offset().round +
        " bar " + bar(2).toInt
      if (now != said) {
        said = now
        log(now)
      }
      Platform.after(0.05, () => watch())
    }
    Platform.after(0.5, () => {
      log("ids " + names.map((n, v) => n + "=" + v.node.sg).mkString(" "))
      log("up")
      watch()
    })
  }
}
