package everyui.qt

import everyui.network.{HttpCall, NetworkBackend}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** On Scala Native, work in hand holds no thread of its own, and the threads it runs on are named for what they are:
  * rapid's fibers suspend while they wait (rapid 2.9.12; before it each waiting one kept a thread of Scala's global
  * context, and an app had thousands), on rapid's pool (`rapid-<n>`), spice's curl driver is `spice-curl`, and
  * EveryUI's work off the drawing thread `everyui-work`. Scala Native gives a thread's name to Java alone, so a thread
  * nobody named for the system has the program's own name. */
class QtThreadsSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  /** Each thread's name for the system, but the main one's (a thread gone meanwhile left out). */
  private def named(): List[String] = {
    val main = Os.pid().toString
    Option(new java.io.File("/proc/self/task").listFiles).map(_.toList).getOrElse(Nil).filter(_.getName != main)
      .flatMap(task => comm(new java.io.File(task, "comm")))
  }
  private def comm(file: java.io.File): Option[String] =
    try {
      val in = new java.io.BufferedReader(new java.io.FileReader(file))
      try Option(in.readLine()).map(_.trim) finally in.close()
    } catch { case _: java.io.IOException => None }

  "Work in hand" should {
    "hold no thread each, and run on threads named for what they are: requests on their way, tasks waiting, work off " +
      "the drawing thread" in {
      val program = {
        val in = new java.io.BufferedReader(new java.io.FileReader("/proc/self/comm"))
        try in.readLine().trim finally in.close()
      }
      // the requests and tasks it starts
      var started: Seq[rapid.Fiber[?]] = Nil
      // a server that takes the connections and never answers
      val server = new java.net.ServerSocket(0, 1024, java.net.InetAddress.getLoopbackAddress)
      try {
        val url = "http://127.0.0.1:" + server.getLocalPort.toString + "/never"
        NetworkBackend.http(HttpCall("GET", url, timeout = 1.0)).attempt.sync()   // the client and its pool up
        val already = named()
        val before = already.size
        val calls = (1 to 1000).map(_ => NetworkBackend.http(HttpCall("GET", url, timeout = 30.0)).attempt.start())
        val sleeps = (1 to 1000).map(_ => rapid.Task.sleep(scala.concurrent.duration.FiniteDuration(5, "s")).start())
        started = calls ++ sleeps
        (1 to 1000).foreach(_ => everyui.render.Platform.offThread(() => ()))
        Progress.sleep(Seq(Progress.self), 2.0)
        val during = named()
        // no more than rapid's pool (a worker a core) and a few of EveryUI's and Qt's own
        (during.size - before) should be <= Runtime.getRuntime.availableProcessors() + 8
        // a thread nobody named has the program's name (Scala Native names none): none more than the run had already
        // (the test runner's, the specs' before this)
        during.count(_ == program) should be <= already.count(_ == program)
        during should contain("spice-curl")
        during should contain("everyui-work")
        during.exists(_.startsWith("rapid-")) shouldBe true
      } finally {
        server.close()
        // what it started let finish here (the requests fail once the server is gone, retried as spice retries them), so
        // none of it runs on into the specs after this one
        started.foreach(_.sync())
      }
    }
  }
}
