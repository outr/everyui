package everyui.theme

import everyui.font.MaterialIcon
import everyui.seam.Token

/** The glyphs EveryUI's own parts draw, by what they mean (icon roles), each a Token: an app with its own icon set
  * sets the roles once and every built-in follows. Each starts as the Material glyph EveryUI draws today.
  *
  * {{{
  *   Icons.close @= MaterialIcon.named("cancel")
  * }}} */
object Icons {
  val copy: Token[MaterialIcon] = new Token(MaterialIcon.ContentCopy)
  val close: Token[MaterialIcon] = new Token(MaterialIcon.Close)
  val more: Token[MaterialIcon] = new Token(MaterialIcon.MoreVert)
  val add: Token[MaterialIcon] = new Token(MaterialIcon.Add)
  val done: Token[MaterialIcon] = new Token(MaterialIcon.Check)
  val expand: Token[MaterialIcon] = new Token(MaterialIcon.ExpandMore)
  val collapse: Token[MaterialIcon] = new Token(MaterialIcon.ExpandLess)
  val next: Token[MaterialIcon] = new Token(MaterialIcon.ChevronRight)
  val previous: Token[MaterialIcon] = new Token(MaterialIcon.ChevronLeft)
  val send: Token[MaterialIcon] = new Token(MaterialIcon.Send)
  val attach: Token[MaterialIcon] = new Token(MaterialIcon.AttachFile)
  val download: Token[MaterialIcon] = new Token(MaterialIcon.Download)
  val checked: Token[MaterialIcon] = new Token(MaterialIcon.CheckBox)
  val unchecked: Token[MaterialIcon] = new Token(MaterialIcon.CheckBoxOutlineBlank)
  val sortUp: Token[MaterialIcon] = new Token(MaterialIcon.ArrowUpward)
  val sortDown: Token[MaterialIcon] = new Token(MaterialIcon.ArrowDownward)
  val undo: Token[MaterialIcon] = new Token(MaterialIcon.Undo)
  val redo: Token[MaterialIcon] = new Token(MaterialIcon.Redo)
  val remove: Token[MaterialIcon] = new Token(MaterialIcon.Remove)
  val warning: Token[MaterialIcon] = new Token(MaterialIcon.Warning)
}
