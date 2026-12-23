package everyui.image

/** What an image node draws, as its backend goes about it: the picture it was asked for last (`ask`), whether that has
  * come (`came`), and whether anything is drawn, the picture before it left up while another is on its way or where it
  * failed. A backend's node keeps one and tells it what it does; `ImageView` hears from it (`hear`) whether its picture
  * is drawn, so one that was let go out of sight and failed as it was asked for again is known to be missing. */
private[everyui] final class PictureDrawn {
  private var asked = ""
  // the picture asked for has come or failed; and one is drawn, it or the one before it
  private var settled = true
  private var shows = false
  private var heard: (Boolean, Boolean) => Unit = null

  /** The picture asked for last, "" for none. */
  def source: String = asked

  /** `f` told as a picture asked for has come (true, false) or failed (false, and whether the one before it is still
    * drawn), at once or later; null tells nobody. */
  def hear(f: (Boolean, Boolean) => Unit): Unit = heard = f

  /** `source` asked for: "" for none, whatever was drawn let go. */
  def ask(source: String): Unit = {
    asked = source
    settled = source.isEmpty
    if (source.isEmpty) shows = false
  }

  /** Whether the picture asked for is still on its way with nothing drawn meanwhile. */
  def coming: Boolean = !settled && !shows

  /** An answer for `source`, `had` where its picture came: whether the node is to draw it. Nothing for one asked for
    * before another. */
  def came(source: String, had: Boolean): Boolean =
    if (source != asked || source.isEmpty) false
    else {
      settled = true
      if (had) shows = true
      if (heard != null) heard(had, !had && shows)
      had
    }
}
