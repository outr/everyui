package everyui.markdown

import everyui.component.{Component, RichText, ScrollContainer}
import everyui.i18n.Direction
import everyui.spatial.Rect
import everyui.text.Bidi

/** Where a stretch of words in a paragraph is drawn, from the corner of a view that holds it: what
  * `MarkdownView.passageBoxes` and `passageAt` read, and words drawn plain (`everyui.chat.MarkedWords`) alike. Nothing
  * is kept: each is read as it is asked, off the words as they are laid out then. */
private[everyui] object PassageBoxes {
  /** Whether `c` and all it is in are shown. */
  def drawn(c: Component): Boolean = !c.takenApart && c.shownNow && (c.parent.get match {
    case Some(p) => drawn(p)
    case None => true
  })

  /** The words of `text`, in `view`, from character `from` up to `to`: a box for each line they are on, in the order they
    * read. */
  def of(view: Component, text: RichText, from: Int, to: Int): Vector[PassageBox] = {
    val all = lines(pieces(view, text, from, to))
    if (all.isEmpty) Vector.empty
    else {
      val rtl = Bidi.rightToLeft(text.direction.get.value, text.runs.get.map(_.text).mkString, Direction.rtl())
      all.map(r => PassageBox(r.x, r.y, r.width, r.height, rtl))
    }
  }

  /** Whether a letter of them is under `x`, `y`, from `view`'s corner. */
  def under(view: Component, text: RichText, from: Int, to: Int, x: Double, y: Double): Boolean =
    pieces(view, text, from, to).exists(r => x >= r.x && x < r.right && y >= r.y && y < r.bottom)

  /** Whether `x`, `y`, from `view`'s corner, is in `text`'s own box: asked before its letters are. */
  def near(view: Component, text: RichText, x: Double, y: Double): Boolean = {
    val left = text.absoluteLeft - view.absoluteLeft
    val top = text.absoluteTop - view.absoluteTop
    x >= left && y >= top && x < left + text.size.width() && y < top + text.size.height()
  }

  // the letters' boxes as the platform lays them out (one for each stretch on a line, several where the line holds words
  // of both directions), from `view`'s corner, cut to what shows of whatever scrolls them (a table wider than the view)
  private def pieces(view: Component, text: RichText, from: Int, to: Int): Vector[Rect] =
    if (to <= from || !drawn(text)) Vector.empty
    else {
      val left = text.absoluteLeft - view.absoluteLeft
      val top = text.absoluteTop - view.absoluteTop
      // (no wider than the words' own box: the space a line broke at can hang past it)
      val wide = text.size.width()
      var out = text.wordBoxes(from, to).flatMap(r => cut(r, Rect(0.0, r.y, wide, r.height)))
        .map(r => Rect(r.x + left, r.y + top, r.width, r.height))
      var at = text.parent.get
      while (out.nonEmpty && at.nonEmpty && !(at.get eq view)) {
        at.get match {
          case s: ScrollContainer =>
            val x = s.absoluteLeft - view.absoluteLeft
            val y = s.absoluteTop - view.absoluteTop
            out = out.flatMap(r => cut(r, Rect(x, y, s.size.width(), s.size.height())))
          case _ => ()
        }
        at = at.get.parent.get
      }
      out
    }

  // what of `r` is in `to`: none where nothing is
  private def cut(r: Rect, to: Rect): Option[Rect] = {
    val left = math.max(r.x, to.x)
    val top = math.max(r.y, to.y)
    val right = math.min(r.right, to.right)
    val bottom = math.min(r.bottom, to.bottom)
    if (right > left && bottom > top) Some(Rect(left, top, right - left, bottom - top)) else None
  }

  /** `pieces`, in the order they read, those on a line as one: two are where they share more than half the height of the
    * less tall (a code span's letters are less tall than the words beside it). */
  def lines(pieces: Vector[Rect]): Vector[Rect] = {
    var out: Vector[Rect] = Vector.empty
    pieces.foreach { r =>
      val shared = if (out.isEmpty) 0.0 else math.min(out.last.bottom, r.bottom) - math.max(out.last.y, r.y)
      if (out.nonEmpty && shared > math.min(out.last.height, r.height) / 2.0) out = out.updated(out.size - 1, out.last.union(r))
      else out = out :+ r
    }
    out
  }
}
