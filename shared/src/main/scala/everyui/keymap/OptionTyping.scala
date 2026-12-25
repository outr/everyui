package everyui.keymap

/** Which wins, a chord of Option and a letter or a digit or the character that key types, while something that takes
  * typing has the focus (`Keymap.optionTyping`, which says all of it): the character always, the character only where it
  * is a letter or an accent, or the command always. */
enum OptionTyping {
  case Characters, Letters, Commands
}
