package everyui.richpage

import everyui.component.{Column, Container, ScrollContainer, TextView}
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
  *  - `heading()`: the block the caret is in made a heading, as a toolbar's button does.
  *
  * In the room below, a composer's line: a rich-text editor 400 wide and 40 high, growing to 360 (the page's last
  * `.everyui-rich`). Through `window.everyuiLine`:
  *
  *  - `focus()`: it focused;
  *  - `height()`: its height (`size.height`);
  *  - `markdown()`: its document as Markdown;
  *  - `set(md)`: its document set, as a message sent empties it;
  *  - `suggest(md)`: a suggestion offered, an empty one taking it away. */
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
    val below = new Container {
      size.width @= 600.0
      size.height @= 400.0
      children += line
    }
    val body = Column(16.0)(above, editor, below)
    body.position.left @= 16.0
    val thread = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    thread.content.children += body
    ui.children += thread
    val api = sjs.Dynamic.literal(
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
    Platform.after(0.3, () => Platform.log("rich page ready"))
  }
}
