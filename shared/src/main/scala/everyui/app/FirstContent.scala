package everyui.app

import everyui.render.Platform

/** The app's first content on the screen, as the app says it: a chat's transcript, a home screen's rows, what its launch
  * is for. Work a platform starts on its own after the first paint, ahead of being asked (Qt: the web engine started
  * ahead of the first web guest, then Qt Multimedia's backend), is held back until then where the app has said it will
  * tell (`expect`), so it never takes the drawing thread while the app is still building: Qt's engine start holds it
  * 0.5 s and more, and landed between a chat's first paint and its transcript (Voidcraft on raster, 0.1 to 0.4 s later
  * to "chat drawn"). An app that never says is not waited for: the platform starts its work as before. A platform
  * stops waiting after a while (Qt: `QtDesktop.contentWait`), so a launch that shows something else first (a sign-in
  * screen) still has it.
  *
  * {{{
  *   FirstContent.expect()                       // before the first window is drawn
  *   ...
  *   Platform.later(() => FirstContent.drawn())  // the transcript built: drawn on the next turn
  * }}} */
object FirstContent {
  private var expected = false
  private var shown = false
  private var waiting: List[() => Unit] = Nil

  /** The app will say when its first content is drawn (`drawn`): said before its first window is drawn. */
  def expect(): Unit = expected = true

  /** The app's first content is drawn: what waited for it runs, each a moment later on a turn of its own (not in the
    * turn that drew it). Said again, nothing. */
  def drawn(): Unit = if (!shown) {
    shown = true
    release()
  }

  /** Whether a platform waits for the app's first content now: the app said it would tell, and has not yet. */
  def awaited: Boolean = expected && !shown

  /** `f` once the app's first content is drawn: at once where it has been, or where the app never said it would tell;
    * else a moment after it is (`drawn`), or once the platform stops waiting (`stopWaiting`). */
  def whenDrawn(f: () => Unit): Unit = if (awaited) waiting = f :: waiting else f()

  /** The platform waits no longer (its time for the content is up): what waited runs as if the content were drawn. */
  private[everyui] def stopWaiting(): Unit = if (awaited) {
    expected = false
    release()
  }

  private def release(): Unit = {
    val ready = waiting.reverse
    waiting = Nil
    ready.foreach(f => Platform.after(0.1, f))
  }
}
