package everyui.event

/** Where a finger's tap goes that lands near a small control rather than on it (`Component.tapSlop`): a fingertip
  * covers far more than a mouse's point, so a control smaller than `reach` across (a 24 px glyph, a 32 px icon
  * button) answers a tap anywhere in the `reach` square around its centre, as Apple (44 pt) and Material (48 dp) ask
  * of a touch target, while it is drawn, and laid out beside its neighbours, at its own size. A control already
  * larger than `reach` reaches no further than its edges. Where two such squares overlap, the control whose centre
  * is nearer the tap takes it. A mouse's clicks are never moved. The web, Android, an iPhone and an
  * iPad take a tap by these rules, judged where the finger went down. */
object TapSlop {
  /** How far across a control a finger can tap: Material's 48, which holds Apple's 44. */
  val reach: Double = 48.0

  /** How far a tap at `x`, `y` is from the centre of the control at `left`, `top`, `width` by `height`, where its reach
    * holds the tap; -1 where it does not, or the control has no size (it is not drawn). */
  def distance(x: Double, y: Double, left: Double, top: Double, width: Double, height: Double): Double = {
    val dx = math.abs(x - left - width / 2.0)
    val dy = math.abs(y - top - height / 2.0)
    if (width > 0.0 && height > 0.0 && dx <= math.max(width, reach) / 2.0 && dy <= math.max(height, reach) / 2.0)
      math.sqrt(dx * dx + dy * dy)
    else -1.0
  }

  /** Which of `boxes` (left, top, width and height each) a tap at `x`, `y` is for: of those whose reach holds it,
    * the one with its centre nearest. */
  def pick(x: Double, y: Double, boxes: Vector[(Double, Double, Double, Double)]): Option[Int] = {
    var best = -1
    var nearest = Double.MaxValue
    boxes.indices.foreach { i =>
      val (left, top, width, height) = boxes(i)
      val d = distance(x, y, left, top, width, height)
      if (d >= 0.0 && d < nearest) {
        nearest = d
        best = i
      }
    }
    if (best < 0) None else Some(best)
  }

  /** Which of `boxes` a finger's tap is to be taken to, if not where the platform sent its click: reached from where
    * the finger went down (`x`, `y`), never from where a browser moved the click to (Chrome on a phone moves it a few
    * pixels towards what listens for clicks, a list under a header, say, which can take it out of a control's reach);
    * of those `open`, as nothing else that answers a click under the finger holds them back; and none where the click
    * goes to the one chosen already (`already`). */
  def retarget(x: Double, y: Double, boxes: Vector[(Double, Double, Double, Double)], open: Vector[Boolean],
               already: Option[Int]): Option[Int] = {
    val allowed = boxes.indices.toVector.filter(i => open(i))
    pick(x, y, allowed.map(i => boxes(i))).map(i => allowed(i)).filterNot(i => already.contains(i))
  }
}
