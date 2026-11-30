package everyui.font

/** The weight a browser draws words in where their family has no face of the weight asked for (CSS Fonts 4's font
  * matching), for a backend that chooses among a family's installed faces itself: 400 to 500 tries itself up to 500,
  * then lighter, then heavier; above 500 itself and heavier, then lighter; below 400 itself and lighter, then heavier.
  * A platform's own choice is the nearest, which drew a semibold 600 of a system face with no SemiBold (Noto Sans:
  * Medium and Bold) Medium, lighter than the browser's Bold. Qt's layer has the same rule in its C++ (`cssMatch`).
  *
  * {{{
  *   FontMatch.weight(List(400, 700), 600)   // 700
  *   FontMatch.weight(List(400, 700), 500)   // 400
  * }}} */
object FontMatch {
  /** The weight of `have` (a family's faces' weights) a browser draws `weight` at; `weight` itself where there are
    * none, or it is among them. */
  def weight(have: Seq[Int], weight: Int): Int = {
    val sorted = have.distinct.sorted
    // the lightest above `from` up to `upTo`, and the heaviest below `from`
    def heavier(from: Int, upTo: Int): Option[Int] = sorted.find(w => w > from && w <= upTo)
    def lighter(from: Int): Option[Int] = sorted.filter(_ < from).lastOption
    if (sorted.isEmpty || sorted.contains(weight)) weight
    else if (weight >= 400 && weight <= 500)
      heavier(weight, 500).orElse(lighter(weight)).orElse(heavier(500, 1000)).getOrElse(weight)
    else if (weight > 500) heavier(weight, 1000).orElse(lighter(weight)).getOrElse(weight)
    else lighter(weight).orElse(heavier(weight, 1000)).getOrElse(weight)
  }
}
