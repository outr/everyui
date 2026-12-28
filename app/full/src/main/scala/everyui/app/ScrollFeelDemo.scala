package everyui.app

import everyui.Color
import everyui.async.Task
import everyui.chat.*
import everyui.component.{Component, Container}
import everyui.render.Platform
import everyui.theme.{Palette, Theme}
import everyui.ui
import reactify.*

/** How a long conversation feels as it is scrolled up by a wheel: `n` entries (3000 unless given) of every kind a
  * coding agent's conversation has (`ChatPerfDemo.page`), every twentieth a long answer (code, tables and lists), every seventh a card whose height comes 200 ms after it is
  * made (a picture whose size comes late), of which the newest `page` (100 unless given) are there at first and the
  * rest come a page at a time, `late` milliseconds (300 unless given) after they are asked for. The wheel is whatever
  * turns it: a person, or a walk on Qt (`spin`).
  *
  * It logs `feel up` once the newest entries are drawn, and once the wheel has been still for 0.6 s after turning, a
  * line for that run of it, `feel run <k> frames <n> ... asked <px> moved <px> jumps <n> ...` (see `Watch.said`), so
  * that each spin of a walk is a line of its own.
  * With `trace=1` each frame of a run is a line too.
  *
  * What each frame is judged by: the wheel asked for so many pixels since the frame before (as the list heard it), and
  * the row that was under the middle of the view moved by so many; the difference is a jump, unless the list was at an
  * end. The scroll bar's handle is judged by how far it went the wrong way (down, as the rows are scrolled up). */
object ScrollFeelDemo {
  /** The CPU time the drawing thread has had so far, in milliseconds, where the program can say (the Qt example, on
    * Linux): a frame's own cost, whatever else the machine is busy with. */
  var worked: () => Double = () => 0.0

  private case class Frame(ms: Double, cpu: Double, asked: Double, moved: Double, handed: Int, handle: Double, atTop: Boolean,
                           count: Int)

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    ui.backgroundColor := Theme.background()
    val n = Platform.launchArg("n").toIntOption.getOrElse(3000)
    val page = Platform.launchArg("page").toIntOption.getOrElse(100)
    val late = Platform.launchArg("late").toDoubleOption.getOrElse(300.0) / 1000.0
    val all0 = ChatPerfDemo.page(n, 1790000000000L)
    val all = all0.zipWithIndex.map { case (e, i) =>
      if (i % 7 == 3) card(i) else if (i % 20 == 13) long(i, all0) else e }
    var from = math.max(0, n - page)
    val entries = Var(all.drop(from))
    val older = () => Task.async[Vector[ChatEntry]] { done =>
      Platform.after(late, () => {
        val until = from
        from = math.max(0, from - page)
        done(all.slice(from, until))
      })
    }
    val chat = new ChatView(entries, Some(older))
    chat.size.width := ui.size.width()
    chat.size.height := ui.size.height()
    ui.children += chat
    new Watch(chat).start()
  }

  // a long answer: five of the conversation's own one after another, their code and tables with them
  private def long(i: Int, of: Vector[ChatEntry]): ChatEntry = {
    val words = of.collect { case m: ChatEntry.Message if !m.self => m.text() }
    ChatEntry.message("long" + i.toString, Participant("agent-coder", "Coder"), self = false,
      (0 until 5).map(k => words((i + k) % words.length)).mkString("\n\n"), of(i).time)
  }

  private def card(i: Int): ChatEntry = ChatEntry.custom("card" + i.toString, () => new Container {
    size.width @= 320.0
    size.height @= 40.0
    radius @= 8.0
    backgroundColor @= Color.fromHSB((i % 10) / 10.0, 0.4, 0.7)
    Platform.after(0.2, () => size.height @= 240.0)
  })

  private class Watch(chat: ChatView) {
    private val list = chat.transcript.list
    private val trace = Platform.launchArg("trace") == "1"
    // what the wheel asked for since the last frame, and when it last did
    private var asked = 0.0
    private var turnedAt = -1.0
    private var frames = Vector.empty[Frame]
    private var runs = 0
    // as the frame before left it: when, the row under the middle, where it was, the rows and what each showed
    private var last = 0.0
    private var lastWorked = 0.0
    private var row: Option[(String, Double)] = None
    private var shown = Set.empty[String]
    private var handle = 0.0
    private var ready = 0

    def start(): Unit = {
      // (before the list's own hearing of it: attached after, but added up only as the frame is read)
      list.event.pointer.wheel.attach { e =>
        asked += e.y * list.wheelSped(e)
        turnedAt = Platform.ticks()
      }
      Platform.nextFrame(() => frame())
    }

    private def top(key: String): Option[Double] = {
      val i = list.indexOf(key)
      if (i < 0) None else list.rowAt(i).filter(_.visible()).map(_.position.top())
    }

    private def frame(): Unit = {
      val now = Platform.ticks()
      val spent = worked()
      val moved = row.flatMap { case (key, was) => top(key).map(at => was - at) }
      val here = list.rows.filter(_.visible()).flatMap(_.item()).map(list.keyOf).toSet
      val height = list.size.height()
      val all = list.total
      val along = if (all <= height) 0.0 else list.offset() / (all - height) *
        (height - math.max(24.0, height * height / math.max(1.0, all)))
      val atTop = list.offset() <= 0.0
      if (turnedAt >= 0.0) {
        val f = Frame(now - last, spent - lastWorked, asked, moved.getOrElse(Double.NaN), (here -- shown).size, along - handle, atTop,
          list.count)
        frames = frames :+ f
        if (trace) Platform.log("feel frame " + tenth(f.ms) + " cpu " + tenth(f.cpu) + " asked " + tenth(f.asked) + " moved " + tenth(f.moved) +
          " handed " + f.handed.toString + " handle " + tenth(f.handle) + " count " + f.count.toString +
          (if (atTop) " top" else ""))
        if (now - turnedAt > 600.0) {
          runs += 1
          Platform.log("feel run " + runs.toString + " " + said(frames))
          frames = Vector.empty
          turnedAt = -1.0
        }
      }
      else if (ready >= 0) {
        ready += 1
        if (ready == 60) {
          ready = -1
          Platform.log("feel up")
        }
      }
      asked = 0.0
      last = now
      // (what this reading of the rows costs left out)
      lastWorked = worked()
      shown = here
      handle = along
      // the row under the middle of the view, to be found again next frame
      row = if (list.count == 0) None else {
        val key = list.keyAt(list.indexAt(list.offset() + height / 2.0))
        top(key).map(at => (key, at))
      }
      Platform.nextFrame(() => frame())
    }

    private def said(f: Vector[Frame]): String = {
      val waits = f.map(_.ms).sorted
      val work = f.map(_.cpu).sorted
      def at(v: Vector[Double], p: Double): String =
        if (v.isEmpty) "0" else tenth(v(math.min(v.length - 1, (p * v.length).toInt)))
      // (a frame at the top moves less than it was asked, and one whose row was put away says nothing)
      val judged = f.filter(x => !x.moved.isNaN && !x.atTop)
      val off = judged.map(x => math.abs(x.moved - x.asked)).sorted
      // how unevenly it moved: the change from one frame's distance to the next's, against the mean distance
      val going = judged.filter(_.asked != 0.0).map(x => math.abs(x.moved))
      val mean = if (going.isEmpty) 0.0 else going.sum / going.length
      val uneven = if (going.length < 2 || mean == 0.0) 0.0 else
        going.sliding(2).map(p => math.abs(p(1) - p(0))).sum / (going.length - 1) / mean
      "frames " + f.length.toString + " p50 " + at(waits, 0.5) + " p95 " + at(waits, 0.95) + " p99 " + at(waits, 0.99) +
        " longest " + at(waits, 1.0) + " over20 " + waits.count(_ > 20.0).toString + " over40 " +
        waits.count(_ > 40.0).toString + " cpu p50 " + at(work, 0.5) + " p95 " + at(work, 0.95) + " p99 " +
        at(work, 0.99) + " most " + at(work, 1.0) + " over8 " + work.count(_ > 8.0).toString + " sum " +
        tenth(work.sum) + " asked " + tenth(f.map(_.asked).sum) + " moved " +
        tenth(judged.map(_.moved).sum) + " jumps " + off.count(_ > 1.0).toString + " worst " + at(off, 1.0) +
        " uneven " + tenth(uneven * 100.0) + "% handed " + f.map(_.handed).sum.toString + " most " +
        (if (f.isEmpty) 0 else f.map(_.handed).max).toString + " lost " + f.count(_.moved.isNaN).toString +
        " attop " + f.count(_.atTop).toString + " pages " +
        f.map(_.count).distinct.length.toString + " handleback " +
        tenth(f.map(x => math.max(0.0, x.handle)).sum)
    }

    private def tenth(v: Double): String = if (v.isNaN) "-" else (math.round(v * 10.0) / 10.0).toString
  }
}
