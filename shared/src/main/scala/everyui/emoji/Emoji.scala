package everyui.emoji

/** The emoji people write by name: `:tada:` is 🎉, `:+1:` 👍, `:white_check_mark:` ✅, by the names GitHub and Slack
  * know them by (GitHub's table: `EmojiData`), with Slack's `:skin-tone-2:` to `:skin-tone-6:` after one that takes a
  * skin tone. What a composer turns a name into as its closing colon is typed (`everyui.chat.Composer.emojiShortcodes`),
  * what a picker shows and searches (`EmojiPicker`), and what an app turns words it is given into: an agent's
  * `:white_check_mark:` (`convert`, which leaves code alone). And the faces written in letters (`faces`: `:)` is 🙂),
  * which a field makes emoji of as they are typed, as it does names (`convertTyped`, the same on every platform).
  *
  * {{{
  *   Emoji.convert("Shipped :tada: — see `:not_this:`")   // "Shipped 🎉 — see `:not_this:`"
  *   Emoji.shortcode("👍")                                // Some("+1")
  *   Emoji.search("party").map(_.emoji)                   // 🎉, 🥳, 🎊 …
  * }}} */
object Emoji {
  /** Every emoji, in its categories' order. */
  lazy val all: Vector[EmojiEntry] = EmojiData.categories.indices.toVector.flatMap { c =>
    EmojiData.lines(c).flatMap { line =>
      val parts = line.split("\t", -1)
      if (parts.length < 4) Vector.empty
      else Vector(EmojiEntry(parts(0), parts(1).split(",").toList.filter(_.nonEmpty),
        parts(2).split(" ").toList.filter(_.nonEmpty), c, parts(3) == "1"))
    }
  }

  /** The categories' names, in order ("Smileys & Emotion", "People & Body", … "Flags"). */
  def categories: Vector[String] = EmojiData.categories

  // each shortcode's emoji, and each emoji's first shortcode (pairs made into maps in one go: a Roku's map copies itself
  // for each key added one at a time)
  private lazy val byCode: Map[String, EmojiEntry] = all.flatMap(e => e.shortcodes.map(_ -> e)).toMap
  private lazy val byEmoji: Map[String, EmojiEntry] = all.reverse.map(e => bare(e.emoji) -> e).toMap

  /** The emoji `code` names (without its colons, in any case): `"tada"` is 🎉. */
  def lookup(code: String): Option[String] = byCode.get(code.toLowerCase).map(_.emoji)

  /** The entry for `emoji`, whatever its skin tone: one of the app's own (`CustomEmoji`) by its `:name:`. */
  def entry(emoji: String): Option[EmojiEntry] = CustomEmoji.of(emoji).map(custom).orElse(byEmoji.get(bare(emoji)))

  /** One of the app's own as an entry: its `:name:` the emoji, its name its one shortcode, the words of its group what
    * it is found by too, and its group's category, after every one of `categories` (`customCategory`). */
  def custom(e: CustomEmoji): EmojiEntry = EmojiEntry(e.code, List(e.name),
    e.group.toLowerCase.split("\\s+").toList.filter(_.nonEmpty), customCategory(e.group), skinTones = false)

  /** The category of the app's own emoji in `group`: after every one of `categories`, in the order of
    * `CustomEmoji.groups`. */
  def customCategory(group: String): Int = categories.size + math.max(0, CustomEmoji.groups.indexOf(group))

  /** The one of the app's own `entry` is, where it is one. */
  def customOf(entry: EmojiEntry): Option[CustomEmoji] = CustomEmoji.of(entry.emoji)

  /** The first name `emoji` is known by, without its colons: `"👍"` is `"+1"`. Its skin tone, where it has one, is
    * not in the name. */
  def shortcode(emoji: String): Option[String] = entry(emoji).flatMap(_.shortcodes.headOption)

  /** The emoji whose names or words start with what `query` holds, each of its words, best first: a name that is the
    * query, then names that start with it, then words that do; at most `limit`. Empty for no query. The app's own
    * (`CustomEmoji`) are among them, before the others that rank with them. */
  def search(query: String, limit: Int = 60): Vector[EmojiEntry] = {
    val words = query.trim.toLowerCase.split("[\\s:]+").toVector.filter(_.nonEmpty)
    if (words.isEmpty) Vector.empty
    else {
      def codes(e: EmojiEntry): List[String] = e.shortcodes.map(_.toLowerCase)
      def names(e: EmojiEntry): List[String] = codes(e).flatMap(n => n :: n.split("[_-]").toList)
      def all(e: EmojiEntry, w: String): Boolean = names(e).exists(_.startsWith(w)) || e.words.exists(_.startsWith(w))
      val found = (CustomEmoji.all().map(custom) ++ Emoji.all).filter(e => words.forall(w => all(e, w)))
      val first = words.head
      def rank(e: EmojiEntry): Int =
        if (codes(e).contains(first)) 0
        else if (codes(e).exists(_.startsWith(first))) 1
        else if (names(e).exists(_.startsWith(first))) 2
        else 3
      found.sortBy(rank).take(limit)
    }
  }

  /** The skin tones, lightest first, as their modifiers (U+1F3FB to U+1F3FF). */
  val tones: Vector[String] = Vector("🏻", "🏼", "🏽", "🏾", "🏿")

  /** `emoji` in skin tone `tone` (1, the lightest, to 5; 0 for none), where it takes one: the tone after its first
    * character, in place of the variation selector that may follow it. */
  def withTone(emoji: String, tone: Int): String = {
    val plain = untoned(emoji)
    if (tone < 1 || tone > 5 || !entry(plain).exists(_.skinTones)) plain
    else {
      // (its first character: two UTF-16 units where it is past the first plane, as nearly every emoji is)
      val first = if (plain.nonEmpty && plain.charAt(0) >= '\ud800' && plain.charAt(0) <= '\udbff') 2 else 1
      val rest = plain.substring(first)
      plain.substring(0, first) + tones(tone - 1) + (if (rest.startsWith("️")) rest.substring(1) else rest)
    }
  }

  /** `text` with every `:name:` that names an emoji turned into it (`:skin-tone-2:` after one giving its tone), but in
    * code: a span between backticks, or a block between lines of three backticks or tildes. A name must stand apart
    * from the words around it (`12:30:45` and `http://a:b:c` stay as they are). */
  def convert(text: String): String = if (text.indexOf(':') < 0) text else {
    val out = new StringBuilder
    var i = 0
    var fenced = false
    var lineStart = true
    while (i < text.length) {
      val c = text.charAt(i)
      if (lineStart && (text.startsWith("```", i) || text.startsWith("~~~", i))) {
        // a fence's line, as it is
        val end = text.indexOf('\n', i)
        val stop = if (end < 0) text.length else end + 1
        out.append(text.substring(i, stop))
        fenced = !fenced
        i = stop
        lineStart = true
      }
      else if (fenced) {
        out.append(c)
        lineStart = c == '\n'
        i += 1
      }
      else if (c == '`') {
        // a code span, as it is: to the same run of backticks
        var run = 0
        while (i + run < text.length && text.charAt(i + run) == '`') run += 1
        val ticks = "`" * run
        val close = text.indexOf(ticks, i + run)
        val stop = if (close < 0) i + run else close + run
        out.append(text.substring(i, stop))
        lineStart = false
        i = stop
      }
      else if (c == ':' && (i == 0 || !wordy(text.charAt(i - 1)))) {
        named(text, i) match {
          case Some((emoji, end)) =>
            // a tone after it, as Slack writes one
            val toned = tonedAt(text, end)
            out.append(toned.map(t => withTone(emoji, t._1)).getOrElse(emoji))
            i = toned.map(_._2).getOrElse(end)
          case None =>
            out.append(c)
            i += 1
        }
        lineStart = false
      }
      else {
        out.append(c)
        lineStart = c == '\n'
        i += 1
      }
    }
    out.toString
  }

  /** The faces written in letters that become emoji as they are typed (`convertTyped`), each with its emoji. */
  val faces: Vector[(String, String)] = Vector(":)" -> "🙂", ":-)" -> "🙂", ";)" -> "😉", ";-)" -> "😉", ":(" -> "🙁",
    ":-(" -> "🙁", ":D" -> "😃", ":-D" -> "😃", ":P" -> "😛", ":p" -> "😛", ":-P" -> "😛", ":-p" -> "😛", ":O" -> "😮",
    ":o" -> "😮", ":-O" -> "😮", ":-o" -> "😮", ":'(" -> "😢", "<3" -> "❤️", "</3" -> "💔", ":|" -> "😐", ":-|" -> "😐",
    ":/" -> "😕", ":-/" -> "😕", "XD" -> "😆", "xD" -> "😆")

  /** The emoji the face `typed` is (`faces`): `":)"` is 🙂. */
  def face(typed: String): Option[String] = faces.find(_._1 == typed).map(_._2)

  /** A change to a field's words, from `was` to `now`, with the caret at `caret` after it, converted as typing is: the
    * `:name:` of an emoji become the emoji as its closing colon is typed (`emojiShortcodes`), and a face (`faces`)
    * become its emoji as a space or a new line is typed after it (`emoticons`), where it stands alone as a word, at
    * the start or after a space. Neither in code (a span between backticks, or a block between fences, either still
    * open), in a link, or in an address. A Backspace straight after a conversion (`last.converted`) puts back what was
    * typed, and that spot is never converted again. A change not `typed` (one the app made, or a remote's) converts
    * nothing, and the spots taken back follow it. A change `pasted` (the field heard a paste land: `InputView`) converts
    * nothing either, and what it put in is remembered (`EmojiTyped.pasted`): a face or a name any of whose characters
    * were pasted is never converted, by a space or a colon typed after it, or as the words are sent, so a pasted log
    * ending in `:)` stays as it was written. Words put in several at a time but not pasted (an input method's commit,
    * autocorrect, a page saying a few keys at once) are typed, and convert as keys do. `last` is what the change before
    * came to (`EmojiTyped.none` for the first), and what this comes to is handed to the next.
    * {{{
    *   Emoji.convertTyped("hi :)", "hi :) ", 6).text   // "hi 🙂 "
    * }}} */
  def convertTyped(was: String, now: String, caret: Int, last: EmojiTyped = EmojiTyped.none,
                   emojiShortcodes: Boolean = true, emoticons: Boolean = true, typed: Boolean = true,
                   pasted: Boolean = false): EmojiTyped = {
    val (first, removed, added) = changed(was, now)
    val undone = moved(last.undone, first, removed, added).filter(u => now.startsWith(u.typed, u.at))
    val followed = movedSpans(last.pasted, first, removed, added)
    val spans = if (pasted && added > 0) latest(followed :+ PastedSpan(first, added)) else followed
    val same = EmojiTyped(now, if (caret < 0 || caret > now.length) first + added else caret, None, undone, spans)
    val back = if (!typed || pasted || added != 0 || removed == 0) None
      else last.converted.flatMap(c => takenFrom(was, now, c, removed))
    if (!typed || pasted) same
    else back match {
      case Some((c, at)) =>
        // a Backspace straight after one: what was typed, put back (and the space after a face, where it took that)
        val words = was.substring(0, c.at) + c.typed + was.substring(c.at + c.emoji.length)
        val tail = if (at + removed > c.at + c.emoji.length) c.after.length else 0
        val kept = moved(last.undone, c.at, c.emoji.length, c.typed.length).filter(u => words.startsWith(u.typed, u.at))
        val spots = kept :+ c   // (the last 32: drop, not takeRight, which the Roku compiler has not)
        EmojiTyped(words, c.at + c.typed.length + tail, None, spots.drop(spots.length - 32),
          movedSpans(last.pasted, c.at, c.emoji.length, c.typed.length))
      case None if removed == 0 && added > 0 =>
        // (where the caret goes is found by what changed: a field may say where its caret is only once the change has
        // been heard, and a page may say a few keys at once)
        val end = first + added
        val closing = now.charAt(end - 1)
        val colon = now.lastIndexOf(':', end - 1)
        if (emoticons && (closing == ' ' || closing == '\n'))
          faceBefore(now, end - 1, undone, spans).getOrElse(same)
        else if (emojiShortcodes && colon >= first) nameBefore(now, colon + 1, end, undone, spans).getOrElse(same)
        else same
      case None => same
    }
  }

  /** `text` as it is sent, its last word made its emoji where it is a face (`faces`) standing alone, not yet closed by a
    * space: as typing would have made it (`convertTyped`), but not where `last` says it was taken back, nor where any
    * of it was pasted. */
  def convertSent(text: String, last: EmojiTyped = EmojiTyped.none): String =
    lastFace(text).filter(c => plainAt(text, c.at) && !held(last, c.at, c.typed)) match {
      case Some(c) => text.substring(0, c.at) + c.emoji
      case None => text
    }

  /** Whether the paste the field heard (`words`, as the app's `pasted` hook let them land) is the change from `was` to
    * `now`: something was put in, and it is those words (somewhere in `now`, as long as they are), or what was put in,
    * without its spaces and new lines, begins them without theirs (a field that takes new lines out of what it is given,
    * or cuts it short). So a paste the field did not take after all (the same words over themselves) is not taken for
    * the key typed after it, which puts in one character where the paste would have put in its words. */
  private[everyui] def landed(was: String, now: String, words: String): Boolean = {
    val c = changed(was, now)
    val put = now.substring(c._1, c._1 + c._3)
    val bare = spaceless(put)
    c._3 > 0 && words.nonEmpty &&
      ((c._3 == words.length && now.indexOf(words) >= 0) || (bare.nonEmpty && spaceless(words).startsWith(bare)))
  }

  /** The face `text` ends with, where it is a word of its own (after a space or at the start) not yet closed by a space:
    * where it starts, what it is and its emoji. Whether it is in plain words is not asked (`plainAt`). */
  private[everyui] def lastFace(text: String): Option[EmojiConversion] =
    if (text.isEmpty || space(text.charAt(text.length - 1))) None else faceEnding(text, text.length)

  /** The face that ends at `end` in `text`, a word of its own (after a space, or at the start): where it starts, what it
    * is and its emoji. Whether it is in plain words, or was taken back or pasted, is not asked. */
  private[everyui] def faceEnding(text: String, end: Int): Option[EmojiConversion] = {
    var start = end
    while (start > 0 && !space(text.charAt(start - 1))) start -= 1
    val word = text.substring(start, end)
    face(word).map(emoji => EmojiConversion(start, word, emoji))
  }

  /** The `:name:` of an emoji whose closing colon ends at `end` in `text`, standing apart from the words around it:
    * where it starts, the name with its colons, and its emoji. Whether it is in plain words is not asked. */
  private[everyui] def nameEnding(text: String, end: Int): Option[EmojiConversion] = {
    var start = end - 2
    while (start >= 0 && nameChar(text.charAt(start))) start -= 1
    if (start < 0 || text.charAt(start) != ':' || (start > 0 && wordy(text.charAt(start - 1)))) None
    else named(text, start).filter(_._2 == end).map(n => EmojiConversion(start, text.substring(start, end), n._1))
  }

  /** Whether `word`, at `at`, is one `last` says is to be left as it is: taken back there by a Backspace, or pasted
    * (any of its characters). */
  private[everyui] def held(last: EmojiTyped, at: Int, word: String): Boolean =
    last.undone.exists(u => u.at == at && u.typed == word) || pastedIn(last.pasted, at, at + word.length)

  // whether any of `from` to `to` was pasted
  private def pastedIn(spans: Vector[PastedSpan], from: Int, to: Int): Boolean =
    spans.exists(s => s.at < to && from < s.at + s.length)

  // `text` without its spaces, tabs and new lines
  // (gathered as letters and joined: the Roku compiler has no StringBuilder)
  private def spaceless(text: String): String = {
    var out = Vector.empty[Char]
    var i = 0
    while (i < text.length) {
      if (!space(text.charAt(i))) out = out :+ text.charAt(i)
      i += 1
    }
    out.mkString
  }

  // the last 32 of `spans` (drop, not takeRight, which the Roku compiler has not)
  private def latest(spans: Vector[PastedSpan]): Vector[PastedSpan] = spans.drop(spans.length - 32)

  /** Whether the spot `at` in `text` is in its plain words, where what is typed may become an emoji: not in code (a
    * span between backticks, or one still open on its line; a block between lines of three backticks or tildes, or one
    * still open), not in a link (its words between `[` and `](`, or its address), and not in an address
    * (`https://…`, `www.…`). */
  def plainAt(text: String, at: Int): Boolean = {
    var i = 0
    var fenced = false
    var lineStart = true
    var inside = false
    while (!inside && i < at && i < text.length) {
      val c = text.charAt(i)
      if (lineStart && (text.startsWith("```", i) || text.startsWith("~~~", i))) {
        // a fence's line (its language too) is the block's
        val end = text.indexOf('\n', i)
        if (end < 0 || end >= at) inside = true
        else {
          fenced = !fenced
          i = end + 1
        }
      }
      else if (fenced) {
        lineStart = c == '\n'
        i += 1
      }
      else if (c == '`') {
        // a code span: to the same run of backticks on its line, or while it is still open, to the line's end
        var run = 0
        while (i + run < text.length && text.charAt(i + run) == '`') run += 1
        val line = lineEnd(text, i)
        val close = text.indexOf("`" * run, i + run)
        val stop = if (close < 0 || close >= line) line else close + run
        if (stop > at) inside = true
        else {
          lineStart = false
          i = stop
        }
      }
      else if (c == '[') {
        // a link: its words to `](`, and its address to `)`
        val close = text.indexOf("](", i + 1)
        if (close >= 0 && close < lineEnd(text, i)) {
          val line = lineEnd(text, close)
          val paren = text.indexOf(')', close + 2)
          val stop = if (paren < 0 || paren >= line) line else paren + 1
          if (stop > at) inside = true
          else i = stop
        }
        else i += 1
        lineStart = false
      }
      else {
        lineStart = c == '\n'
        i += 1
      }
    }
    val to = math.min(at, text.length)
    var start = to
    while (start > 0 && !space(text.charAt(start - 1))) start -= 1
    val word = text.substring(start, to)
    !inside && !fenced && word.indexOf("://") < 0 && !word.startsWith("www.")
  }

  // the face that ends at `end` in `text` (where a space or a new line was just typed) as its emoji, the caret after
  // that space, where it stands alone in plain words and was neither taken back nor pasted there
  private def faceBefore(text: String, end: Int, undone: Vector[EmojiConversion],
                         spans: Vector[PastedSpan]): Option[EmojiTyped] = {
    // (a space typed beside one already there leaves the face before them as it was; a new line after it, the next
    // line's, does not: a face typed at the end of a line above another converts as one on the last line does)
    val beside = end + 1 < text.length && (text.charAt(end + 1) == ' ' || text.charAt(end + 1) == '\t')
    val kept = EmojiTyped(text, 0, None, undone, spans)
    faceEnding(text, end).filter(c => !beside && plainAt(text, c.at) && !held(kept, c.at, c.typed)).map { c =>
      EmojiTyped(text.substring(0, c.at) + c.emoji + text.substring(end), c.at + c.emoji.length + 1,
        Some(EmojiConversion(c.at, c.typed, c.emoji, text.substring(end, end + 1))),
        moved(undone, c.at, c.typed.length, c.emoji.length), movedSpans(spans, c.at, c.typed.length, c.emoji.length))
    }
  }

  // the `:name:` whose closing colon was just typed, ending at `end` in `text`, as its emoji, the caret where the
  // typing ended (`typedTo`) less the name, where it stands apart in plain words and was neither taken back nor pasted
  // there
  private def nameBefore(text: String, end: Int, typedTo: Int, undone: Vector[EmojiConversion],
                         spans: Vector[PastedSpan]): Option[EmojiTyped] = {
    val kept = EmojiTyped(text, 0, None, undone, spans)
    nameEnding(text, end).filter(c => plainAt(text, c.at) && !held(kept, c.at, c.typed)).map { c =>
      EmojiTyped(text.substring(0, c.at) + c.emoji + text.substring(end), typedTo - c.typed.length + c.emoji.length,
        Some(c), moved(undone, c.at, c.typed.length, c.emoji.length), movedSpans(spans, c.at, c.typed.length, c.emoji.length))
    }
  }

  // where `was` and `now` first differ, how much of `was` was taken away there, and how much of `now` was put in its
  // place: a change that could have been made in more than one place (a space typed beside a space) put at the last
  private def changed(was: String, now: String): (Int, Int, Int) = {
    val most = math.min(was.length, now.length)
    var first = 0
    while (first < most && was.charAt(first) == now.charAt(first)) first += 1
    var tail = 0
    while (tail < most - first && was.charAt(was.length - 1 - tail) == now.charAt(now.length - 1 - tail)) tail += 1
    (first, was.length - first - tail, now.length - first - tail)
  }

  // where `removed` characters were taken from `was`, making `now`, within what the conversion `c` put in (its emoji,
  // and the space typed after a face), where that is what was taken: a Backspace straight after it
  private def takenFrom(was: String, now: String, c: EmojiConversion, removed: Int): Option[(EmojiConversion, Int)] =
    if (!was.startsWith(c.emoji + c.after, c.at)) None
    else {
      var at = c.at
      var found = -1
      while (found < 0 && at + removed <= c.at + c.emoji.length + c.after.length) {
        if (was.substring(0, at) + was.substring(at + removed) == now) found = at
        at += 1
      }
      if (found < 0) None else Some((c, found))
    }

  // the spots in `spots` where they are after `removed` characters at `at` were replaced by `added`: one the change
  // touched is gone
  private def moved(spots: Vector[EmojiConversion], at: Int, removed: Int, added: Int): Vector[EmojiConversion] =
    if (removed == 0 && added == 0) spots
    else spots.flatMap { s =>
      if (at >= s.at + s.typed.length) Vector(s)
      else if (at + removed <= s.at) Vector(s.copy(at = s.at + added - removed))
      else Vector.empty
    }

  // the stretches pasted (`spans`) where they are after `removed` characters at `at` were replaced by `added`: what the
  // change took of one is no longer in it, and what it put in is not (typed inside a paste, or after it, is typed)
  private def movedSpans(spans: Vector[PastedSpan], at: Int, removed: Int, added: Int): Vector[PastedSpan] =
    if (spans.isEmpty || (removed == 0 && added == 0)) spans
    else spans.flatMap { s =>
      val end = s.at + s.length
      if (at >= end) Vector(s)
      else if (at + removed <= s.at) Vector(PastedSpan(s.at + added - removed, s.length))
      else {
        val before = if (at > s.at) Vector(PastedSpan(s.at, at - s.at)) else Vector.empty[PastedSpan]
        val after = if (at + removed < end) Vector(PastedSpan(at + added, end - at - removed)) else Vector.empty[PastedSpan]
        before ++ after
      }
    }

  // the end of the line `at` is on: its new line, or the end of `text`
  private def lineEnd(text: String, at: Int): Int = {
    val end = text.indexOf('\n', at)
    if (end < 0) text.length else end
  }

  // a space, a tab or a new line: what a word stands apart by
  private def space(c: Char): Boolean = c == ' ' || c == '\n' || c == '\t' || c == '\r'

  /** The emoji the `:name:` starting at `at` names and where it ends, where it is one standing apart. */
  private[everyui] def named(text: String, at: Int): Option[(String, Int)] = {
    var j = at + 1
    while (j < text.length && nameChar(text.charAt(j))) j += 1
    if (j >= text.length || j == at + 1 || text.charAt(j) != ':') None
    else if (j + 1 < text.length && wordy(text.charAt(j + 1))) None
    else lookup(text.substring(at + 1, j)).map(e => (e, j + 1))
  }

  // Slack's `:skin-tone-2:` (lightest) to `:skin-tone-6:` at `at`: the tone (1 to 5) and where it ends
  private def tonedAt(text: String, at: Int): Option[(Int, Int)] = {
    val mark = ":skin-tone-"
    if (!text.startsWith(mark, at) || at + mark.length + 2 > text.length) None
    else {
      val digit = text.charAt(at + mark.length)
      if (digit >= '2' && digit <= '6' && text.charAt(at + mark.length + 1) == ':') Some((digit - '1', at + mark.length + 2))
      else None
    }
  }

  /** Whether `c` can be in a name: a letter, a digit, `_`, `+` or `-`. */
  private[everyui] def nameChar(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') ||
    (c >= '0' && c <= '9') || c == '_' || c == '+' || c == '-'
  // a letter or a digit: what a name may not touch, so a time or an address is not taken for one
  private def wordy(c: Char): Boolean = c.isLetterOrDigit

  // `emoji` without a skin tone
  private def untoned(emoji: String): String = tones.foldLeft(emoji)((e, t) => e.replace(t, ""))
  // `emoji` without a skin tone or a variation selector: what it is found by
  private def bare(emoji: String): String = untoned(emoji).replace("️", "")
}
