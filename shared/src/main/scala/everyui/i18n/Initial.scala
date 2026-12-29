package everyui.i18n

/** The first character of a name, to stand for it where there is no picture: one as people see it, which may be written
  * as several (a letter and its marks, a flag, a family of emoji), found the same on every platform. */
private[everyui] object Initial {
  /** `name`'s, upper case where that is one character too ("ß" stays as it is); None for a blank name. */
  def of(name: String): Option[String] = {
    val text = name.dropWhile(c => c.isWhitespace || turns(c))
    if (text.isEmpty) None else Some(capital(first(text)))
  }

  private def first(text: String): String = {
    var last = text.codePointAt(0)
    var end = Character.charCount(last)
    // a flag is two letters
    if (flagged(last) && end < text.length && flagged(text.codePointAt(end))) end += 2
    var going = true
    while (going && end < text.length) {
      val next = text.codePointAt(end)
      if (clings(next) || joined(last, next)) {
        last = next
        end += Character.charCount(next)
      }
      else going = false
    }
    text.substring(0, end)
  }

  private def capital(one: String): String = {
    val upper = one.toUpperCase
    // Georgian has capitals for whole words alone, which few fonts draw
    val georgian = one.charAt(0) >= '\u10d0' && one.charAt(0) <= '\u10ff'
    if (georgian || upper.length > one.length) one else upper
  }

  // says which way what follows runs, and shows nothing
  private def turns(c: Char): Boolean =
    c == '\u200e' || c == '\u200f' || c == '\u061c' || c == '\ufeff' || (c >= '\u202a' && c <= '\u202e') ||
      (c >= '\u2066' && c <= '\u2069')

  private def flagged(c: Int): Boolean = c >= 0x1f1e6 && c <= 0x1f1ff

  // drawn as part of what is before it: a mark, a joiner, an emoji's skin, a flag's region, and the vowels of Thai and
  // Lao and the voicing of narrow kana, which are letters by themselves
  private def clings(c: Int): Boolean = {
    val kind = Character.getType(c)
    kind == Character.NON_SPACING_MARK.toInt || kind == Character.ENCLOSING_MARK.toInt ||
      kind == Character.COMBINING_SPACING_MARK.toInt || c == 0x200d || (c >= 0x1f3fb && c <= 0x1f3ff) ||
      (c >= 0xe0020 && c <= 0xe007f) || c == 0x0e33 || c == 0x0eb3 || c == 0xff9e || c == 0xff9f
  }

  // the next emoji after a joiner; the consonant a virama joins to the one before, in the scripts of India that draw
  // the two as one; and the rest of a Korean syllable written in its parts
  private def joined(last: Int, next: Int): Boolean =
    (last == 0x200d && next >= 0x2190) ||
      (viramas.contains(last) && next / 128 == last / 128 && Character.isLetter(next)) ||
      (last >= 0x1100 && last <= 0x11ff && next >= 0x1160 && next <= 0x11ff)

  private val viramas: Set[Int] = Set(0x094d, 0x09cd, 0x0acd, 0x0b4d, 0x0c4d, 0x0d4d)
}
