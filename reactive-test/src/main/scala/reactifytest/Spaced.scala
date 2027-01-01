package reactifytest

/** A class made in a second way too, whose constructor calls what only it does (`MoreCollections.values`). */
final class Spaced(val text: String, val wide: Int) {
  def this(n: Int) = this(MoreCollections.spaced(n), n)
}
