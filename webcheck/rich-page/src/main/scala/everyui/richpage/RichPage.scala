package everyui.richpage

import everyui.chat.Composer
import everyui.component.{Column, Container, ScrollContainer, TextView}
import everyui.keymap.{Chord, Keymap, OptionTyping}
import everyui.render.Platform
import everyui.rich.{BlockKind, RichTextEditor}
import everyui.theme.Theme
import everyui.ui

import scala.scalajs.js as sjs

/** The page webcheck's RichEditCheck drives: a message being written, as Matt wrote an email (2026-12-03), in a thread
  * that scrolls: room above, a rich-text editor 600 wide growing to 700 high, and room below, in a page as tall as the
  * window. Through `window.everyuiRich`:
  *
  *  - `focus()`: the editor focused, its caret where it was;
  *  - `markdown()`: its document as Markdown;
  *  - `heading()`: the block the caret is in made a heading, as a toolbar's button does;
  *  - `ran()`: how often the app's commands on Alt+K and Alt+A have run, which win inside the editor;
  *  - `letters()`: those give way on a Mac only to a letter (`Keymap.optionTyping`).
  *
  * In the room below, a composer's line: a rich-text editor 400 wide and 40 high, growing to 360 (the page's last
  * `.everyui-rich`). Through `window.everyuiLine`:
  *
  *  - `focus()`: it focused;
  *  - `height()`: its height (`size.height`);
  *  - `markdown()`: its document as Markdown;
  *  - `set(md)`: its document set, as a message sent empties it;
  *  - `suggest(md)`: a suggestion offered, an empty one taking it away.
  *
  * Under it, two composers 560 wide, a rich one (`Composer.rich`) and a plain one, for their last line level with Send
  * as they grow (Voidcraft, 2026-12-20; made before the line, so the line is still the page's last `.everyui-rich`).
  * Through `window.everyuiComposers`: `focus(rich)`, its field focused. */
object RichPage {
  def main(args: Array[String]): Unit = {
    ui.backgroundColor := Theme.background()
    val editor = new RichTextEditor(width = 600.0, minHeight = 96.0, maxHeight = 700.0)
    val above = new TextView {
      content @= "Above the message"
      color := Theme.muted()
      size.height @= 300.0
    }
    val line = new RichTextEditor(width = 400.0, minHeight = 40.0, maxHeight = 360.0)
    line.placeholder @= "Message"
    val richComposer = new Composer(_ => (), width = 560.0)
    richComposer.rich @= true
    richComposer.position.top @= 420.0
    val plainComposer = new Composer(_ => (), width = 560.0)
    plainComposer.position.top @= 620.0
    val below = new Container {
      size.width @= 600.0
      size.height @= 820.0
      children ++= List(richComposer, plainComposer, line)
    }
    val body = Column(16.0)(above, editor, below)
    body.position.left @= 16.0
    val thread = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    thread.content.children += body
    ui.children += thread
    var ran = 0
    List("K", "A").foreach(k => Keymap.global.add("rich.alt" + k, "Alt " + k, Chord(k, alt = true))(ran += 1).inEmbeds @= true)
    val api = sjs.Dynamic.literal(
      ran = (() => ran): sjs.Function0[Int],
      letters = (() => Keymap.optionTyping @= OptionTyping.Letters): sjs.Function0[Unit],
      focus = (() => editor.focus()): sjs.Function0[Unit],
      markdown = (() => editor.markdown): sjs.Function0[String],
      heading = (() => editor.setKind(BlockKind.Heading(1))): sjs.Function0[Unit])
    sjs.Dynamic.global.window.updateDynamic("everyuiRich")(api)
    val lineApi = sjs.Dynamic.literal(
      focus = (() => line.focus()): sjs.Function0[Unit],
      height = (() => line.size.height()): sjs.Function0[Double],
      markdown = (() => line.markdown): sjs.Function0[String],
      set = ((md: String) => line.setMarkdown(md, atEnd = true)): sjs.Function1[String, Unit],
      suggest = ((md: String) => line.suggestion @= (if (md.isEmpty) None else Some(md))): sjs.Function1[String, Unit])
    sjs.Dynamic.global.window.updateDynamic("everyuiLine")(lineApi)
    val composersApi = sjs.Dynamic.literal(
      focus = ((rich: Boolean) => (if (rich) richComposer else plainComposer).focusField()): sjs.Function1[Boolean, Unit])
    sjs.Dynamic.global.window.updateDynamic("everyuiComposers")(composersApi)
    Platform.after(0.3, () => Platform.log("rich page ready"))
  }
}
