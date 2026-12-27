package everyui.window

import java.io.File

/** The primary chosen where there is no session bus (macOS, Windows, a Linux without one): the holder of a lock on a
  * file in the app's own directory, which answers the others on a Unix socket beside it, a line asked and a line
  * answered ("open <path>", "raise", or "hand" with all a launch hands over, `Handed.line`; "yes" or "no"), at once, on the socket's thread (`Windows.takes`): the window is
  * opened after, on the app's thread, once the answer has reached the launch that asked (where that has stopped
  * waiting and gone, the yes cannot be written to it, and nothing is done). A launch asking waits
  * `Windows.HandOverWait` for the answer, and goes its own way without one. Every other window waits on the lock, on a
  * thread of its own, and the first to get it as the holder ends takes over, the socket with it. */
private[window] object WindowLock {
  /** As `WindowBus.elect`: false where this launch handed itself over. */
  def elect(dir: File, ask: Option[Handed]): Boolean = {
    val lock = new File(dir, "primary.lock").getPath
    val socket = new File(dir, "primary.socket").getPath
    def asked(line: String): Handed = Handed.read(line).getOrElse {
      val (what, path) = line.span(_ != ' ')
      Handed(what, path.drop(1))
    }
    def serve(): Unit = LocalLock.serve(socket, line => if (Windows.takes(asked(line))) "yes" else "no",
      (line, answer) => if (answer == "yes") Windows.carry(asked(line)))
    // (a primary of an EveryUI before 0.1.125 says no to `hand`, doing nothing: asked as it was, the rest left behind)
    def hand(h: Handed): Boolean = (h.more && handOver(socket, h.line)) ||
      handOver(socket, if (h.what == "open") "open " + h.path else h.what)
    if (LocalLock.tryLock(lock)) {
      serve()
      true
    }
    else if (ask.exists(hand)) false
    else {
      Windows.secondary()
      LocalLock.await(lock, () => {
        serve()
        Windows.tookOver()
      })
      true
    }
  }

  // asked of the primary, which may hold the lock a moment before its socket is there: asked again while nothing listens
  // on it, three seconds at most; once something does, its answer waited for `HandOverWait`
  private def handOver(socket: String, line: String): Boolean = {
    val began = System.nanoTime()
    val until = System.currentTimeMillis() + 3000L
    var answer = LocalLock.ask(socket, line, Windows.HandOverWait)
    while (answer.isEmpty && System.currentTimeMillis() < until) {
      Thread.sleep(100L)
      answer = LocalLock.ask(socket, line, Windows.HandOverWait)
    }
    // heard, but no answer in time ("" is what a socket that answers nothing gives)
    if (answer.contains("")) Windows.unanswered((System.nanoTime() - began) / 1000000L)
    answer.contains("yes")
  }
}
