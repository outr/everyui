package everyui.app

import everyui.async.Task
import everyui.chat.*
import everyui.component.*
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.render.Platform
import everyui.theme.{Palette, Theme}
import everyui.ui
import reactify.*

/** How fast a long conversation opens: `n` entries (50 unless given) as a coding agent's transcript has them, long
  * Markdown answers with code blocks, tables and lists, tool calls led by somebody's avatar or an icon with a body under
  * them, pictures, short replies, and some from each of four people, built into a `ChatView` `at` seconds after the app
  * starts (1 unless given), once the page has settled. It logs `chatperf built <ms> from <tick>` for the construction
  * and the view put on the screen, then `chatperf ok <first row shown> <ms> rows <rows made>` once it has drawn,
  * `chatperf frame <ms>` at the first frame after it and `chatperf filled <ms> frames <n> longest <ms>` once every row
  * in view is made and measured and `chatperf complete` once those beyond it are too; `again=<k>` opens it k more
  * times, a second apart, for numbers past the first open, each made ahead (`ChatView.prepare`) with `prepare=1`.
  * `reply=<words>` adds the agent's answer in those words as the newest entry, and `older=<seconds>` has earlier
  * pages come that long after they are asked for. `rails=1` gives the entries rails (`ChatEntry.rail`), a topic of seven
  * at a time in `ChatDemo.topicColors`. `theme=light` for the light theme, `rtl=1` for right to left, `picture=1` for a
  * picture behind the conversation, the others' bubbles letting it through as an app's picture theme does.
  * `look=bubbles`, `plain` or `compact` opens it in that look, and `look=turns` in each in turn, every open logging
  * `chatperf look <name> built <ms> complete <ms> longest <ms>` with a decimal, so that looks are compared under one load.
  * `scroll=<seconds>` scrolls it from its foot to its head and back once it is complete, timing every frame. */
object ChatPerfDemo {
  private def you: Participant = Participant("u-you", "You")
  private def sam: Participant = Participant("u-sam", "Sam", Some(Platform.resolvePath("/images/everyui-mark.png")))
  private def agent: Participant = Participant("agent-coder", "Coder", Some(Platform.resolvePath("/images/icon.png")))
  private def scout: Participant = Participant("agent-scout", "Scout")

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    if (Platform.launchArg("rtl") == "1") Direction.set(true)
    ui.backgroundColor := Theme.background()
    val n = Platform.launchArg("n").toIntOption.getOrElse(50)
    val at = Platform.launchArg("at").toDoubleOption.getOrElse(1.0)
    Platform.after(at, () => open(n, Platform.launchArg("again").toIntOption.getOrElse(0), None))
  }

  // the looks look= names, how many were opened so far (look=turns), and what the last took to be built
  private lazy val looks: Vector[(String, ConversationLook)] = Vector("bubbles" -> Transcript.looks.bubbles,
    "plain" -> Transcript.looks.plainRows, "compact" -> Transcript.looks.compact)
  private var opened = 0
  private var builtIn = 0.0

  // the look the next conversation opens in set, and its name ("" where look= names none)
  private def nextLook(): String = {
    val asked = Platform.launchArg("look")
    val next = if (asked == "turns") Some(looks(opened % looks.length)) else looks.find(_._1 == asked)
    opened += 1
    next.foreach(l => Transcript.conversationLook @= l._2)
    next.map(_._1).getOrElse("")
  }

  private def tenth(ms: Double): String = (math.round(ms * 10.0) / 10.0).toString

  // the conversation built and shown, timed, or shown where it was made ahead (`ready`); `again` more times after it,
  // each a second after the last filled in, each made ahead meanwhile with prepare=1 (`ChatView.prepare`)
  private def open(n: Int, again: Int, ready: Option[ChatView]): Unit = {
    val look = nextLook()
    val started = Platform.ticks()
    val chat = ready.getOrElse(made(n))
    if (railed) chat.rails @= true
    if (Platform.launchArg("picture") == "1") {
      val picture = new Backdrop
      picture.source @= "/images/header-gradient.png"
      picture.size.width := ui.size.width()
      picture.size.height := ui.size.height()
      ui.children += picture
      chat.backgroundColor := everyui.Color.Clear
      MessageView.othersOpacity @= 0.8
    }
    chat.size.width := ui.size.width()
    chat.size.height := ui.size.height()
    ui.children += chat
    builtIn = Platform.ticks() - started
    Platform.log("chatperf built " + (Platform.ticks() - started).toInt.toString + " from " + started.toInt.toString)
    Platform.after(0.0, () => {
      val t = chat.transcript
      val first = if (t.list.count == 0) "" else t.list.keyAt(t.list.indexAt(t.list.offset()))
      val made = t.list.rows.count(r => r.visible() && r.item().nonEmpty)
      Platform.log("chatperf ok " + first + " " + (Platform.ticks() - started).toInt.toString + " rows " +
        made.toString)
    })
    watch(chat, look, started, () => scrolled(chat, () => if (again > 0) {
      val next = if (Platform.launchArg("prepare") != "1") None else {
        val ahead = made(n)
        ahead.prepare(ui.size.width(), ui.size.height())
        Some(ahead)
      }
      Platform.after(1.0, () => {
        ui.children -= chat
        chat.dispose()
        open(n, again - 1, next)
      })
    }))
  }

  // with scroll=<seconds>, once it is complete, the conversation scrolled from its foot to its head and back again, the
  // offset set every frame (as a wheel or a glide moves it), that long in all: `chatperf scroll frames <n> mean <ms> p50
  // <ms> p95 <ms> p99 <ms> longest <ms>` of the waits between frames, the rows made on the way counted in
  // (a renderer measured against another: QSG_RHI_BACKEND for Qt Quick); then `done`
  private def scrolled(chat: ChatView, done: () => Unit): Unit =
    Platform.launchArg("scroll").toDoubleOption.filter(_ > 0.0) match {
      case None => done()
      case Some(seconds) =>
        val list = chat.transcript.list
        val furthest = math.max(0.0, list.total - list.size.height())
        val started = Platform.ticks()
        var last = started
        var waits = Vector.empty[Double]
        def frame(): Unit = {
          val now = Platform.ticks()
          if (now > started) waits = waits :+ (now - last)
          last = now
          val along = (now - started) / (seconds * 1000.0)
          if (along >= 1.0) {
            val sorted = waits.sorted
            def at(p: Double): Int =
              if (sorted.isEmpty) 0 else math.round(sorted(math.min(sorted.length - 1, (p * sorted.length).toInt))).toInt
            val mean = if (sorted.isEmpty) 0.0 else math.round(sorted.sum / sorted.length * 100.0) / 100.0
            val longest = if (sorted.isEmpty) 0 else math.round(sorted.last).toInt
            Platform.log("chatperf scroll frames " + sorted.length.toString + " mean " + mean.toString + " p50 " +
              at(0.5).toString + " p95 " + at(0.95).toString + " p99 " + at(0.99).toString + " longest " +
              longest.toString)
            done()
          } else {
            // from the foot to the head in the first half, and back in the second
            val up = if (along < 0.5) along * 2.0 else (1.0 - along) * 2.0
            list.scrollTop(furthest * (1.0 - up))
            Platform.nextFrame(() => frame())
          }
        }
        Platform.nextFrame(() => frame())
    }

  // the conversation, made (and with reply=, the agent's answer in those words last)
  private def made(n: Int): ChatView = {
    val reply = Platform.launchArg("reply")
    val entries = Var(page(n, 1790000000000L) ++ (if (reply.isEmpty) Vector.empty
      else Vector(ChatEntry.message("reply", agent, self = false, reply, Some(1790000000000L),
        meta = Some("model large")))))
    new ChatView(entries, older)
  }

  // the frames after it is built, each timed: `chatperf frame <ms>` for the first drawn, `chatperf filled <ms> frames
  // <n> longest <ms>` once every row in view is made, its sizes read and the view at the bottom, and `chatperf complete
  // <ms> frames <n> longest <ms>` once the rows made beyond the view are too (none more for ten frames), with the
  // longest wait between two frames from the start
  private def watch(chat: ChatView, look: String, started: Double, done: () => Unit): Unit = {
    var frames = 0
    var last = started
    var longest = 0.0
    var filled = false
    var made = -1
    var madeAt = started
    var still = 0
    def frame(): Unit = {
      val now = Platform.ticks()
      longest = math.max(longest, now - last)
      last = now
      frames += 1
      if (frames == 1) Platform.log("chatperf frame " + (now - started).toInt.toString)
      val list = chat.transcript.list
      val first = list.indexAt(list.offset())
      val shownLast = list.indexAt(list.offset() + list.size.height())
      if (!filled && list.count > 0 && everyui.component.feature.MeasuredFeature.settled &&
        (first to shownLast).forall(i => list.rowAt(i).exists(_.item().nonEmpty)) &&
        list.offset() >= list.total - list.size.height() - 1.0) {
        filled = true
        Platform.log("chatperf filled " + (now - started).toInt.toString + " frames " + frames.toString +
          " longest " + longest.toInt.toString)
      }
      val count = list.rows.count(r => r.visible() && r.item().nonEmpty)
      if (count != made) {
        made = count
        madeAt = now
        still = 0
      } else still += 1
      if ((filled && still >= 10) || frames > 600) {
        Platform.log("chatperf complete " + (madeAt - started).toInt.toString + " frames " + frames.toString +
          " longest " + longest.toInt.toString + " rows " + made.toString)
        if (look.nonEmpty) Platform.log("chatperf look " + look + " built " + tenth(builtIn) + " complete " +
          tenth(madeAt - started) + " longest " + tenth(longest))
        done()
      }
      else Platform.nextFrame(() => frame())
    }
    Platform.nextFrame(() => frame())
  }

  // with older=<seconds>, earlier pages of three short messages, each that long in coming, sixty of them
  private def older: Option[() => Task[Vector[ChatEntry]]] = Platform.launchArg("older").toDoubleOption.map { wait =>
    var pages = 0
    () => Task.async[Vector[ChatEntry]] { done =>
      Platform.after(wait, () => {
        pages += 1
        done(if (pages > 60) Vector.empty else (0 until 3).toVector.map(i => ChatEntry.message("o" + pages.toString +
          "-" + i.toString, sam, self = false, "Earlier " + pages.toString, Some(1780000000000L + pages * 3000L + i))))
      })
    }
  }

  /** `n` entries, oldest first, one a minute up to `end`. */
  def page(n: Int, end: Long): Vector[ChatEntry] = (0 until n).toVector.map { i =>
    val e = entry(i, end - (n - i).toLong * 60000L)
    if (railed) e.rail @= Some(ChatDemo.topicColors((i / 7) % ChatDemo.topicColors.length))
    e
  }

  private def railed: Boolean = Platform.launchArg("rails") == "1"

  private def entry(i: Int, time: Long): ChatEntry = i % 10 match {
    case 0 => ChatEntry.message("p" + i.toString, you, self = true, ask(i), Some(time))
    case 1 => ChatEntry.activity("p" + i.toString, "Read " + file(i), ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("read " + file(i), "212 lines")), Some(time), ActivityLead.Icon(MaterialIcon.Description),
      "`" + file(i) + "`, lines 1 to 212")
    case 2 => ChatEntry.activity("p" + i.toString, "Ran a command", ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("sbt test", "[info] 412 passed")), Some(time), ActivityLead.Icon(MaterialIcon.Terminal),
      "```\nsbt \"core/testOnly *SocketSpec\" 2>&1 | tail -40\n```")
    case 3 => ChatEntry.message("p" + i.toString, agent, self = false, answer(i), Some(time),
      meta = Some("model large · " + (900 + i * 7).toString + " tokens · 4.2s"))
    case 4 => ChatEntry.activity("p" + i.toString, "Message to Scout", if (i % 3 == 0) ActivityStatus.Failed
      else ActivityStatus.Succeeded, None, Some(time), ActivityLead.Person(scout),
      "Scout, can you look through **" + file(i) + "** for anything that still calls the old reconnect policy? " +
        "List each place with its line, and say whether it needs the new backoff or can keep the fixed delay. " +
        "Don't change anything yet; I want to see the list first.")
    case 5 => ChatEntry.message("p" + i.toString, scout, self = false, "Found " + (i % 7 + 2).toString +
      " places:\n\n- `" + file(i) + ":88` needs the backoff\n- `" + file(i + 1) + ":140` can keep it\n- the test " +
      "helper in `SocketSpec` fakes the clock, so it is fine either way", Some(time))
    case 6 => ChatEntry.message("p" + i.toString, sam, self = false, if (i % 20 == 6) "Looks good to me 👍" else
      "Here is how it looks on my machine:\n\n![the reconnect banner](/images/everyui-mark.png)\n\nThe banner stays " +
        "up a second too long after the socket is back.", Some(time))
    case 7 => ChatEntry.activity("p" + i.toString, "Searched the repository for “ReconnectPolicy”",
      ActivityStatus.Succeeded, Some(ChatEntry.textDetails("grep -rn ReconnectPolicy src/", "src/net/Socket.scala:88")),
      Some(time), ActivityLead.Icon(MaterialIcon.Search))
    case 8 => ChatEntry.message("p" + i.toString, agent, self = false, table(i), Some(time),
      meta = Some("model large · " + (400 + i * 3).toString + " tokens · 2.1s"))
    case _ => ChatEntry.message("p" + i.toString, you, self = true, if (i % 20 == 9) "Thanks, go ahead." else
      "Yes, but keep the fixed delay for the tests, and add a note to the changelog.", Some(time))
  }

  private def file(i: Int): String = "src/main/scala/net/transport/" + List("Socket", "ReconnectPolicy", "Backoff",
    "DurableSocket", "Heartbeat")(i % 5) + ".scala"

  private def ask(i: Int): String = "Step " + (i / 10 + 1).toString + ": the socket drops after a minute idle on the " +
    "staging server. Can you find why, and fix it so it reconnects with a backoff instead of hammering the server? " +
    "Keep the change small."

  private def answer(i: Int): String = "## What I found\n\nThe socket is closed by the proxy after **60 s** without " +
    "traffic, and `" + file(i) + "` reconnects at once, every time, so a dead server is asked again and again. Two " +
    "changes fix it:\n\n1. A heartbeat every 25 s keeps the connection alive through the proxy.\n2. Reconnecting " +
    "waits longer each time, up to 30 s, with some jitter so a fleet of clients does not come back together.\n\n" +
    "```scala\nfinal case class Backoff(base: Double = 0.5, max: Double = 30.0) {\n  def delay(attempt: Int): Double " +
    "= {\n    val d = math.min(max, base * math.pow(2.0, attempt.toDouble))\n    d * (0.8 + Random.nextDouble() * " +
    "0.4)\n  }\n}\n```\n\nThe heartbeat goes in `DurableSocket`, where the timer already is:\n\n```scala\nheartbeat" +
    " = Platform.every(25.0, () => if (open) send(Ping))\n```\n\n> The proxy's idle limit is not ours to change; " +
    "the heartbeat is the usual answer.\n\nI ran `SocketSpec` again and it passes, " + (400 + i).toString +
    " tests in all. See [the proxy docs](https://example.com/proxy#idle) for the limit."

  private def table(i: Int): String = "The runs before and after:\n\n| Run | Drops | Reconnects | Longest gap |\n" +
    "|---|---|---|---|\n| before | 14 | 1,212 | 0.1 s |\n| after | 0 | 3 | 2.4 s |\n| after, server down | — | " +
    (11 + i % 4).toString + " | 30 s |\n\nEverything else is unchanged."
}
