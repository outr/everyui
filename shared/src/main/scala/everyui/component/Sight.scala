package everyui.component

/** What of a row shows, as what is made in the row asks it (a long message's Markdown, which makes what shows first and
  * the rest over frames: `everyui.markdown.MarkdownBuild`), and how the row's list keeps that where it is as the rest
  * comes in over it. A list's rows have one (`VirtualList.sightOf`). */
private[everyui] trait Sight {
  /** How far down the row the view's top is, in pixels: below 0 where the row starts under it. */
  def top: Double

  /** How tall the view is. */
  def height: Double

  /** How tall the row is taken to be: as it was last drawn, else guessed. */
  def tall: Double

  /** How wide what is made may be. */
  def width: Double

  /** Whether the view is kept at the end of its rows. */
  def followsEnd: Boolean

  /** How far under the view's top `part`, in the row, starts. */
  def below(part: Component): Double

  /** `part`, in the row, to stay where it is in the view while what is over it in the row changes, until the rows are
    * scrolled (`settle`): called before the change. */
  def keep(part: Component): Unit

  /** The rows placed for what changed, where their sizes are read: what was kept is where it was. */
  def settle(): Unit
}

private[everyui] object Sight {
  /** What shows of the row something is being made for now, where its maker said: null otherwise. */
  var now: Sight = null

  /** `f`, which makes what goes in the row `sight` is of. */
  def during[T](sight: Sight)(f: => T): T = {
    val was = now
    now = sight
    try f finally now = was
  }
}
