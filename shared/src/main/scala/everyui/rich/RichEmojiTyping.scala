package everyui.rich

import everyui.emoji.{Emoji, EmojiConversion, EmojiTyped}
import everyui.rich.RichInline.Text

/** Emoji made as a rich document is typed on the editor's own surface (`RichTextEditor.emojiShortcodes`, `emoticons`),
  * by the rules every field's typing follows (`Emoji.convertTyped`): a `:name:` becomes its emoji as its closing colon
  * is typed, a face (`:)`) as a space or a new line is typed after it, each where it stands alone as a word in plain
  * words, and a Backspace straight after puts back what was typed, that spot left as it is from then on. Only what is
  * typed converts: the document set by the app, a suggestion taken, a picture put in and a paste convert nothing, and
  * what a paste put in never does, by typing after it or as it is sent.
  *
  * The document is followed as one string (`flat`: its blocks' words, a new line between each, a picture its one
  * character), so the spots taken back and the stretches pasted follow every change to it as a field's do, by
  * `Emoji.convertTyped` itself; whether a word is in plain words is asked of the document's marks (not in code, a code
  * block, a link or beside a picture) and of its paragraph's own words (`Emoji.plainAt`: an address). */
private[rich] class RichEmojiTyping(initial: RichDoc) {
  private var state: EmojiTyped = EmojiTyped(RichEmojiTyping.flat(initial), 0)
  private var pasting = false

  /** `d`, the document now, followed: the spots taken back and the stretches pasted moved with the change, which
    * converts nothing, and a conversion it changed no longer taken back by a Backspace. */
  def follow(d: RichDoc): Unit = {
    val now = RichEmojiTyping.flat(d)
    if (now != state.text) state = Emoji.convertTyped(state.text, now, -1, state, typed = false, pasted = pasting)
  }

  /** `run`, a paste landing: what it puts in remembered as pasted. */
  def pasted(run: () => Unit): Unit = {
    pasting = true
    try run() finally pasting = false
  }

  /** `d`, the document as typing made it with the caret at `caret`, converted where what was typed closes a face
    * (`faces`) or a name (`shortcodes`): the document, its caret and the conversion (`made` once it is shown). */
  def typed(d: RichDoc, caret: RichPos, shortcodes: Boolean, faces: Boolean): Option[(RichDoc, RichPos, EmojiConversion)] = {
    follow(d)
    RichEmojiTyping.convertAt(d, caret, state, shortcodes, faces)
  }

  /** The conversion `c` shown: a Backspace straight after takes it back. */
  def made(c: EmojiConversion): Unit = state = EmojiTyped(state.text, state.caret, Some(c), state.undone, state.pasted)

  /** A Backspace at `caret` in `d`, straight after a conversion: the document with what was typed put back, its caret,
    * and the conversion taken back (`undone` once it is shown). */
  def backspace(d: RichDoc, caret: RichPos): Option[(RichDoc, RichPos, EmojiConversion)] = {
    follow(d)
    RichEmojiTyping.backspace(d, caret, state)
  }

  /** The conversion `c` taken back and shown: that spot never converted again. */
  def undone(c: EmojiConversion): Unit = {
    val spots = state.undone :+ c
    // (the last 32: drop, not takeRight, which the Roku compiler has not)
    state = EmojiTyped(state.text, state.caret, None, spots.drop(spots.length - 32), state.pasted)
  }

  /** `d` as it is sent: the face it ends with made its emoji (`RichEmojiTyping.sent`), where there is one to make. */
  def sent(d: RichDoc): Option[RichDoc] = {
    follow(d)
    RichEmojiTyping.sent(d, state)
  }
}

private[rich] object RichEmojiTyping {
  /** `d` as one string: its blocks' words (`RichBlock.text`, a picture among them its one character), a new line
    * between each, so a place in it is a place in the document (`flatAt`, `posAt`). */
  def flat(d: RichDoc): String = d.blocks.map(_.text).mkString("\n")

  /** Where `at` is in `flat`. */
  def flatAt(d: RichDoc, at: RichPos): Int = {
    val p = d.clamp(at)
    var n = 0
    var i = 0
    while (i < p.block) {
      n += d.blocks(i).length + 1
      i += 1
    }
    n + p.offset
  }

  /** The place in `d` that `at` in `flat` is. */
  def posAt(d: RichDoc, at: Int): RichPos = {
    var left = math.max(0, at)
    var i = 0
    while (i < d.blocks.length - 1 && left > d.blocks(i).length) {
      left -= d.blocks(i).length + 1
      i += 1
    }
    d.clamp(RichPos(i, left))
  }

  /** Whether the `length` characters from `from` in `flat` are plain words, where what is typed may become an emoji: in
    * one block that holds words and is not code, none of them in code or a link (by their marks), and not in an address
    * in the paragraph's own words (`Emoji.plainAt`, which also leaves a code span or a link written out as it is). A
    * picture among the words is a character of its own, so a face beside one is not a word of its own. */
  def plainIn(d: RichDoc, from: Int, length: Int): Boolean = {
    val p = posAt(d, from)
    val b = d.blocks(p.block)
    val words = b.kind match {
      case BlockKind.Code(_) => false
      case k => BlockKind.holdsWords(k)
    }
    words && p.offset + length <= b.length && b.slice(p.offset, p.offset + length).forall {
      case Text(_, m) => !m.contains(Mark.Code) && Mark.link(m).isEmpty
      case _ => false
    } && Emoji.plainAt(b.text, p.offset)
  }

  /** The marks of the character at `at` in `flat`: what an emoji made there keeps. */
  def marksAt(d: RichDoc, at: Int): Set[Mark] = {
    val p = posAt(d, at)
    d.blocks(p.block).slice(p.offset, p.offset + 1).headOption.map(_.marks).getOrElse(Set.empty)
  }

  // the `length` characters from `from` in `flat` replaced by `words`, styled by `marks`
  private def put(d: RichDoc, from: Int, length: Int, words: String, marks: Set[Mark]): RichDoc =
    d.replace(RichRange(posAt(d, from), posAt(d, from + length)), Vector(Text(words, marks)))._1

  // whether `c` is a space or a tab: a space typed beside one leaves the face before them as it was (a new line after
  // it, the next line's, does not)
  private def blank(c: Char): Boolean = c == ' ' || c == '\t'

  /** `d`, as typing made it with the caret at `caret`, converted where the character before the caret closes a face (a
    * space or a new line, `faces`) or a name (its colon, `shortcodes`) standing alone in plain words, and neither taken
    * back nor pasted there (`last`, which follows `d`): the document, the caret after the emoji (and the space or new
    * line after a face), and the conversion. The emoji keeps the marks of what it replaces. */
  def convertAt(d: RichDoc, caret: RichPos, last: EmojiTyped, shortcodes: Boolean,
                faces: Boolean): Option[(RichDoc, RichPos, EmojiConversion)] = {
    val text = flat(d)
    val end = flatAt(d, caret)
    if (end < 1 || end > text.length) None
    else {
      val closing = text.charAt(end - 1)
      val found: Option[EmojiConversion] =
        if (faces && (closing == ' ' || closing == '\n')) {
          val beside = end < text.length && blank(text.charAt(end))
          if (beside) None
          else Emoji.faceEnding(text, end - 1).map(c => EmojiConversion(c.at, c.typed, c.emoji, closing.toString))
        }
        else if (shortcodes && closing == ':') Emoji.nameEnding(text, end)
        else None
      found.filter(c => plainIn(d, c.at, c.typed.length) && !Emoji.held(last, c.at, c.typed)).map { c =>
        val next = put(d, c.at, c.typed.length, c.emoji, marksAt(d, c.at))
        (next, posAt(next, c.at + c.emoji.length + c.after.length), c)
      }
    }
  }

  /** A Backspace at `caret` in `d` straight after the conversion `last` made (`last.converted`), within what it put in
    * (its emoji, and the space or new line after a face): what was typed put back with the marks the emoji had, the
    * caret after it (and after the space or new line, where the Backspace was after that), and the conversion. */
  def backspace(d: RichDoc, caret: RichPos, last: EmojiTyped): Option[(RichDoc, RichPos, EmojiConversion)] =
    last.converted.flatMap { c =>
      val text = flat(d)
      val at = flatAt(d, caret)
      if (!text.startsWith(c.emoji + c.after, c.at) || at <= c.at || at > c.at + c.emoji.length + c.after.length) None
      else {
        val next = put(d, c.at, c.emoji.length, c.typed, marksAt(d, c.at))
        val tail = if (at > c.at + c.emoji.length) c.after.length else 0
        Some((next, posAt(next, c.at + c.typed.length + tail), c))
      }
    }

  /** `d` as it is sent, the face it ends with made its emoji, where it stands alone in plain words and was neither
    * taken back nor pasted (`last`, which follows `d`); None where there is none to make. */
  def sent(d: RichDoc, last: EmojiTyped): Option[RichDoc] = {
    val text = flat(d)
    Emoji.lastFace(text).filter(c => plainIn(d, c.at, c.typed.length) && !Emoji.held(last, c.at, c.typed))
      .map(c => put(d, c.at, c.typed.length, c.emoji, marksAt(d, c.at)))
  }
}
