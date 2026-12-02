package everyui.table

import everyui.component.MaterialIconView
import everyui.theme.Theme
import reactify.*

/** The tick box that leads a row of a `VirtualTable` with `checks` on: ticked while its row is chosen. The table takes
  * a click on it (`VirtualTable.checks`). */
class CheckCell[T] extends GridCell[T] {
  // its glyphs and their size (`VirtualTable.defaults.look`), read as it is made
  private val cellLook: GridLook = VirtualTable.defaults.look()
  val box: MaterialIconView = new MaterialIconView(cellLook.unchecked, cellLook.checkGlyph) {
    icon := (if (selected()) cellLook.checked else cellLook.unchecked)
    color := (if (selected()) Theme.accent() else Theme.muted())
    position.left := (CheckCell.this.size.width() - cellLook.checkGlyph) / 2.0
    position.top := (CheckCell.this.size.height() - cellLook.checkGlyph) / 2.0
  }
  cursor @= "pointer"
  children += box

  override def kind: String = "CheckCell"
}
