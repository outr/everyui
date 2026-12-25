package everyui.event

/** What Option (Alt) makes of a letter or a digit pressed with it and neither Ctrl nor Command, as a backend reports it
  * with the key (`Platform.optionKey`): `plain`, the key without Option on the person's own layout ("t"; the digit of a
  * digit's key), and `types`, the character it types with it ("†"), `OptionKey.Dead` for one that waits for the next (an
  * accent), "" where it types none (Alt on Windows and Linux). `OptionKey.none` for any other key. */
case class OptionKey(plain: String, types: String)

object OptionKey {
  val none: OptionKey = OptionKey("", "")
  /** The web's name for a key that types nothing until the next: an accent's. */
  val Dead: String = "Dead"
}
