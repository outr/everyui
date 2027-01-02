package everyui.markdown

import everyui.component.feature.MeasuredFeature
import everyui.component.{Component, Gradual, Sight}
import everyui.layout.LayoutPass
import everyui.render.Platform
import reactify.*

/** A very long `view`'s blocks made over frames (`MarkdownView.slice`): at first those the reader sees (`sight`), or the
  * few nearest the view where none shows, and then the rest, a few a frame, what is nearest the view first. The blocks
  * made are always one run of them, with the room of those before and after it kept (`MarkdownGap`), as tall as they
  * are guessed to be (`MarkdownGuess`): made, they take their place at the height they draw, and what shows stays where
  * it is, whatever was guessed of what is over it (`Sight.keep`).
  *
  * The view's children are so a gap where there are blocks before, the blocks made in order, and a gap where there are
  * blocks after; once all are made there are no gaps, and nothing of this is left. */
private[markdown] final class MarkdownBuild(view: MarkdownView, sight: Sight, first: Vector[MdBlock],
                                            style: () => MarkdownStyle, breaks: Boolean,
                                            make: MdBlock => Component) extends Gradual {
  private var blocks: Vector[MdBlock] = first
  // the blocks made: from `from` up to `until`, and what draws them
  private var from = 0
  private var until = 0
  private var made: Vector[Component] = Vector.empty
  private var before: MarkdownGap = null
  private var after: MarkdownGap = null
  private var over = false
  // how long a block took to make and lay out, as the last frame had it, in milliseconds
  private var each = 0.0

  // how tall each block is guessed to be with the gap after it (below 0: not asked yet), and whether it fills the
  // width (-1: not asked yet), for the width `guessedAt`
  private var tall: Array[Double] = new Array[Double](0)
  private var fill: Array[Int] = new Array[Int](0)
  private var guessedAt = 0.0
  guessAgain(0)
  private val widths: reactify.reaction.Reaction[Double] = view.size.width.attach(_ => if (!over && across != guessedAt) {
    guessAgain(0)
    room()
  })

  def at: Component = view
  def done: Boolean = over
  def budget: Option[Double] = MarkdownView.slice.get

  def away: Double = {
    val top = sight.top
    val bottom = top + sight.height
    if (top > sight.tall) top - sight.tall else if (bottom < 0.0) -bottom else 0.0
  }

  // ---- what there is at first ----

  /** What shows made now, and the rest waited for. */
  def start(): Unit = {
    val n = blocks.size
    val top = sight.top
    val bottom = top + sight.height
    val row = sight.tall
    // from whichever end of the row is the nearer: a row above the view comes into it by its end
    // (within a pixel: places added up come out a hair off)
    val fromEnd = if (top <= 1.0) sight.followsEnd && bottom >= row - 1.0
      else bottom >= row - 1.0 || top > row - bottom
    val slack = sight.height * 0.3
    val skip = math.max(0.0, (if (fromEnd) row - bottom else top) - slack)
    // (a view and a little more at either end it goes on past, as the guesses can be out; or a part of one, out of sight)
    val need = if (bottom > 0.0 && top < row) sight.height + slack * (if (skip > 0.0) 2.0 else 1.0) else sight.height * 0.4
    var passed = 0.0
    var covered = 0.0
    if (fromEnd) {
      until = n
      while (until > 1 && passed + tallOf(until - 1) <= skip) {
        until -= 1
        passed += tallOf(until)
      }
      from = until
      while (from > 0 && covered < need) {
        from -= 1
        covered += tallOf(from)
      }
    }
    else {
      while (from < n - 1 && passed + tallOf(from) <= skip) {
        passed += tallOf(from)
        from += 1
      }
      until = from
      while (until < n && covered < need) {
        covered += tallOf(until)
        until += 1
      }
    }
    // a few left over are not worth frames of their own
    if (from <= MarkdownBuild.few) from = 0
    if (n - until <= MarkdownBuild.few) until = n
    made = drawn(from, until)
    write()
    if (whole) close() else Gradual.add(this)
  }

  // blocks `a` up to `b`, each done changing but the document's last (`MarkdownBlocks.follow`)
  private def drawn(a: Int, b: Int): Vector[Component] = {
    var out: Vector[Component] = Vector.empty
    var i = a
    while (i < b) {
      out = out :+ one(i)
      i += 1
    }
    out
  }
  private def one(i: Int): Component = {
    val c = make(blocks(i))
    if (i < blocks.size - 1) MarkdownBlocks.settle(c)
    c
  }

  private def whole: Boolean = from == 0 && until == blocks.size

  /** Whether what is `y` down the view is not made yet. */
  def missingAt(y: Double): Boolean = List(before, after).exists(g => g != null && y >= g.position.top.get &&
    y < g.position.top.get + g.size.height.get)

  // ---- a frame's part ----

  def step(ends: Double): Unit = if (!over) {
    // (what moved before this placed first, so that what shows is kept from where it is now)
    sight.settle()
    val began = Platform.ticks()
    val most = if (ends <= began) 1 else if (each <= 0.0) 2 else math.max(1, ((ends - began) / each).toInt)
    val above = upward
    if (above) hold()
    var n = 0
    together {
      while (n < most && (if (above) from > 0 else until < blocks.size) && (n == 0 || Platform.ticks() < ends)) {
        if (above) {
          from -= 1
          made = one(from) +: made
        }
        else {
          made = made :+ one(until)
          until += 1
        }
        n += 1
      }
      write()
    }
    if (n > 0) each = (Platform.ticks() - began) / n.toDouble
    if (whole) close()
    sight.settle()
  }

  def finish(): Unit = if (!over) {
    if (!view.takenApart) {
      sight.settle()
      if (from > 0) hold()
      together {
        made = drawn(0, from) ++ made ++ drawn(until, blocks.size)
        from = 0
        until = blocks.size
        write()
      }
    }
    close()
    sight.settle()
  }

  // laid out once for all of `f`, its sizes read with the turn's where they are read in batches
  private def together(f: => Unit): Unit = LayoutPass.batch(MeasuredFeature.withBatch(f))

  // whether the blocks before those made are next: where there are only those, or they are the nearer to the view
  private def upward: Boolean =
    if (from == 0) false
    else if (until == blocks.size) true
    else {
      val above = sight.below(before) + before.size.height.get
      val below = sight.below(after) - sight.height
      // (a gap in view is at 0 or past it: the one under what is read first)
      if (below <= 0.0) false else if (above >= 0.0) true else -above < below
    }

  // what shows first of what is made, kept where it is while blocks are made over it; nothing where none of it shows
  private def hold(): Unit = {
    val parts = if (after == null) made else made :+ after
    var i = 0
    while (i < parts.size) {
      val top = sight.below(parts(i))
      if (top + parts(i).size.height.get > 0.0) {
        if (top < sight.height) sight.keep(parts(i))
        i = parts.size
      }
      i += 1
    }
  }

  // ---- as the words change ----

  /** The blocks now `now`, those before `at` as they were: those made follow as a whole view's do
    * (`MarkdownBlocks.follow`), new ones after the last are made where that was made, and the rest are only guessed
    * again. False where none made is left, which starts the view again. */
  def follow(now: Vector[MdBlock], at: Int): Boolean = {
    val was = blocks
    val end = if (until == was.size) now.size else math.min(until, now.size)
    end > from && {
      blocks = now
      var i = math.max(at, from)
      var next = made
      var gone: List[Component] = Nil
      while (i < end) {
        val k = i - from
        val view = if (i < until) made(k) else null
        if (view == null || !(was(i) == now(i) || MarkdownBlocks.update(view, was(i), now(i)))) {
          if (view != null) gone = view :: gone
          if (k > 0) MarkdownBlocks.settle(next(k - 1))
          val c = one(i)
          next = if (k < next.size) next.updated(k, c) else next :+ c
        }
        i += 1
      }
      var cut = end
      while (cut < until) {
        gone = made(cut - from) :: gone
        cut += 1
      }
      if (next.size > end - from) next = next.take(end - from)
      val changed = !(next eq made)
      made = next
      until = end
      // (an answer streaming in under the last block made guesses nothing again)
      if (at < from || until < now.size || after != null) guessAgain(at)
      if (changed || (after != null) != (until < now.size)) write() else room()
      gone.foreach(_.dispose())
      if (whole) close()
      true
    }
  }

  /** Nothing more made: what it made is the view's to take apart. */
  def stop(): Unit = close()

  private def close(): Unit = if (!over) {
    over = true
    view.size.width.reactions -= widths
    Gradual.drop(this)
    view.wasBuilt()
  }

  // ---- the gaps ----

  // the view's children as the blocks made and the gaps are now
  private def write(): Unit = {
    val gone = List(before, after)
    if (from == 0) before = null else if (before == null) before = new MarkdownGap
    if (until == blocks.size) after = null else if (after == null) after = new MarkdownGap
    room()
    var all = made
    if (before != null) all = before +: all
    if (after != null) all = all :+ after
    view.children @= all
    gone.foreach(g => if (g != null && !(g eq before) && !(g eq after)) g.dispose())
  }

  // each gap as tall as the blocks it stands for are guessed to be
  private def room(): Unit = {
    if (before != null) size(before, 0, from)
    if (after != null) size(after, until, blocks.size)
  }
  private def size(gap: MarkdownGap, a: Int, b: Int): Unit = {
    var h = 0.0
    var fills = false
    var i = a
    while (i < b) {
      h += tallOf(i)
      if (!fills) fills = fillsAt(i)
      i += 1
    }
    gap.fills = fills
    // (the view's own gap between blocks comes after it)
    h = math.max(0.0, h - style().spacing)
    if (gap.size.height.get != h) gap.size.height @= h
  }

  // ---- the guesses ----

  // the width the blocks are guessed for: the view's, once it has one
  private def across: Double = {
    val w = view.size.width.get
    if (w > 1.0) w else math.max(80.0, sight.width)
  }

  // the guesses from block `at` on to be asked again, those before it kept
  private def guessAgain(at: Int): Unit = {
    val n = blocks.size
    val heights = new Array[Double](n)
    val filled = new Array[Int](n)
    var i = 0
    while (i < n) {
      val known = i < at && i < tall.length
      heights(i) = if (known) tall(i) else -1.0
      filled(i) = if (known) fill(i) else -1
      i += 1
    }
    tall = heights
    fill = filled
    if (at == 0) guessedAt = across
  }

  private def tallOf(i: Int): Double = {
    if (tall(i) < 0.0) {
      val h = MarkdownGuess.height(blocks(i), style(), guessedAt, breaks)
      tall(i) = if (h > 0.0) h + style().spacing else 0.0
    }
    tall(i)
  }

  private def fillsAt(i: Int): Boolean = {
    if (fill(i) < 0) fill(i) = if (MarkdownGuess.fills(blocks(i), style(), math.max(guessedAt, sight.width), breaks)) 1 else 0
    fill(i) == 1
  }
}

private[markdown] object MarkdownBuild {
  // so few blocks left over at an end are made with the rest
  private val few: Int = 3
}
