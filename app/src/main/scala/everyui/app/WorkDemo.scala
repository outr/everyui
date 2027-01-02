package everyui.app

import everyui.async.Task
import everyui.component.{Container, TextView}
import everyui.error.Errors
import everyui.render.Platform
import everyui.theme.Theme
import everyui.{Color, ui}
import reactify.*

/** Work of some seconds (`WorkPiece`) while a box moves at every frame: on the thread that draws, a frame's turn taken by
  * the whole of it, and then as `Task.off`, logged with the longest time from one frame to the next of each, `[ui] work
  * here 2310 ms, longest gap 2310 ms` and `[ui] work off 2950 ms, longest gap 21 ms`, and `[ui] work ok`, or what was
  * wrong: the result not the same, work done out of its order, an error of work put off not told, a component changed by
  * it not changed. `n=` is how much of it, 400 unless said. Where no thread but the one draws (the web) both are long.
  *
  * The red field at the foot says when it is touched, while the work goes on.
  *
  * `stress=<seconds>`: pieces of it put off one after another, and small ones done at every frame meanwhile, each result
  * held against the first: `[ui] work stress ok 40 off, 3000 here`. */
object WorkDemo {
  private val shown: TextView = new TextView
  private val box: Container = new Container
  private var lines: List[String] = Nil

  private def argument(name: String, otherwise: Int): Int = Platform.launchArg(name).toIntOption.getOrElse(otherwise)

  private def say(line: String): Unit = {
    lines = lines :+ line
    shown.content @= lines.mkString("\n")
    Platform.log("work " + line)
  }

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    shown.font.size @= 14.0
    shown.color := Theme.text()
    shown.position.left @= 16.0
    shown.position.top @= 120.0
    box.position.top @= 60.0
    box.size.width @= 40.0
    box.size.height @= 40.0
    box.backgroundColor @= Color.fromHex("#1e88e5")
    val touched = new Container
    touched.position.top := ui.size.height() - 160.0
    touched.size.width := ui.size.width()
    touched.size.height @= 120.0
    touched.backgroundColor @= Color.fromHex("#e53935")
    touched.event.click.attach(_ => Platform.log("work touched at " + whole(Platform.ticks())))
    ui.children ++= List(shown, box, touched)
    Platform.after(1.0, () => if (argument("stress", 0) > 0) stress(argument("stress", 0)) else compared())
  }

  // the box moved at each frame until `stop`, which is told the longest time between two
  private var moving = false
  private var last = 0.0
  private var longest = 0.0
  private var each: () => Unit = () => ()
  private def move(): Unit = {
    val now = Platform.ticks()
    if (last > 0.0) longest = math.max(longest, now - last)
    last = now
    box.position.left @= 16.0 + (now / 4.0) % 240.0
    each()
    if (moving) Platform.nextFrame(() => move())
  }
  private def start(): Unit = {
    moving = true
    last = 0.0
    longest = 0.0
    Platform.nextFrame(() => move())
  }

  private def whole(d: Double): String = math.round(d).toString

  private def compared(): Unit = {
    val n = argument("n", 400)
    // (what is made once is made before either is timed)
    val first = WorkPiece("first", 10)
    start()
    Platform.after(0.5, () => {
      val from = Platform.ticks()
      val here = WorkPiece("here", n)
      val took = Platform.ticks() - from
      Platform.after(0.5, () => {
        say("here " + whole(took) + " ms, longest gap " + whole(longest) + " ms")
        longest = 0.0
        val begun = Platform.ticks()
        Task.off(WorkPiece("off", n)).map { off =>
          // (told before the frame that was held up, where one was)
          longest = math.max(longest, Platform.ticks() - last)
          say("off " + whole(Platform.ticks() - begun) + " ms, longest gap " + whole(longest) + " ms")
          moving = false
          if (off != here) say("FAILED: " + off + " is not " + here)
          else if (WorkPiece("last", 10) != first) say("FAILED: the last is not as the first")
          else others()
        }.start()
      })
    })
  }

  private def others(): Unit = {
    var order = ""
    var told = ""
    val stop = Errors.onCallbackThrow((where, t) => told = where + " " + t.getMessage)
    Platform.offThread(() => order = order + "a")
    Platform.offThread(() => throw new IllegalStateException("meant"))
    Platform.offThread { () =>
      order = order + "b"
      // (not to be done, and done all the same: what is drawn, changed by work put off)
      box.size.width @= 80.0
      box.backgroundColor @= Color.fromHex("#43a047")
      order = order + (if (box.size.width() == 80.0) "c" else "-")
    }
    Platform.after(1.0, () => {
      stop()
      if (order != "abc") say("FAILED: done as " + order)
      else if (told != "Platform.offThread meant") say("FAILED: told '" + told + "'")
      else say("ok")
    })
  }

  private def stress(seconds: Int): Unit = {
    val n = argument("n", 40)
    val long = WorkPiece("first", n)
    val short = WorkPiece("first", 2)
    val until = Platform.ticks() + seconds.toDouble * 1000.0
    var off = 0
    var here = 0
    var wrong = ""
    each = () => {
      here += 1
      val found = WorkPiece("here", 2)
      if (found != short) wrong = "here " + found
    }
    def again(): Unit = Task.off(WorkPiece("off", n)).map { found =>
      off += 1
      if (found != long) wrong = "off " + found
      if (Platform.ticks() < until && wrong.isEmpty) again()
      else {
        moving = false
        say("stress " + (if (wrong.isEmpty) "ok " else "FAILED " + wrong + " ") + off.toString + " off, " + here.toString +
          " here, longest gap " + whole(longest) + " ms")
      }
    }.start()
    start()
    again()
    again()
  }
}
