package everyui.app

import everyui.async.Task
import everyui.chat.*
import everyui.component.Component
import everyui.markdown.MarkdownView
import everyui.render.Platform
import everyui.theme.{Palette, Theme}
import everyui.ui
import reactify.*

/** Whether a long chat hitches: a conversation whose newest message is one of `paragraphs` paragraphs (200 unless given;
  * headings, lists, tables and code blocks among them), with `n` earlier entries (1000 unless given, as `ChatPerfDemo`
  * has them) that come a hundred at a time as it is scrolled up. A second after the app starts it is opened, and once
  * the long message is whole it is scrolled up, a little every frame, to the first of all its entries. Every wait between
  * two frames is timed, and the longest is how long a frame was held:
  *
  *  - `longchat opened <ms> frames <n> longest <ms>`: from the conversation made to the long message made whole;
  *  - `longchat older <entries> frames <n> longest <ms> over 20 <n>`: the way up, every page coming in above on it, and how
  *    many frames were held for more than 20 ms;
  *  - `longchat ok`, or `longchat FAILED` and what was wrong: a message not whole, a page that never came, or the bottom
  *    lost as the long message was made.
  *
  * `slice=none` makes the long message whole at once (`MarkdownView.slice`), as it was before, and `slice=<ms>` gives each
  * frame that long for it, to compare; `theme=light` for the light theme. */
object LongChatDemo {
  private def you: Participant = Participant("u-you", "You")
  private def agent: Participant = Participant("agent-coder", "Coder", Some(Platform.resolvePath("/images/icon.png")))

  // how far it is scrolled up a frame
  private val stride: Double = 90.0
  private val page: Int = 100

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    ui.backgroundColor := Theme.background()
    Platform.launchArg("slice") match {
      case "none" => MarkdownView.slice @= None
      case ms => ms.toDoubleOption.foreach(d => MarkdownView.slice @= Some(d))
    }
    Platform.after(1.0, () => open())
  }

  private def open(): Unit = {
    val n = Platform.launchArg("n").toIntOption.getOrElse(1000)
    val end = 1790000000000L
    val earlier = ChatPerfDemo.page(n, end)
    var left = n
    val older: () => Task[Vector[ChatEntry]] = () => Task.async[Vector[ChatEntry]] { done =>
      Platform.after(0.1, () => {
        val to = left
        left = math.max(0, to - page)
        done(earlier.slice(left, to))
      })
    }
    val began = Platform.ticks()
    val paragraphs = Platform.launchArg("paragraphs").toIntOption.getOrElse(200)
    val entries: Var[Vector[ChatEntry]] = Var(Vector(
      ChatEntry.message("ask", you, self = true, "Write it all down, please.", Some(end + 1000L)),
      ChatEntry.message("long", agent, self = false, text(paragraphs), Some(end + 2000L))))
    val chat = new ChatView(entries, Some(older))
    chat.size.width := ui.size.width()
    chat.size.height := ui.size.height()
    ui.children += chat
    val list = chat.transcript.list
    var lost = false
    // (the frame it was made in counted: it is the one that was held)
    timed(began, 1200, () => {
      if (list.offset() < list.total - list.size.height() - 1.0) lost = true
      whole(chat)
    }) { (frames, longest, _) =>
      Platform.log("longchat opened " + (Platform.ticks() - began).toInt.toString + " frames " + frames.toString +
        " longest " + tenth(longest))
      val built = whole(chat)
      timed(Platform.ticks(), 20000, () => {
        list.scrollBy(-stride)
        entries().size >= n + 2 && list.offset() <= 0.0
      }) { (frames, longest, over) =>
        Platform.log("longchat older " + (entries().size - 2).toString + " frames " + frames.toString + " longest " +
          tenth(longest) + " over 20 " + over.toString)
        val wrong = List(if (built) "" else "the long message was never whole", if (lost) "the bottom was lost" else "",
          if (entries().size == n + 2) "" else "only " + (entries().size - 2).toString + " earlier entries came",
          if (whole(chat)) "" else "a message is not whole").filter(_.nonEmpty)
        Platform.log(if (wrong.isEmpty) "longchat ok" else "longchat FAILED " + wrong.mkString("; "))
      }
    }
  }

  // `frame` at every frame until it says it is done, or `most` have gone by: then `done` with how many there were, the
  // longest wait for one since `from`, and how many waited more than 20 ms
  private def timed(from: Double, most: Int, frame: () => Boolean)(done: (Int, Double, Int) => Unit): Unit = {
    var last = from
    var frames = 0
    var longest = 0.0
    var over = 0
    def next(): Unit = {
      val now = Platform.ticks()
      longest = math.max(longest, now - last)
      if (now - last > 20.0) over += 1
      last = now
      frames += 1
      if (frame() || frames >= most) done(frames, longest, over) else Platform.nextFrame(() => next())
    }
    Platform.nextFrame(() => next())
  }

  // whether every message drawn in `c` is whole, and there is one
  private def whole(c: Component): Boolean = {
    val all = markdown(c)
    all.nonEmpty && all.forall(_.built)
  }
  private def markdown(c: Component): Vector[MarkdownView] = c match {
    case v: MarkdownView => Vector(v)
    case _ => c.childComponents.flatMap(markdown)
  }

  private def tenth(ms: Double): String = (math.round(ms * 10.0) / 10.0).toString

  /** A message of `n` paragraphs, every fifth followed by a heading, a list, a table or a code block. */
  def text(n: Int): String = (1 to n).map { i =>
    "Paragraph " + i.toString + " of the plan says what **changes** in `Socket.scala`, why it does, and what would " +
      "have to be true for it to be wrong; it goes on for a line or two, as an answer's paragraphs do" +
      (if (i % 3 == 0) ", and this one longer still, with [a link](https://example.com/" + i.toString + ") to where " +
        "it was decided and a few more words after it so that it wraps again." else ".") +
      (if (i % 5 != 0) "" else i / 5 % 4 match {
        case 0 => "\n\n## Part " + (i / 5).toString
        case 1 => "\n\n- a heartbeat every 25 s\n- a backoff up to 30 s, with jitter\n- a note in the changelog"
        case 2 => "\n\n| Run | Drops | Longest gap |\n|---|---|---|\n| before | 14 | 0.1 s |\n| after | 0 | 2.4 s |"
        case _ => "\n\n```scala\ndef delay(attempt: Int): Double = {\n  val d = math.min(max, base * math.pow(2.0, " +
          "attempt))\n  d * (0.8 + Random.nextDouble() * 0.4)\n}\n```"
      })
  }.mkString("\n\n")
}
