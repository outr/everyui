package everyui.app

import everyui.component.types.TextOverflow
import everyui.component.{Button, ButtonStyle, Column, Container, IconButton, Row, ScrollContainer, TextInput, TextView}
import everyui.font.MaterialIcon
import everyui.list.{ListRow, VirtualList}
import everyui.rich.RichTextEditor
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** What one tap does while the keyboard is up: a field with the keyboard, in the middle of what the keyboard leaves, so
  * that all of it moves as the keyboard goes, and under it a list whose row a tap chooses at once; a rich editor in a
  * scroll, which a tap gives the keyboard; and two buttons whose words are wider than the card they are in, one ending them
  * in an ellipsis and one wrapping them.
  *
  *   [ui] taps chose Row 2
  *   [ui] taps writing true
  *   [ui] taps buttons ok */
object TapsDemo {
  def run(): Unit = {
    if (Platform.launchArg("ellipsis") != "0") TextOverflow.default @= TextOverflow.Ellipsis
    ui.backgroundColor := Theme.background()
    val wide = math.min(340.0, ui.size.width() - 32.0)
    val around = new Container
    around.size.width @= wide
    around.size.height @= 330.0
    around.position.left @= 16.0
    around.position.top := math.max(8.0, (ui.size.height() - 330.0) / 2.0)

    val field = new TextInput("Search", width = wide)
    val rows = new VirtualList[String](Var(Vector.tabulate(5)(i => "Row " + i.toString)), s => s, s => s, 36.0)(
      () => new ListRow[String] {
        children += new TextView {
          content := item().getOrElse("")
          font.size @= 14.0
          color := Theme.text()
          position.left @= 8.0
          position.top @= 9.0
        }
      })
    rows.size.width @= wide
    rows.size.height @= 180.0
    rows.position.top := field.size.height() + 8.0
    rows.activated.attach(s => Platform.log("taps activated " + s))
    rows.selection.keys.attach(k => if (k.nonEmpty) Platform.log("taps chose " + k.mkString(",")))

    val card = new Container
    card.backgroundColor := Theme.surface()
    card.size.width @= wide
    card.size.height @= 72.0
    val editor = new RichTextEditor(width = wide - 16.0, minHeight = 56.0)
    editor.placeholder @= "Write your message"
    editor.position.left @= 8.0
    editor.position.top @= 8.0
    editor.typing.attach(t => Platform.log("taps writing " + t.toString))
    card.children += editor
    val scroll = new ScrollContainer
    scroll.size.width @= wide
    scroll.size.height @= 72.0
    scroll.content.children += card
    scroll.position.top := rows.position.top() + 188.0
    around.children += field
    around.children += rows
    around.children += scroll
    ui.children += around

    // a button beside other words in a row given no width, in a column given none, filled once it is on the screen, in a
    // card that has one (a reply's original, folded)
    val words = "▸ On Thu, 31 Dec 2026 at 23:31, Priya Raman <priya@example.com> wrote:"
    val long = new Button(words, () => (), ButtonStyle.Text, None, 12.0)
    val wrapped = new Button(words, () => (), ButtonStyle.Text, None, 12.0)
    wrapped.labelLines @= 0
    val slot = Column(6.0)()
    val box = Column(10.0, padding = 16.0)(slot)
    box.backgroundColor := Theme.surface()
    box.size.width := wide
    box.position.left @= 16.0
    box.position.top := ui.size.height() - 160.0
    ui.children += box
    List(long, wrapped).foreach(b => slot.children += Row(4.0, middle = true)(b,
      TextView("read only", 11.0, Theme.muted()), new IconButton(MaterialIcon.MoreVert, "More")))

    Platform.after(0.5, () => field.focus())
    Platform.after(1.5, () => {
      val room = wide - 32.0
      Platform.log(if (long.size.width() > room || wrapped.size.width() > room)
        "[error] taps: in " + room + " a button cut is " + long.size.width() + " and one wrapped " + wrapped.size.width()
      else if (wrapped.size.height() <= long.size.height()) "[error] taps: a button that wraps is one line tall"
      else "taps buttons ok")
    })
  }
}
