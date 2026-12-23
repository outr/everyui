package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths

/** A time picker's wheels in a real (headless, muted) Chrome, by the protocol's own touches and mouse, on the call
  * page's `?case=wheel` (`sbt callPage/callBundle`): in a page that scrolls, and in a dialog over it whose body does. A
  * slow drag moves the values with the finger and settles on the nearest; a flick spins on and lands on a value; a tap
  * chooses the value tapped, and one that stops a spin does not; a mouse drags and clicks the same; and the mouse's
  * wheel turns a value a notch, morning and afternoon too, the browser's own scroll kept away each time. Through all of
  * it neither the page nor the dialog scrolls and the browser takes no touch for a pan of its own (pointercancel), and
  * then the same finger and the same wheel beside the picker do scroll what it is in. Exits 1 where a check fails.
  *
  *   TimeWheelCheck <page dir> [--chrome <binary>]
  */
object TimeWheelCheck extends RapidApp {
  private val usage = "usage: TimeWheelCheck <page dir> [--chrome <binary>]"
  private val hours = 0
  private val minutes = 1
  private val period = 2

  // what the page hears, kept on its window: the pointer's events and where each was, the touches the browser took, and
  // the wheel's turns with whether each was kept from it (heard last, once the wheel under it has had it). And the boxes
  // the browser scrolls, each put a little way down so that it can go either way
  private val watch = "window.check = { heard: [], cancels: 0, turns: 0, kept: 0 }; var c = window.check; " +
    "['pointerdown', 'pointermove', 'pointerup'].forEach(function (k) { window.addEventListener(k, function (e) { " +
    "c.heard.push(k + ' ' + Math.round(e.clientX) + ' ' + Math.round(e.clientY)); }, true); }); " +
    "window.addEventListener('pointercancel', function () { c.cancels += 1; }, true); " +
    "window.addEventListener('wheel', function (e) { c.turns += 1; if (e.defaultPrevented) c.kept += 1; }); " +
    "c.boxes = Array.from(document.querySelectorAll('*')).filter(function (e) { " +
    "return /(auto|scroll)/.test(getComputedStyle(e).overflowY) && e.scrollHeight > e.clientHeight + 1; }); " +
    "c.boxes.forEach(function (b) { b.scrollTop = 30; }); return c.boxes.length;"
  // the wheels, as a screen reader finds them, in the order they are shown
  private val wheels = "Array.from(document.querySelectorAll('[role=spinbutton]')).sort(function (a, b) { " +
    "return a.getBoundingClientRect().left - b.getBoundingClientRect().left; })"

  // a wheel's middle and how high one of its values is, in the page's pixels
  private case class Place(x: Double, y: Double, row: Double)
  // the value it is at, how far it is turned past it (in rows), and whether it spins
  private case class Now(at: Int, turned: Double, spinning: Boolean) {
    def rested: Boolean = !spinning && turned == 0.0
  }

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[time wheel] ok " else "[time wheel] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def ready: Int = b.lines.toArray.count(_.toString.contains("wheel page ready"))
      def all(tasks: List[Task[Unit]]): Task[Unit] = tasks.foldLeft(Task.unit)((a, t) => a.flatMap(_ => t))
      def numbers(body: String): Task[List[Double]] = b.value(body).map(_.asVector.map(_.asDouble).toList)
      def place(i: Int): Task[Place] = numbers("var r = " + wheels + "[" + i + "].getBoundingClientRect(); " +
        "return [r.left + r.width / 2, r.top + r.height / 2, r.height / 3];").map(v => Place(v(0), v(1), v(2)))
      def now(i: Int): Task[Now] = numbers("return window.wheelState(" + i + ");")
        .map(v => Now(v(0).toInt, v(1), v(2) > 0.0))
      def rested(i: Int): Task[Now] = DevTools.until(now(i), 20.0)(_.rested)
      def scrolls: Task[List[Double]] = numbers("return window.check.boxes.map(function (b) { return b.scrollTop; });")
      // read again until it is still: a turn beside the wheels glides on
      def settled: Task[List[Double]] = {
        var was = List.empty[Double]
        var same = 0
        DevTools.until(scrolls, 10.0) { s =>
          same = if (s == was) same + 1 else 0
          was = s
          same >= 5
        }
      }
      def cancels: Task[Int] = b.value("return window.check.cancels;").map(_.asInt)
      def pace(p: Double): Task[Unit] = b.eval("window.wheelPace(" + p + "); return 1;").unit

      // the finger's clock, moved on by hand with each thing it does
      var clock = 100000.0
      def later(ms: Double): Task[Unit] = Task { clock += ms }
        .flatMap(_ => b.eval("window.wheelClock(" + clock + "); return 1;")).unit
      // waited for until the page has heard it, as the browser hands a move on with its next frame
      def heard(kind: String, x: Double, y: Double): Task[Unit] =
        DevTools.until(b.value("var h = window.check.heard, i = h.indexOf('" + kind + " " + math.round(x) + " " +
          math.round(y) + "'); if (i >= 0) h.length = 0; return i >= 0;").map(_.asBoolean), 10.0)(identity).unit
      def touch(kind: String, points: Json*): Task[Unit] =
        b.send("Input.dispatchTouchEvent", obj("type" -> str(kind), "touchPoints" -> Arr(points.toVector))).unit
      def finger(x: Double, y: Double): Json = obj("x" -> num(x), "y" -> num(y), "id" -> num(0))
      def mouse(kind: String, x: Double, y: Double, held: Boolean): Task[Unit] = b.send("Input.dispatchMouseEvent",
        obj("type" -> str(kind), "x" -> num(x), "y" -> num(y), "button" -> str("left"),
          "buttons" -> num(if (held) 1 else 0), "clickCount" -> num(1))).unit
      // put down, moved to and lifted at whole pixels, `after` ms of the clock since the last
      def down(x: Double, y: Double, byMouse: Boolean = false): Task[Unit] = later(1000.0)
        .flatMap(_ => if (byMouse) mouse("mousePressed", x, y, held = true) else touch("touchStart", finger(x, y)))
        .flatMap(_ => heard("pointerdown", x, y))
      def move(x: Double, y: Double, byMouse: Boolean = false): Task[Unit] = later(16.0)
        .flatMap(_ => if (byMouse) mouse("mouseMoved", x, y, held = true) else touch("touchMove", finger(x, y)))
        .flatMap(_ => heard("pointermove", x, y))
      def up(x: Double, y: Double, after: Double, byMouse: Boolean = false): Task[Unit] = later(after)
        .flatMap(_ => if (byMouse) mouse("mouseReleased", x, y, held = false) else touch("touchEnd"))
        .flatMap(_ => heard("pointerup", x, y))
      // the mouse's wheel turned a notch down at `x`, `y`, and heard: how many turns have been, and how many were kept
      def notch(x: Double, y: Double): Task[(Int, Int)] = for {
        before <- numbers("return [window.check.turns, window.check.kept];")
        _ <- b.send("Input.dispatchMouseEvent", obj("type" -> str("mouseWheel"), "x" -> num(x), "y" -> num(y),
          "deltaX" -> num(0), "deltaY" -> num(100)))
        after <- DevTools.until(numbers("return [window.check.turns, window.check.kept];"), 10.0)(_.head > before.head)
      } yield ((after.head - before.head).toInt, (after(1) - before(1)).toInt)
      // `test`, told on the way whether anything scrolled meanwhile or the browser took a touch
      def still(what: String)(test: Task[Unit]): Task[Unit] = for {
        before <- scrolls
        taken <- cancels
        _ <- test
        after <- scrolls
        takenAfter <- cancels
      } yield check(what + ": nothing scrolled (" + after.mkString(", ") + "), and no touch taken by the browser",
        before == after && takenAfter == taken)

      // a slow drag of the minutes, up by a value's height and a little in two moves, held before it is lifted
      def drag(where: String, byMouse: Boolean): Task[Unit] = {
        val by = where + (if (byMouse) ", under a mouse" else ", under a finger")
        still(by)(for {
          p <- place(minutes)
          x = math.round(p.x).toDouble
          y = math.round(p.y).toDouble
          start <- now(minutes)
          _ <- down(x, y, byMouse)
          one = math.round(p.row * 0.4).toDouble
          _ <- move(x, y - one, byMouse)
          part <- now(minutes)
          two = math.round(p.row * 1.3).toDouble
          _ <- move(x, y - two, byMouse)
          on <- now(minutes)
          _ <- up(x, y - two, 200.0, byMouse)
          end <- rested(minutes)
        } yield {
          check(by + ", the values move with it (" + part.turned + " of a value on)",
            part.at == start.at && math.abs(part.turned - one / p.row) < 0.03)
          check(by + ", the next is chosen as it comes to the middle (" + on.at + ", " + on.turned + " on)",
            on.at == (start.at + 1) % 12 && math.abs(on.turned - (two / p.row - 1.0)) < 0.03)
          check(by + ", let go it settles on the nearest (" + end.at + ")", end.rested && end.at == on.at)
        })
      }
      // two values' height in four quick moves, let go at once; how it was as it was let go
      def flick: Task[Now] = for {
        p <- place(minutes)
        x = math.round(p.x).toDouble
        y = math.round(p.y).toDouble
        _ <- down(x, y)
        _ <- all((1 to 4).toList.map(i => move(x, math.round(y - p.row * i / 2.0).toDouble)))
        held <- now(minutes)
        _ <- up(x, math.round(y - p.row * 2.0).toDouble, 0.0)
      } yield held

      def picker(where: String, query: String): Task[Unit] = {
        val before = ready
        for {
          _ <- b.navigate(page + "?case=wheel" + query)
          _ <- DevTools.until(Task(ready), 30.0)(_ > before)
          _ <- DevTools.until(b.value("return " + wheels + ".length;").map(_.asInt), 10.0)(_ == 3)
          // (laid out: the boxes that scroll are as long as what they hold)
          boxes <- DevTools.until(b.value(watch).map(_.asInt), 10.0)(_ >= (if (query.isEmpty) 1 else 2))
          _ = check(where + ", what scrolls was found (" + boxes + ")", boxes >= (if (query.isEmpty) 1 else 2))
          _ <- drag(where, byMouse = false)
          // (again, its words cut to it since the first press)
          _ <- drag(where, byMouse = false)
          _ <- still(where + ", a flick")(for {
            held <- flick
            end <- rested(minutes)
          } yield check(where + ", a flick spins it on from " + held.at + " to land on " + end.at,
            end.rested && end.at != held.at))
          _ <- still(where + ", a tap")(for {
            p <- place(minutes)
            start <- now(minutes)
            x = math.round(p.x).toDouble
            y = math.round(p.y + p.row).toDouble
            _ <- down(x, y)
            _ <- up(x, y, 60.0)
            end <- rested(minutes)
          } yield check(where + ", a tap chooses the value under it (" + start.at + " to " + end.at + ")",
            end.rested && end.at == (start.at + 1) % 12))
          _ <- still(where + ", a tap on a spinning wheel")(for {
            p <- place(minutes)
            // (so slow that it still spins however late the tap comes)
            _ <- pace(1000.0)
            _ <- flick
            spun <- now(minutes)
            x = math.round(p.x).toDouble
            y = math.round(p.y + p.row).toDouble
            _ <- down(x, y)
            stopped <- now(minutes)
            _ <- pace(1.0)
            _ <- up(x, y, 60.0)
            end <- rested(minutes)
          } yield {
            check(where + ", a press stops a spinning wheel", spun.spinning && !stopped.spinning)
            check(where + ", and its tap chooses only the nearest (" + stopped.at + " to " + end.at + ")",
              end.rested && end.at == stopped.at)
          })
          _ <- drag(where, byMouse = true)
          _ <- still(where + ", a click")(for {
            p <- place(minutes)
            start <- now(minutes)
            x = math.round(p.x).toDouble
            y = math.round(p.y - p.row).toDouble
            _ <- down(x, y, byMouse = true)
            _ <- up(x, y, 60.0, byMouse = true)
            end <- rested(minutes)
          } yield check(where + ", a click chooses the value under it (" + start.at + " to " + end.at + ")",
            end.rested && end.at == (start.at + 11) % 12))
          _ <- still(where + ", the mouse's wheel")(all(List(hours, minutes, period, period, period).map(i => for {
            p <- place(i)
            start <- now(i)
            (turns, kept) <- notch(p.x, p.y)
            end <- now(i)
          } yield check(where + ", a notch over " + List("the hours", "the minutes", "morning and afternoon")(i) +
            " turns it (" + start.at + " to " + end.at + ") and is kept from the browser (" + kept + " of " + turns + ")",
            end.at == (start.at + 1) % (if (i == period) 2 else 12) && turns > 0 && kept == turns))))
          // and beside the picker, where both do scroll
          p <- place(period)
          x = math.round(p.x + 100.0).toDouble
          y = math.round(p.y).toDouble
          before <- scrolls
          (turns, kept) <- notch(x, y)
          turned <- DevTools.until(scrolls, 10.0)(_ != before)
          _ = check(where + ", a notch beside the wheels scrolls (" + turned.mkString(", ") + ")",
            turned != before && turns > 0 && kept == 0)
          rest <- settled
          taken <- cancels
          // (not waited for as the page hears them: the browser takes the drag, and the page hears no more of it)
          _ <- touch("touchStart", finger(x, y))
          _ <- all((1 to 6).toList.map(i => touch("touchMove", finger(x, y - i * 15.0))))
          dragged <- DevTools.until(scrolls, 10.0)(_ != rest)
          _ <- touch("touchEnd")
          pans <- cancels
        } yield check(where + ", a finger beside the wheels scrolls (" + dragged.mkString(", ") + ")",
          dragged != rest && pans > taken)
      }

      for {
        _ <- b.size(900, 600)
        _ <- b.call("Emulation.setTouchEmulationEnabled", obj("enabled" -> bool(true), "maxTouchPoints" -> num(5)))
        _ <- picker("in a page", "")
        _ <- picker("in a dialog", "&dialog=1")
      } yield {
        val errors = b.lines.toArray.map(_.toString).filter(l => l.toLowerCase.contains("uncaught") || l.contains("ERROR"))
        check("no error left uncaught" + errors.headOption.map(": " + _).getOrElse(""), errors.isEmpty)
        println(if (failed.isEmpty) "[time wheel] all passed" else "[time wheel] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
