package everyui.text

/** A stretch of text in one style, in a [[everyui.component.RichText]]: anything left empty or zero is the paragraph's
  * own. A run with a `background` is a marked span (code, say), a little inset; one with an `href` is a link; `strike`
  * and `underline` draw a line through or under its letters; `letterSpacing` (pixels) is its own spacing, where the
  * paragraph's would be (`FontFeature.letterSpacing`). The backends that draw no styled runs show the words in
  * the paragraph's style (JavaFX underlines a paragraph only where all of it is underlined; a Roku's label has no
  * underline at all). A run with an `image` (an address) is that picture in place of its words, a square the height of
  * its letters with the picture fitted in it, its `text` read out and copied for it (a custom emoji's `:name:`); a
  * backend that draws no styled runs shows the words. `title` is what it says as the pointer rests on it and, after
  * its words, to a screen reader (a Markdown link's `"title"`; a link's by `Link.describe` where it has none of its
  * own): the web's `title` and `aria-description`, the platform's tooltip on the desktop and Android, nothing on a TV.
  * A run with a `mark` is part of a highlighted passage: that wash behind its letters, flush with the runs beside it
  * (no inset, unlike `background`), and a line of `markLine` under it, on the web, the desktop and Android (the wash alone
  * before Android 10); a backend that draws no styled runs shows neither. */
case class TextRun(text: String,
                   family: String = "",
                   weight: Int = 0,
                   italic: Boolean = false,
                   size: Double = 0.0,
                   color: String = "",
                   background: String = "",
                   strike: Boolean = false,
                   href: String = "",
                   underline: Boolean = false,
                   letterSpacing: Option[Double] = None,
                   image: String = "",
                   title: String = "",
                   mark: String = "",
                   markLine: String = "")

object TextRun {
  /** How big a run's picture (`image`) is, a square, in times the size of its letters. */
  val pictureEm: Double = 1.25

  /** `runs` with each run drawn just as the one before it (in every way but its words, and neither a picture) joined
    * to it: one span or node for a stretch of one style, where code's tokens of one colour came one after another. */
  def merged(runs: List[TextRun]): List[TextRun] = {
    // (nothing made where no two are drawn alike, as a line's runs most often are not: each line of every token of an
    // answer streaming in passes through here)
    var rest = runs
    var any = false
    while (!any && rest.nonEmpty && rest.tail.nonEmpty) {
      any = alike(rest.head, rest.tail.head)
      rest = rest.tail
    }
    if (!any) runs
    else {
      var out: List[TextRun] = Nil
      var last = runs.head
      rest = runs.tail
      while (rest.nonEmpty) {
        val r = rest.head
        if (alike(last, r)) last = last.copy(text = last.text + r.text)
        else {
          out = last :: out
          last = r
        }
        rest = rest.tail
      }
      (last :: out).reverse
    }
  }

  /** Whether run `now` is `was`, or is it with another wash and line as part of a highlighted passage (`mark`,
    * `markLine`), both being part of one: what is drawn for it is kept, and only its colours change. */
  private[everyui] def rewashed(was: TextRun, now: TextRun): Boolean = was == now ||
    (was.mark.nonEmpty && now.mark.nonEmpty && was.copy(mark = now.mark, markLine = now.markLine) == now)

  // whether `b` is drawn just as `a` in every way but its words, and neither is a picture
  private[everyui] def alike(a: TextRun, b: TextRun): Boolean = a.image.isEmpty && b.image.isEmpty &&
    a.family == b.family && a.weight == b.weight && a.italic == b.italic && a.size == b.size && a.color == b.color &&
    a.background == b.background && a.strike == b.strike && a.href == b.href && a.underline == b.underline &&
    a.letterSpacing == b.letterSpacing && a.title == b.title && a.mark == b.mark && a.markLine == b.markLine
}
