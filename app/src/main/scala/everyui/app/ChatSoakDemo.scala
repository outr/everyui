package everyui.app

import everyui.app.durable.{ClientInfo, DemoRequest, DemoResponse, Tick}
import everyui.chat.*
import everyui.network.Network
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import everyui.util.Clock
import reactify.*
import spice.http.durable.{DurableSocketConfig, ReconnectStrategy}

import scala.concurrent.duration.DurationInt

/** A chat app's long day, for what it leaves behind: two conversations in a `ChatView`, an agent's reply streamed into
  * the one on screen every `every` seconds (2 unless given), `token` letters (6) each 50 ms as a model writes, and a
  * message of yours before each; the conversation on screen changed every `switch` seconds (15), its view taken apart
  * (`Component.dispose`) and a new one made, as an app's screen is; each conversation kept to its last `keep` entries
  * (300), so what it holds stops growing and what still grows is a leak. With `history=<n>` each starts with n entries
  * (none unless given), so that what a reply costs at the end of a long conversation shows from the start. With
  * `socket=ws://host:8731/durable` (server/'s endpoint) a durable client takes the server's ticker events the whole
  * time and has the server drop it every `drops` seconds (20), so it reconnects and resumes; with `stream=socket` too
  * each of its events is the reply's next token, as a model's reply comes to an app (server/'s `--ticker=20` sends
  * fifty a second). After `minutes` (10) of it all stops, and the app idles, which `--idleAudit=1` on the Qt backend
  * reports on (its heap, threads, timers and handlers, and what the loop still does).
  * With `ballast=<MB>` it first makes that much in small objects, in rows, and holds them the whole run, as an app holds
  * its history, for the collector to mark at each collection (the soak's own heap is tens of MB).
  * It logs `soak start`, `soak minute <n> replies <r> switches <s> events <e> drops <d>` each minute, and `soak idle`. */
object ChatSoakDemo {
  private val you = Participant("u-you", "You")
  private val agent = Participant("agent-coder", "Coder", Some(Platform.resolvePath("/images/icon.png")))
  private val words = ("The build is green on every platform. I read the failing spec first, then the change that " +
    "broke it: the frame clock asked for a tick while the window was hidden, and the tick never came. Here is the " +
    "fix, with a spec that holds the window hidden for a second and checks that nothing waits on it.\n\n" +
    "- `Frames.request` asks only while the window is shown\n- the spec runs on every backend\n\n" +
    "```scala\nif (shown) Platform.nextFrame(step)\n```\n")
  // what `ballast` holds: rows of 64 small arrays, as a history's entries hold their words
  private var held: Vector[Array[AnyRef]] = Vector.empty

  def run(): Unit = {
    def arg(name: String, otherwise: Double): Double = Platform.launchArg(name).toDoubleOption.getOrElse(otherwise)
    val every = arg("every", 2.0)
    val switchEvery = arg("switch", 15.0)
    val keep = arg("keep", 300.0).toInt
    val until = Platform.ticks() + arg("minutes", 10.0) * 60000.0
    // about 72 bytes an entry with its share of the row
    val rows = (arg("ballast", 0.0) * 1048576.0 / (64.0 * 72.0)).toInt
    var made = 0
    while (made < rows) {
      val row = new Array[AnyRef](64)
      var i = 0
      while (i < 64) {
        row(i) = new Array[Byte](48)
        i += 1
      }
      held = held :+ row
      made += 1
    }
    ui.backgroundColor := Theme.background()
    val history = arg("history", 0.0).toInt
    val conversations = Vector.fill(2)(Var((0 until history).toVector.map[ChatEntry] { i =>
      val id = "was-" + i.toString
      if (i % 2 == 0) ChatEntry.message(id, you, self = true, "And the Android side?", Some(Clock.real()))
      else ChatEntry.message(id, agent, self = false, words, Some(Clock.real()))
    }))
    var current = 0
    var view: Option[ChatView] = None
    var replies = 0
    var switches = 0
    var events = 0
    var drops = 0
    def busy: Boolean = Platform.ticks() < until

    def show(): Unit = {
      view.foreach { v =>
        ui.children -= v
        v.dispose()
      }
      val v = new ChatView(conversations(current))
      v.size.width := ui.size.width()
      v.size.height := ui.size.height()
      ui.children += v
      view = Some(v)
    }
    def add(e: ChatEntry): Unit = {
      val c = conversations(current)
      val all = c() :+ e
      c @= (if (all.size > keep) all.drop(all.size - keep) else all)
    }
    // the reply being written and how far: a token more at each step, from a timer or (`stream=socket`) a socket's event
    val token = arg("token", 6.0).toInt
    val bySocket = Platform.launchArg("stream") == "socket"
    var writing: Option[ChatEntry.Message] = None
    var written = 0
    def step(): Unit = writing.foreach { m =>
      written = math.min(words.length, written + token)
      m.text @= words.substring(0, written)
      if (written >= words.length) {
        m.streaming @= false
        writing = None
        Platform.after(every, () => reply())
      } else if (!bySocket) Platform.after(0.05, () => step())
    }
    def reply(): Unit = if (busy) {
      val at = Clock.real()
      add(ChatEntry.message("you-" + replies.toString, you, self = true, "And the Android side?", Some(at)))
      val m = ChatEntry.message("coder-" + replies.toString, agent, self = false, time = Some(at), streaming = true)
      add(m)
      replies += 1
      writing = Some(m)
      written = 0
      if (!bySocket) step()
    }
    def switch(): Unit = if (busy) {
      current = 1 - current
      switches += 1
      show()
      Platform.after(switchEvery, () => switch())
    }
    def minute(n: Int): Unit = {
      Platform.log("soak minute " + n.toString + " replies " + replies.toString + " switches " + switches.toString +
        " events " + events.toString + " drops " + drops.toString)
      if (busy) Platform.after(60.0, () => minute(n + 1))
      else Platform.log("soak idle")
    }

    val url = Platform.launchArg("socket")
    if (url.nonEmpty) {
      val dropEvery = arg("drops", 20.0)
      val client = Network.durable[Tick, ClientInfo](url, "ticker", ClientInfo("soak-" + Platform.ticks().toString),
        DurableSocketConfig(reconnectStrategy = ReconnectStrategy.fixedInterval(250.millis)))
      client.onEvent.attach(_ => Platform.later(() => {
        events += 1
        if (bySocket) step()
      }))
      def drop(): Unit = if (busy) {
        drops += 1
        client.ask[DemoRequest, DemoResponse](DemoRequest("drop")).handleError(_ => rapid.Task.unit).start()
        Platform.after(dropEvery, () => drop())
      } else client.close()
      Platform.after(dropEvery, () => drop())
      client.connect().handleError { t =>
        Platform.logError("soak connect", t)
        rapid.Task.unit
      }.start()
    }

    show()
    Platform.log("soak start")
    reply()
    Platform.after(switchEvery, () => switch())
    Platform.after(60.0, () => minute(1))
  }
}
