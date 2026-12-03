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
  *  - `heading()`: the block the caret is in made a heading, as a toolbar's button does. */
object RichPage {
  def main(args: Array[String]): Unit = {
    ui.backgroundColor := Theme.background()
    val editor = new RichTextEditor(width = 600.0, minHeight = 96.0, maxHeight = 700.0)
    val above = new TextView {
      content @= "Above the message"
      color := Theme.muted()
      size.height @= 300.0
    }
    val below = new Container {
      size.width @= 600.0
      size.height @= 400.0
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
    Platform.after(0.3, () => Platform.log("rich page ready"))
  }
}
