package everyui.app

import everyui.capture.Snapshot
import everyui.component.{Container, InputView, TextView}
import everyui.render.Platform
import everyui.store.Store
import everyui.task.Frames
import everyui.theme.Theme
import everyui.{Color, ui}
import reactify.*

/** What the platform gives under the app, looked at as it runs: each a line on the screen and on the console, `[ui]
  * system <name> ok …`, or `[ui] system <name> FAILED …` with what was there instead. `frames`: thirty of them one after
  * another (`Platform.nextFrame`), no faster than the display says it is (`refreshRate`) and no slower than 60 ms each;
  * `order`: a box put between two others, then the three in another order, each drawn over those before it, by the colour
  * a picture of them has (`Snapshot`, `pictureCells`); `later`: work put off (`Platform.offThread`) all done, in its
  * order; `store`: a document found as it was last kept; `stack`: where an exception was thrown, where the platform can
  * say; `rest`: no frame run while nothing moves, where frames are run on demand.
  *
  * `online`, `memory`, `device` and `captions` are said as they are (`[ui] system online true`), the first again each
  * time it changes: turn Wi-Fi off and on. The field at the foot says with each edit whether an input method is composing
  * in it (`[ui] system composing true, 2 letters`): type Japanese or Chinese there, or send `mark` to a build that is
  * driven. */
object SystemDemo {
  private var lines: List[String] = Nil
  private val shown: TextView = new TextView

  private def say(line: String): Unit = {
    lines = lines :+ line
    shown.content @= lines.mkString("\n")
    Platform.log("system " + line)
  }

  private def check(name: String, right: Boolean, was: String): Unit =
    say(name + (if (right) " ok " else " FAILED ") + was)

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    shown.font.size @= 14.0
    shown.color := Theme.text()
    shown.position.left @= 16.0
    shown.position.top @= 72.0
    val field = new InputView
    field.position.left @= 16.0
    field.position.top := ui.size.height() - 56.0
    field.size.width := ui.size.width() - 32.0
    field.size.height @= 32.0
    field.font.size @= 16.0
    field.color := Theme.text()
    field.placeholder @= "Type here"
    field.text.attach(words => Platform.log("system composing " + field.composing.toString + ", " +
      words.length.toString + " letters"))
    ui.children ++= List(shown, field)
    say("online " + Platform.online().toString)
    Platform.online.attach(on => say("online " + on.toString))
    say("memory " + Platform.memoryLevel() + " " + Platform.memoryUsedPct().toString + "% " + Platform.memoryNote())
    say("device " + Platform.deviceProfile().map(f => f._1 + "=" + f._2).mkString(" "))
    say("captions " + Platform.captionStyle().map(s => s.text.toHexAlpha + " on " + s.background.toHexAlpha + " edge " +
      s.edge + " scale " + s.scale.toString).getOrElse("not said"))
    order(() => later(() => stack(() => store(() => frames(() => rest())))))
  }

  private def box(colour: String): Container = {
    val b = new Container
    b.size.width @= 40.0
    b.size.height @= 40.0
    b.backgroundColor @= Color.fromHex(colour)
    b
  }

  private def order(next: () => Unit): Unit = {
    val stage = new Container
    stage.position.left @= 16.0
    stage.position.top @= 16.0
    stage.size.width @= 40.0
    stage.size.height @= 40.0
    val red = box("#e53935")
    val green = box("#43a047")
    val blue = box("#1e88e5")
    stage.children @= Vector(red, green)
    ui.children += stage
    stage.children @= Vector(red, blue, green)
    top(stage, first => {
      stage.children @= Vector(green, blue, red)
      top(stage, second => {
        if (first.isEmpty) say("order not looked at: no picture is taken here")
        else check("order", first == "green" && second == "red", first + " then " + second)
        next()
      })
    })
  }

  // which of the three colours `stage` is drawn in, "" where it cannot be known
  private def top(stage: Container, told: String => Unit): Unit =
    if (!Snapshot.supported) told("")
    else Platform.after(0.3, () => Snapshot.component(stage).map {
      case Some(shot) => Platform.pictureCells(shot.preview, 1, 1, cells => told(named(cells)))
      case None => told("")
    }.start())

  private def named(cells: List[Int]): String =
    if (cells.isEmpty) ""
    else {
      val c = cells.head
      val r = c / 65536 % 256
      val g = c / 256 % 256
      val b = c % 256
      if (r > g && r > b) "red" else if (g > r && g > b) "green" else "blue"
    }

  private def later(next: () => Unit): Unit = {
    var done = ""
    Platform.offThread(() => done = done + "a")
    Platform.offThread(() => done = done + "b")
    Platform.offThread(() => done = done + "c")
    Platform.after(0.5, () => {
      check("later", done == "abc", done)
      next()
    })
  }

  private def fails(): Int = throw new IllegalStateException("thrown by the demo")

  private def stack(next: () => Unit): Unit = {
    val from = try {
      fails()
      ""
    } catch { case t: Throwable => Platform.stackOf(t) }
    if (from.isEmpty) say("stack not said here")
    else {
      check("stack", from.indexOf("thrown by the demo") >= 0, from.split('\n').length.toString + " lines")
      Platform.log("system stack " + from)
    }
    next()
  }

  private def store(next: () => Unit): Unit = {
    Store.put("system", "kept", "before").start()
    Store.put("system", "kept", "after").flatMap(_ => Store.get("system", "kept")).map { found =>
      check("store", found.contains("after"), found.getOrElse("nothing"))
      Store.clear("system").start()
      next()
    }.start()
  }

  private def frames(next: () => Unit): Unit = {
    val from = Platform.ticks()
    var run = 0
    def step(): Unit = {
      run += 1
      if (run < 31) Platform.nextFrame(() => step())
      else {
        // (the first came whenever the display was next ready)
        val each = (Platform.ticks() - from) / 30.0
        val rate = Platform.refreshRate()
        val least = if (rate > 0.0) 1000.0 / rate else 1000.0 / 360.0
        check("frames", each > least * 0.8 && each < 60.0, math.round(each * 1000.0).toString +
          " us each, the display at " + math.round(rate).toString + " Hz")
        next()
      }
    }
    Platform.nextFrame(() => step())
  }

  private def rest(): Unit = if (!Frames.onDemand) say("rest: every frame runs here")
    else Platform.after(1.0, () => {
      val before = Frames.stepped
      Platform.after(2.0, () => {
        val run = Frames.stepped - before
        check("rest", run <= 2, run.toString + " frames in two seconds")
        Platform.log("system done")
      })
    })
}
