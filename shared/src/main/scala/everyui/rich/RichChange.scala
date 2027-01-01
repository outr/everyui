package everyui.rich

/** What turns one rich document's blocks into another's, for a surface told only what changed: `removed` blocks from
  * `from` on, and `blocks` in their place. A key typed changes one block of a long document. */
case class RichChange(from: Int, removed: Int, blocks: Vector[RichBlock])

object RichChange {
  def between(before: Vector[RichBlock], after: Vector[RichBlock]): RichChange = {
    val most = math.min(before.length, after.length)
    var from = 0
    while (from < most && same(before(from), after(from))) from += 1
    var kept = 0
    while (kept < most - from && same(before(before.length - 1 - kept), after(after.length - 1 - kept))) kept += 1
    RichChange(from, before.length - from - kept, after.slice(from, after.length - kept))
  }

  // (an edit keeps the blocks it does not touch, so most are the very same)
  private def same(a: RichBlock, b: RichBlock): Boolean = (a eq b) || a == b
}
