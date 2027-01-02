package everyui.motion

import everyui.PlatformKind
import everyui.component.{Component, MaterialIconView, RichText, TextView}
import everyui.markdown.{CodeBlockView, ListView}
import everyui.render.Platform
import everyui.text.TextRun

/** Words that arrive scrambled: each letter first a random one of its own script, settling into the real words one
  * letter at a time from the first to the last, over `duration` seconds (half a second by default). A reply arriving
  * in a chat, a title as a screen opens.
  *
  * {{{
  *   Reveal.scramble(title)                         // every word in it, now
  *   answer.scrambleIn()                            // a TextView or a MarkdownView, the same
  *   Reveal.scrambleOnce(row.words, item.arrived)   // once for the data, whatever draws it again
  * }}}
  *
  * It is the app's to say when, once: nothing plays it again as the words are drawn again, scrolled back to or made
  * again for a row a lazy list let go. Where it is played once for the data (a message as it arrives), the data holds
  * whether it has been (`RevealCue`), not the view: a row made again for it later shows the words as they are.
  *
  * The words are laid out as they really are, from the start, and kept so: what is drawn scrambled is measured as the
  * real words (`TextView` and `RichText` put them back for each read of their size, and draw the scramble again
  * after), so nothing moves as it plays. A letter is scrambled to one of about its width in its own case (a narrow
  * Latin letter to another narrow one, an M to a W), so a line holds about the same room; spaces and line breaks stay
  * as they are, so lines wrap where they will; digits go to digits; Greek, Cyrillic, Hebrew, Arabic, kana, Hangul and
  * Han to letters of their own block; anything else (punctuation, emoji, scripts it knows no letters of) stays.
  *
  * In Markdown (`MarkdownView`) only the words scramble: links, headings, lists and tables keep their look and their
  * place; code (a code block, a code span), the marks of a list and an icon's glyph stay as they are throughout.
  *
  * Whatever reads the screen hears the real words from the start: `Access` names words by their content, and the
  * words' node is named with them while it is drawn scrambled. A selection made into them settles them at once, so
  * what is copied is what they say. With less motion asked for (`ReduceMotion`) they show at once, and turned on
  * while it plays, it ends there.
  *
  * It runs on the platform's frames (`Platform.nextFrame`) only while it plays, and leaves nothing running after;
  * words taken apart as it plays are let go. On the web, Android, the desktop (Qt and JavaFX) and Apple devices; a Roku
  * draws the words at once. */
object Reveal {
  /** How long a reveal takes by default, in seconds. */
  val duration: Double = 0.5
  /** How long a scrambled letter shows before it changes for another, in milliseconds: it flickers, but not at every
    * frame. */
  val flicker: Double = 45.0

  /** Whether reveals play here and now: not with less motion asked for, and not on a Roku. */
  def plays: Boolean = supported && !ReduceMotion()

  private def supported: Boolean = Platform.kind != PlatformKind.Roku

  /** The words in `component`, every `TextView` and `RichText` in it shown, scrambled and settled over `duration`
    * seconds in reading order (its parts' order, depth first). Where reveals do not play (`plays`), nothing is done:
    * the words are as they are. */
  def scramble(component: Component, duration: Double = Reveal.duration): Unit =
    if (plays && duration > 0.0 && !component.takenApart) {
      // (a long message's words all made first, where some wait for frames to come)
      everyui.component.Gradual.finishIn(component)
      val targets = texts(component)
      if (targets.nonEmpty) new RevealRun(targets.toVector, duration).start()
    }

  /** `component` scrambled in as `cue` asks, once: where it was asked to play (`RevealCue.play`) and has not yet, it
    * plays now and the cue is spent; otherwise nothing, and the words show as they are. */
  def scrambleOnce(component: Component, cue: RevealCue): Unit = cue.take() match {
    case Some(d) => scramble(component, d)
    case None => ()
  }

  /** What in `component` is scrambled, in reading order: words shown, not an icon's glyph, code or a list's marks. */
  private[everyui] def texts(component: Component): List[Component] = gather(component, Nil).reverse

  // what `c` holds to scramble, put before `found` (newest first)
  private def gather(c: Component, found: List[Component]): List[Component] =
    if (!c.shownNow || c.takenApart) found
    else c match {
      case _: MaterialIconView => found
      case _: CodeBlockView => found
      case t: TextView => t :: found
      case r: RichText => r :: found
      // (a list's marks, "1." and "•", are its own words: its items' are in what each holds)
      case _: ListView => gatherAll(c.childComponents, found, marks = false)
      case _ => gatherAll(c.childComponents, found, marks = true)
    }

  // what each of `kids` holds to scramble, in order, put before `found`; without their `marks`, words of their own
  // passed over
  private def gatherAll(kids: Vector[Component], found: List[Component], marks: Boolean): List[Component] = {
    var acc = found
    var i = 0
    while (i < kids.length) {
      val k = kids(i)
      val words = k match {
        case _: TextView => true
        case _ => false
      }
      if (marks || !words) acc = gather(k, acc)
      i += 1
    }
    acc
  }

  /** How many of `length` letters have settled at `fraction` of the way through (0 to 1): none at the start, all at
    * the end, evenly between. */
  def settledAt(length: Int, fraction: Double): Int =
    if (fraction <= 0.0) 0 else if (fraction >= 1.0) length else math.min(length, (length * fraction).toInt)

  /** `real` as it is drawn with its first `settled` letters settled: each after them scrambled (`glyph`) as `step`
    * has it, the same `step` and `seed` giving the same letters. Its length is `real`'s, letter for letter. */
  def scrambled(real: String, settled: Int, step: Int, seed: Int): String =
    if (settled >= real.length) real
    else {
      // (gathered as letters and joined: the Roku compiler has no StringBuilder)
      var out = Vector.empty[Char]
      var i = 0
      while (i < real.length) {
        val c = real.charAt(i)
        out = out :+ (if (i < settled) c else glyph(c, i + seed, step))
        i += 1
      }
      out.mkString
    }

  /** `runs` as they are drawn with their first `settled` letters settled, counted across them all: each run's words
    * scrambled as `scrambled` scrambles them, but for code and marked spans (a `background`) and pictures, which stay
    * as they are. Every run keeps its look, its link and its length. */
  def scrambledRuns(runs: List[TextRun], settled: Int, step: Int, seed: Int): List[TextRun] = {
    var out: List[TextRun] = Nil
    var at = 0
    var rest = runs
    while (rest.nonEmpty) {
      val r = rest.head
      val end = at + r.text.length
      val kept = r.background.nonEmpty || r.image.nonEmpty || end <= settled
      out = (if (kept) r else r.copy(text = scrambled(r.text, settled - at, step, seed + at))) :: out
      at = end
      rest = rest.tail
    }
    out.reverse
  }

  /** How many letters `runs` hold. */
  def lengthOf(runs: List[TextRun]): Int = {
    var n = 0
    var rest = runs
    while (rest.nonEmpty) {
      n += rest.head.text.length
      rest = rest.tail
    }
    n
  }

  // Latin letters by about how wide they are, in each case, so a scrambled line holds about the room of the real one
  private val lowerNarrow = "fijlrt"
  private val lowerWide = "mw"
  private val lowerMid = "abcdeghknopqsuvxyz"
  private val upperNarrow = "IJ"
  private val upperWide = "MW"
  private val upperMid = "ABCDEFGHKLNOPQRSTUVXYZ"

  /** A random letter in place of `c` at place `at`, as `step` has it: one of its own script and case, of about its
    * width where it is Latin; `c` itself where it is not a letter or a digit of a script known here (a space, a line
    * break, punctuation, an emoji's halves). */
  def glyph(c: Char, at: Int, step: Int): Char = {
    val n = noise(at, step)
    val code = c.toInt
    if (c >= 'a' && c <= 'z') pick(if (lowerNarrow.indexOf(c) >= 0) lowerNarrow
      else if (lowerWide.indexOf(c) >= 0) lowerWide else lowerMid, n)
    else if (c >= 'A' && c <= 'Z') pick(if (upperNarrow.indexOf(c) >= 0) upperNarrow
      else if (upperWide.indexOf(c) >= 0) upperWide else upperMid, n)
    else if (c >= '0' && c <= '9') ('0'.toInt + n % 10).toChar
    // Latin with its marks (é, Ł): plain Latin of its case
    else if (code >= 192 && code <= 591) {
      if (c.isUpper) pick(upperMid, n) else if (c.isLower) pick(lowerMid, n) else c
    }
    // Greek capitals, past the gap at 0x3A2, and small letters
    else if (code >= 913 && code <= 937) {
      val g = 913 + n % 25
      (if (g == 930) 931 else g).toChar
    }
    else if (code >= 945 && code <= 969) (945 + n % 25).toChar
    // Cyrillic capitals and small letters
    else if (code >= 1040 && code <= 1071) (1040 + n % 32).toChar
    else if (code >= 1072 && code <= 1103) (1072 + n % 32).toChar
    // the Hebrew letters, and the Arabic from beh to ghain
    else if (code >= 1488 && code <= 1514) (1488 + n % 27).toChar
    else if (code >= 1576 && code <= 1594) (1576 + n % 19).toChar
    // hiragana, katakana, Hangul's syllables
    else if (code >= 12353 && code <= 12438) (12353 + n % 86).toChar
    else if (code >= 12449 && code <= 12538) (12449 + n % 90).toChar
    else if (code >= 44032 && code <= 55203) (44032 + n % 11172).toChar
    // Han, from the first few hundred of the block
    else if (code >= 19968 && code <= 40959) (19968 + n % 512).toChar
    else c
  }

  private def pick(from: String, n: Int): Char = from.charAt(n % from.length)

  /** A number from 0 to 65520 for place `at` at `step`, the same for the same two: a small mix of both, in ints that
    * never overflow, where no platform's random numbers are shared by every backend. */
  def noise(at: Int, step: Int): Int = {
    val a = math.abs(at % 65521)
    val b = math.abs(step % 65521)
    var h = (a * 31 + b) % 65521
    h = (h * 1103 + 12345) % 65521
    h = (h * 2311 + a % 977 + b % 131) % 65521
    h
  }
}
