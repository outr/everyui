package everyui.rich

import everyui.component.{Container, ScrollContainer, ToggleButton}
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.i18n.Words
import everyui.layout.HorizontalLayout
import everyui.theme.Theme
import reactify.*

/** A rich editor's formatting toolbar, as a chat's composer has it: bold, italic, underline and strikethrough, a link,
  * numbered and bulleted lists, a quote, code and a block of code. Each button is lit while its format is on across all
  * that is chosen in `editor` (a mark every chosen character has, a kind every chosen block is), so marks combine and a
  * mixed selection shows a mark off; a press toggles it there (`RichTextEditor.toggleMark`, `toggleKind`), at a caret on
  * the words typed next, and gives the editor the focus back. Link asks for an address (`askLink`, the app's: a
  * composer's asks in a small dialog). No wider than `maxWidth`: past it the buttons scroll sideways, as a phone's
  * keyboard row does.
  *
  * {{{
  *   val bar = new FormatBar(editor, () => askForLink())
  *   bar.maxWidth := panel.size.width()
  * }}} */
class FormatBar(editor: RichTextEditor, askLink: () => Unit) extends Container {
  /** The most room it takes across, its padding with it: past it its buttons scroll sideways. */
  val maxWidth: Var[Double] = own(Var(10000.0))

  // its room about its buttons and between them (`Theme.density`), read as it is made
  private val pad: Double = Theme.density().of(4.0)
  private val gap: Double = Theme.density().of(2.0)
  private val side: Double = Theme.density().of(ToggleButton.side)

  private def mark(m: Mark, glyph: MaterialIcon, name: => String): FormatBarButton =
    new FormatBarButton(glyph, name, editor.marks().contains(m), () => run(() => editor.toggleMark(m)))
  private def block(k: BlockKind, glyph: MaterialIcon, name: => String): FormatBarButton =
    new FormatBarButton(glyph, name, {
      editor.document()
      editor.selection()
      editor.allKinds(k)
    }, () => run(() => editor.toggleKind(k)))

  /** Its buttons, in order: bold, italic, underline, strikethrough, link, numbered list, bulleted list, quote, code and
    * code block. */
  val buttons: List[FormatBarButton] = List(
    mark(Mark.Bold, MaterialIcon.FormatBold, Words("keys.bold")),
    mark(Mark.Italic, MaterialIcon.FormatItalic, Words("keys.italic")),
    mark(Mark.Underline, MaterialIcon.FormatUnderlined, Words("keys.underline")),
    mark(Mark.Strike, MaterialIcon.StrikethroughS, FormatBar.strike),
    new FormatBarButton(MaterialIcon.InsertLink, Words("keys.link"), Mark.link(editor.marks()).nonEmpty, () => askLink()),
    block(BlockKind.Numbered(), MaterialIcon.FormatListNumbered, FormatBar.numbered),
    block(BlockKind.Bullet(), MaterialIcon.FormatListBulleted, FormatBar.bulleted),
    block(BlockKind.Quote, MaterialIcon.FormatQuote, FormatBar.quote),
    mark(Mark.Code, MaterialIcon.Code, FormatBar.code),
    block(BlockKind.Code(), MaterialIcon.DataObject, FormatBar.codeBlock))

  private val scroll = new ScrollContainer(horizontal = true) {
    size.width := math.max(0.0, math.min(maxWidth() - pad * 2.0, content.size.width()))
    size.height @= side
    content.layout @= Some(HorizontalLayout(gap, middle = true))
    content.children ++= buttons
  }
  scroll.position.left @= pad
  scroll.position.top @= pad
  size.width := scroll.size.width() + pad * 2.0
  size.height @= side + pad * 2.0
  radius @= Theme.shape().corner(Theme.shape().button, 10.0)
  backgroundColor := Theme.raised()
  borderWidth @= 1.0
  borderColor := Theme.border()
  semantics := Semantics("toolbar", label = FormatBar.formatting)
  children += scroll

  /** The button named `name` (its tooltip), if there is one. */
  def button(name: String): Option[FormatBarButton] = buttons.find(_.label == name)

  // a press: its command, and the focus back on the editor to go on typing
  private def run(command: () => Unit): Unit = {
    command()
    editor.focus()
  }

  override def kind: String = "FormatBar"
}

object FormatBar {
  /** What the toolbar and its buttons say, in the language in use (Words' "rich." keys; bold, italic, underline and link
    * are the keys' own, "keys.bold" …). */
  def strike: String = Words("rich.strike")
  def code: String = Words("rich.code")
  def codeBlock: String = Words("rich.codeBlock")
  def quote: String = Words("rich.quote")
  def numbered: String = Words("rich.numbered")
  def bulleted: String = Words("rich.bulleted")
  /** The toolbar's name, and the button that shows or hides it. */
  def formatting: String = Words("rich.formatting")
  /** What a link's address is asked under. */
  def addLink: String = Words("rich.addLink")
}
