package everyui.render

import everyui.component.Component
import everyui.markdown.{MarkdownContext, MarkdownTable, MdBlock}
import everyui.qt.Abi

import scala.scalanative.unsafe.*

/** Tables that sort, filter, copy and export (`everyui.table.DataTable`): every Markdown table is one here, and words
  * sort in the language's own order (Qt's QCollator, as the JavaFX desktop's java.text.Collator). */
object TableAccess {
  /** Whether a Markdown table is a `DataTable` here: it is. */
  def rich(): Boolean = true
  /** `table` drawn as a `DataTable`. */
  def markdown(table: MdBlock.TableBlock, ctx: MarkdownContext, width: => Double): Component =
    MarkdownTable(table, ctx, width)
  /** Whether `view`, drawn for a table, took `now` in place: rows come and change as an answer streams in. */
  def update(view: Component, now: MdBlock.TableBlock): Boolean = MarkdownTable.update(view, now)
  /** `a` against `b` in the language's own order. */
  def collate(a: String, b: String): Int = Zone.acquire { implicit z =>
    Abi.eui_collate(toCString(a), toCString(b), toCString(everyui.i18n.Strings.language().code.replace('_', '-')))
  }
}
