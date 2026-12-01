package everyui.window

import java.io.File

/** The primary chosen where there is no session bus (macOS, Windows, a Linux without one): the holder of a lock on a
  * file in the app's own directory, which answers the others on a Unix socket beside it, a line asked and a line
  * answered ("open <path>", "raise"; "yes" or "no"). Every other window waits on the lock, on a thread of its own,
  * and the first to get it as the holder ends takes over, the socket with it. */
private[window] object WindowLock {
  /** As `WindowBus.elect`: false where this launch handed itself over. */
  def elect(dir: File, ask: Option[(String, String)]): Boolean = {
    val lock = new File(dir, "primary.lock").getPath
    val socket = new File(dir, "primary.socket").getPath
    def serve(): Unit = LocalLock.serve(socket, line => {
      val (what, path) = line.span(_ != ' ')
      val answer = new java.util.concurrent.CompletableFuture[Boolean]()
      Windows.deliver(() => answer.complete(Windows.asked(what, path.drop(1))))
      try if (answer.get(10, java.util.concurrent.TimeUnit.SECONDS)) "yes" else "no"
      catch { case _: Exception => "no" }
    })
    if (LocalLock.tryLock(lock)) {
      serve()
      true
    }
    else if (ask.exists((what, path) => handOver(socket, if (what == "open") "open " + path else what))) false
    else {
      Windows.secondary()
      LocalLock.await(lock, () => {
        serve()
        Windows.tookOver()
      })
      true
    }
  }

  // asked of the primary, which may hold the lock a moment before its socket is there
  private def handOver(socket: String, line: String): Boolean = {
    val until = System.currentTimeMillis() + 3000L
    var answer = LocalLock.ask(socket, line)
    while (answer.isEmpty && System.currentTimeMillis() < until) {
      Thread.sleep(100L)
      answer = LocalLock.ask(socket, line)
    }
    answer.contains("yes")
  }
}
