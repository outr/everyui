package everyui.keymap

/** What each key of the person's keyboard types with nothing held, by the web's name for its place
  * (`KeyboardEvent.code`: "KeyQ", the key right of Tab, which types "a" on a French one): as the browser says it (`laid`),
  * else as the person's own presses have told (`heard`), else as a US keyboard has it. */
class KeyLayout {
  private var said: Map[String, String] = Map.empty
  private var learnt: Map[String, String] = Map.empty

  /** The layout as the browser says it: each key's character by its place. */
  def laid(keys: Map[String, String]): Unit = said = keys

  /** Hear a key pressed with nothing but Shift held, at `code`, typing `name`. Whether it is news that is not as the
    * browser said: the person has changed their layout, and it is to be asked again. */
  def heard(code: String, name: String, shift: Boolean): Boolean =
    if (code.isEmpty || name.length != 1 || (shift && !KeyLayout.letter(name))) false
    else {
      val c = name.toLowerCase
      if (learnt.get(code).contains(c)) false
      else {
        learnt = learnt + (code -> c)
        said.get(code).exists(_.toLowerCase != c)
      }
    }

  /** The letter or digit of the key at `code`, "" for a key that is neither. A digit's key is its digit though a French
    * one types "&" there, and a letter outside the Latin ones is the US keyboard's at its place, as the system's own
    * shortcuts have it (a chord names "T", which a Russian keyboard types nowhere). */
  def plain(code: String): String =
    if (code.length == 6 && code.startsWith("Digit")) code.substring(5)
    else {
      val us = if (code.length == 4 && code.startsWith("Key")) code.substring(3).toLowerCase else ""
      val c = said.getOrElse(code, learnt.getOrElse(code, us)).toLowerCase
      if (!KeyLayout.letter(c)) ""
      else if (us.nonEmpty && c.charAt(0).toInt > KeyLayout.LastLatin) us
      else c
    }
}

object KeyLayout {
  // the end of the Latin letters (Latin Extended-B)
  private val LastLatin: Int = 0x24f

  private def letter(s: String): Boolean = s.length == 1 && s.charAt(0).isLetter
}
