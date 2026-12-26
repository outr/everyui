package everyui.network

import java.util.concurrent.{CountDownLatch, TimeUnit}
import scala.util.control.NonFatal

/** A pinned origin's `refreshed`, asked once for all the requests a 401 came to together: those that went out before it
  * was last answered take that answer, those that meet it being asked wait for it, and only one after that has it asked
  * again. It is asked on a thread of its own, and an answer that has not come in `patience` milliseconds is none. */
private[network] class OriginRefresh(ask: (Option[List[(String, String)]] => Unit) => Unit, patience: Long) {
  private class Round(val until: Long) {
    val done = new CountDownLatch(1)
    var answer: Option[List[(String, String)]] = None
  }

  private var running: Option[Round] = None
  private var last: Option[List[(String, String)]] = None
  private var answered = 0

  /** Where the asking stands, noted by a request before it reads its headers. */
  def mark: Int = synchronized(answered)

  /** The headers to ask again with, for a request refused that noted `since`; None for none. No longer than `most`
    * milliseconds, the request's own patience. */
  def after(since: Int, most: Long): Option[List[(String, String)]] = {
    val round = synchronized {
      if (running.exists(r => System.nanoTime() - r.until >= 0L)) running.foreach(r => ended(r, None))
      if (running.isEmpty && answered == since) {
        val r = new Round(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(patience))
        running = Some(r)
        start(r)
      }
      running
    }
    round match {
      case Some(r) =>
        val left = TimeUnit.NANOSECONDS.toMillis(r.until - System.nanoTime()) + 1L
        r.done.await(math.max(0L, math.min(left, most)), TimeUnit.MILLISECONDS)
        synchronized {
          if (System.nanoTime() - r.until >= 0L) ended(r, None)
          r.answer
        }
      case None => synchronized(last)
    }
  }

  private def start(r: Round): Unit = {
    val thread = new Thread(() =>
      try ask(answer => ended(r, answer))
      catch { case NonFatal(_) => ended(r, None) }, "everyui-origin-refresh")
    thread.setDaemon(true)
    thread.start()
  }

  // `r` answered: once, by the first to say so
  private def ended(r: Round, answer: Option[List[(String, String)]]): Unit = synchronized {
    if (running.exists(_ eq r)) {
      running = None
      r.answer = answer
      last = answer
      answered += 1
      r.done.countDown()
    }
  }
}
