package everyui.app

import everyui.Window
import everyui.render.Platform

/** Whether the app is in front, in any of its windows: for what it has once and does only while somebody can see it (the
  * times that move on, a picture that failed tried again), which is no one window's. `Platform.onAway` and `onResume` are
  * the window acting's, so what heard them for the whole app stopped as the window it began in was put away, with another
  * still on the screen, and heard nothing more once that one was closed.
  *
  * Away is told as the last window in front goes away (or is closed), and back as the first comes back (or is opened). With
  * one window, as on most platforms, each is told whenever that window's is. */
private[everyui] object AppFront {
  private var aways: List[() => Unit] = Nil
  private var backs: List[() => Unit] = Nil
  // the windows followed, those of them that are away, and whether away was told
  private var followed: List[Window] = Nil
  private var left: List[Window] = Nil
  private var gone = false

  /** `f` as the app goes away from the front, every window of it. For good: what asks is the app's. */
  def onAway(f: () => Unit): Unit = {
    aways = aways :+ f
    followAll()
  }

  /** `f` as it is in front again, in any window. */
  def onResume(f: () => Unit): Unit = {
    backs = backs :+ f
    followAll()
  }

  private def asked: Boolean = aways.nonEmpty || backs.nonEmpty

  private def followAll(): Unit = {
    follow(Window.current)
    Window.all.foreach(w => follow(w))
  }

  private def follow(w: Window): Unit = if (w.isOpen && !followed.exists(_ eq w)) {
    followed = w :: followed
    w.within {
      Platform.onAway(() => wentAway(w))
      Platform.onResume(() => cameBack(w))
    }
  }

  private def allAway: Boolean = Window.all.forall(w => left.exists(_ eq w))

  private def wentAway(w: Window): Unit = {
    if (!left.exists(_ eq w)) left = w :: left
    if ((!gone || !Window.many) && allAway) tellAway()
  }

  private def tellAway(): Unit = {
    gone = true
    aways.foreach(f => f())
  }

  private def cameBack(w: Window): Unit = {
    left = left.filterNot(_ eq w)
    val was = gone
    gone = false
    if (was || !Window.many) backs.foreach(f => f())
  }

  /** `w` was opened (its root is made): followed too, and the app in front again where it had no window there. */
  def opened(w: Window): Unit = if (asked) {
    follow(w)
    if (gone) cameBack(w)
  }

  /** `w` is closed for good, and no longer among the app's. */
  def closed(w: Window): Unit = if (asked) {
    followed = followed.filterNot(_ eq w)
    left = left.filterNot(_ eq w)
    // (the last of them is the app's end, or leaves it with no window to be away: one opened after is no coming back)
    if (!gone && Window.all.nonEmpty && allAway) tellAway()
  }
}
