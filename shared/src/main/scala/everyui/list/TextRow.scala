package everyui.list

import reactify.*

/** A row of text: the item's label, dressed as `decorate` says (an icon, a colour, a badge). What `VirtualList.text`
  * makes. */
class TextRow[T](labelOf: T => String, decorate: T => Decoration = (_: T) => Decoration.plain) extends ListRow[T] {
  // the room before its words (`ListLook`), read as it is made
  private val wordsInset: Double = VirtualList.defaults.look().inset
  val label: RowLabel = new RowLabel(if (editing()) "" else item().map(labelOf).getOrElse(""),
    item().map(decorate).getOrElse(Decoration.plain), TextRow.this.size.width() - wordsInset,
    TextRow.this.size.height())
  label.position.left := ListRow.along(wordsInset, label.size.width(), size.width())
  children += label
  // the app's words for it, else its own where they are cut short
  tip := item().flatMap(t => decorate(t).tooltip).orElse(label.cut())

  override def editStart: Double = wordsInset + label.textStart
}
