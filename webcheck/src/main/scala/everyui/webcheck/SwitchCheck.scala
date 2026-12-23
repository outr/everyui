package everyui.webcheck

import fabric.*
import fabric.io.{JsonFormatter, JsonParser}
import rapid.*

import java.nio.file.{Files, Paths}
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import scala.concurrent.duration.*

/** What a kept workspace switch costs the page's main thread (Voidcraft's request for 0.1.80,
  * everyui-web-switch-layout-cost.md), in a headless, muted Chrome at 1600 by 1000: the switch page
  * (webcheck/switch-page, `SwitchScreen`: 58 conversations with tips over four workspaces, five to eight kept tabs of
  * kept conversations each, an IDE's list of some two hundred files and a Folders tree, both shared and handed each
  * workspace's, the tree hidden in one) shown once each, then switched between by presses of its tiles, everything
  * kept. For each switch after the first visits:
  *
  *  - the main thread's tasks from the press until 1.5 s after it, read from the browser's own trace (`RunTask` on
  *    CrRendererMain): all of them together, and the longest, each as the thread's own time (what it ran, which a
  *    loaded machine stretches less than the clock, but does: so a fixed piece of the same kind of work is timed
  *    before and after the switches, and the budget held at the pace it finds, `quietCalibration`) and as the clock's;
  *  - EveryUI's counters (`everyuiCountersJson`): the reads after a write (each a layout the browser was made to do
  *    there and then), reads, writes, sizes measured, words fitted;
  *  - the style writes that land on elements with no box (hidden under `display: none`, or out of the page), counted
  *    by a MutationObserver in a round of switches of their own, since it reads every box it is told of.
  *
  * Then the pointer resting on a tile while a bar in the main area moves every frame (an agent at work): the
  * `document.elementFromPoint` calls and their time over a switch and the 5 s after it, then over 3 s of the bar alone;
  * and the tiles changing places under the still pointer, which must follow them (`event.pointer.over`).
  *
  * Last, two dozen tabs more in the workspace shown: its strip of tabs, wider than it shows, must scroll with no
  * scrollbar over the tabs (0.1.100: the thumb hid the shown tab's underline), its "▾" there to list them.
  *
  * Each is held to its budget (`budgets`): over one, the pointer not following, a scrollbar over the tabs, or an
  * error on the page fails the check (exit 1). The time is the median of the switches' thread time, so a loaded
  * machine's odd slow switch does not fail it; the counts are each switch's most. `--trace` and `--profile` write the
  * last switch's trace (Chrome's trace format) and CPU profile (`.cpuprofile`).
  *
  *   SwitchCheck <page dir> [--chrome <binary>] [--switches <n>] [--report <file>] [--trace <file>]
  *     [--profile <file>] [--no-budgets]
  */
object SwitchCheck extends RapidApp {
  /** The budgets: the switch's main-thread time (ms, the median of the switches), and in any one switch the reads after
    * a write and the style writes without a box, and the hit tests over 3 s of a still pointer while the page changes
    * away from it. */
  /** The calibration's time (`__calibrate`, ms of the main thread's own) on hero with nothing else running. A
    * thread's own time is stretched by a machine another's build is loading (shared cores and caches, a lower clock):
    * the switch at a load of 40 took 40 to 58 ms where it took 17 quiet, so the main thread's budget is held at the
    * pace the calibration finds, never below the quiet one. 16 ms: at a load of 36 the calibration's median was 24 and
    * 36 ms beside switches of 28 and 37 (its fastest 16), the two in step, and the switches 17 ms quiet. */
  val quietCalibration: Double = 16.0

  val budgets: Map[String, Double] = Map("main thread ms" -> 50.0, "readsAfterAWrite" -> 8.0, "boxless writes" -> 100.0,
    "still hit tests" -> 0.0)

  private val usage = "usage: SwitchCheck <page dir> [--chrome <binary>] [--switches <n>] [--report <file>] " +
    "[--trace <file>] [--profile <file>] [--no-budgets]"

  // the page's own instruments, set before its scripts: elementFromPoint counted and timed, and the census of style
  // writes by whether what they land on has a box (on only while `__census` is; with `__who`, what they were and where)
  private val instruments: String =
    """(function() {
      |  var hit = document.elementFromPoint.bind(document);
      |  window.__hits = 0; window.__hitMs = 0;
      |  document.elementFromPoint = function(x, y) { var t = performance.now(); var r = hit(x, y);
      |    window.__hitMs += performance.now() - t; window.__hits++; return r; };
      |  // a fixed piece of work of the switch's kind (elements made, styled, laid out and read, then gone, and some
      |  // script), timed by the trace as the switches are: what the machine makes of a millisecond of work now
      |  window.__calibrate = function() { var box = document.createElement('div');
      |    box.style.cssText = 'position:absolute;left:-20000px;top:0;width:800px'; document.body.appendChild(box);
      |    var s = 0; for (var r = 0; r < 6; r++) { for (var i = 0; i < 400; i++) { var d = document.createElement('div');
      |      d.textContent = 'row ' + i + ' of ' + r; d.style.cssText = 'display:flex;padding:' + (i % 5) + 'px;width:' +
      |      (200 + i % 300) + 'px'; box.appendChild(d); } s += box.offsetHeight;
      |      for (var j = 0; j < 20000; j++) s += Math.sqrt(j) * (j % 7); box.textContent = ''; }
      |    box.remove(); return s; };
      |  window.__census = null;
      |  var parse = function(s) { var o = {}; (s || '').split(';').forEach(function(d) { var i = d.indexOf(':');
      |    if (i > 0) o[d.slice(0, i).trim()] = d.slice(i + 1).trim(); }); return o; };
      |  var who = function(k, e, m) { var a = e.closest('[aria-label],[role]'), h = e, path = [];
      |    while (h && path.length < 4) { path.push((h.getAttribute('role') || h.tagName) + (h.style.display === 'none' ? '!' : ''));
      |      h = h.parentElement; }
      |    var was = parse(m.oldValue), now = parse(e.getAttribute('style'));
      |    var ks = Object.keys(now).concat(Object.keys(was)).filter(function(p, i, all) { return all.indexOf(p) === i && was[p] !== now[p]; });
      |    var w = k + ' ' + ks.join(',') + ' ' + path.join('<') + ' @' + (a ? (a.getAttribute('role') || '') + ':' +
      |      (a.getAttribute('aria-label') || '').slice(0, 24) : '-');
      |    window.__who[w] = (window.__who[w] || 0) + 1; };
      |  window.__watch = function() {
      |    new MutationObserver(function(ms) { var c = window.__census; if (!c) return;
      |      for (var i = 0; i < ms.length; i++) { var m = ms[i]; if (m.type !== 'attributes' || m.attributeName !== 'style') continue;
      |        var e = m.target, k;
      |        if (!e.isConnected) k = 'gone';
      |        else { var r = e.getBoundingClientRect(); k = (r.width === 0 && r.height === 0) ? 'hidden' : 'boxed'; }
      |        c[k] = (c[k] || 0) + 1;
      |        if (k !== 'boxed' && window.__who) who(k, e, m); } })
      |      .observe(document.body, { subtree: true, attributes: true, attributeFilter: ['style'], attributeOldValue: true });
      |  };
      |})();""".stripMargin

  // each strip of tabs on the page (a `tablist`'s first scrolling element): [1 where its tabs run past it, else 0, the
  // height its scrollbar takes (0: none)]
  private val stripsScript: String =
    """return Array.from(document.querySelectorAll('[role="tablist"]')).map(function(b) {
      |  var s = Array.from(b.querySelectorAll('*')).find(function(e) {
      |    var x = getComputedStyle(e).overflowX; return x === 'auto' || x === 'scroll'; });
      |  return s ? [s.scrollWidth > s.clientWidth + 1 ? 1 : 0, s.offsetHeight - s.clientHeight] : [0, 0];
      |});""".stripMargin

  // each strip of tabs on the page: [its tabs, those saying nothing of aria-selected, those saying "true"] (0.1.105,
  // Voidcraft's ask: a screen reader heard no tab as the one in front)
  private val selectedScript: String =
    """return Array.from(document.querySelectorAll('[role="tablist"]')).map(function(b) {
      |  var t = Array.from(b.querySelectorAll('[role="tab"]'));
      |  return [t.length, t.filter(function(e) { return !e.hasAttribute('aria-selected'); }).length,
      |    t.filter(function(e) { return e.getAttribute('aria-selected') === 'true'; }).length];
      |});""".stripMargin

  override def run(args: List[String]): Task[Unit] = {
    def opt(name: String): Option[String] = args.dropWhile(_ != name).drop(1).headOption
    val chrome = opt("--chrome").getOrElse(DevTools.defaultChrome)
    val switches = opt("--switches").map(_.toInt).getOrElse(12)
    val report = opt("--report").map(Paths.get(_))
    val traceTo = opt("--trace").map(Paths.get(_))
    val profileTo = opt("--profile").map(Paths.get(_))
    val gated = !args.contains("--no-budgets")
    val debug = sys.env.contains("SWITCH_DEBUG")
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString
    DevTools.around(chrome) { browser =>
      val events = new CopyOnWriteArrayList[Json]()
      val traced = new AtomicBoolean(false)
      browser.listen { (method, params) =>
        if (method == "Tracing.dataCollected") params("value").asVector.foreach(events.add)
        else if (method == "Tracing.tracingComplete") traced.set(true)
      }
      def all[A](tasks: List[Task[A]]): Task[List[A]] =
        tasks.foldLeft(Task.pure(List.empty[A]))((acc, t) => acc.flatMap(l => t.map(a => l :+ a)))
      def mouse(kind: String, x: Double, y: Double): Task[Unit] = browser.send("Input.dispatchMouseEvent", obj(
        "type" -> str(kind), "x" -> num(x), "y" -> num(y), "button" -> str(if (kind == "mouseMoved") "none" else "left"),
        "clickCount" -> num(if (kind == "mouseMoved") 0 else 1))).unit
      def tile(w: Int): Task[(Double, Double)] =
        browser.value("return everyuiSwitch.tile(" + w + ")").map(_.asVector.map(_.asDouble)).map(v => (v(0), v(1)))
      // a press of workspace `w`'s tile, the pointer left resting on it
      def press(w: Int): Task[Unit] = for {
        at <- tile(w)
        _ <- mouse("mouseMoved", at._1, at._2)
        _ <- mouse("mousePressed", at._1, at._2)
        _ <- mouse("mouseReleased", at._1, at._2)
        _ <- DevTools.until(browser.value("return everyuiSwitch.current()").map(_.asInt), 10.0)(_ == w)
      } yield ()
      def counters: Task[Json] = browser.value("return JSON.stringify(everyuiCountersJson())").map(j => JsonParser(j.asString))
      def reset: Task[Unit] = browser.value("everyuiCountersReset(); window.__hits = 0; window.__hitMs = 0; return 0").unit
      def hits: Task[Vector[Double]] = browser.value("return [window.__hits, window.__hitMs]").map(_.asVector.map(_.asDouble))
      // the main thread's tasks in the trace, each (the clock's ms, the thread's own ms)
      def tasks(): List[(Double, Double)] = {
        val all = events.toArray.toList.map(_.asInstanceOf[Json])
        val main = all.filter(e => e.get("name").exists(_.asString == "thread_name") &&
          e.get("args").flatMap(_.get("name")).exists(_.asString == "CrRendererMain"))
          .map(e => (e("pid").asLong, e("tid").asLong)).toSet
        all.filter(e => e.get("name").exists(n => n.asString == "RunTask" || n.asString == "ThreadControllerImpl::RunTask") &&
          e.get("ph").exists(_.asString == "X") && main.contains((e("pid").asLong, e("tid").asLong)))
          .map(e => (e.get("dur").map(_.asDouble).getOrElse(0.0) / 1000.0,
            e.get("tdur").orElse(e.get("dur")).map(_.asDouble).getOrElse(0.0) / 1000.0))
      }
      def traceStart: Task[Unit] = Task {
        events.clear()
        traced.set(false)
      }.flatMap(_ => browser.send("Tracing.start", obj("categories" -> str("devtools.timeline,toplevel"),
        "transferMode" -> str("ReportEvents"))).unit)
      def traceEnd: Task[Unit] =
        browser.send("Tracing.end").flatMap(_ => DevTools.until(Task(traced.get()), 20.0)(identity)).unit
      def profileStart: Task[Unit] = if (profileTo.isEmpty) Task.unit else for {
        _ <- browser.send("Profiler.enable")
        _ <- browser.send("Profiler.setSamplingInterval", obj("interval" -> num(100)))
        _ <- browser.send("Profiler.start")
      } yield ()
      def profileEnd: Task[Unit] = profileTo.map(p => browser.send("Profiler.stop")
        .map(r => Files.writeString(p, JsonFormatter.Compact(r("profile")))).unit).getOrElse(Task.unit)
      def timed(w: Int): Task[SwitchSample] = for {
        _ <- Task.sleep(600.millis)
        _ <- reset
        _ <- traceStart
        _ <- profileStart
        _ <- press(w)
        _ <- Task.sleep(1500.millis)
        _ <- traceEnd
        _ <- profileEnd
        _ = traceTo.foreach(p => Files.writeString(p, "[" + events.toArray.map(e => JsonFormatter.Compact(e.asInstanceOf[Json]))
          .mkString(",\n") + "]"))
        c <- counters
        h <- hits
        runs = tasks()
      } yield SwitchSample(runs.map(_._1).sum, runs.map(_._2).sum, runs.map(_._1).maxOption.getOrElse(0.0),
        runs.map(_._2).maxOption.getOrElse(0.0), c("readsAfterAWrite").asInt, c("reads").asInt, c("writes").asInt,
        c("measured").asInt, c("fits").asInt, h(0).toInt, h(1),
        c.get("readsAfterAWriteOf").map(j => JsonFormatter.Compact(j)).getOrElse(""))
      def over(): Task[Vector[Int]] = browser.value("return everyuiSwitch.over()").map(_.asVector.map(_.asInt))
      // the calibration's time, the thread's own, as the trace has it (its longest task: the work itself)
      def calibrated: Task[Double] = for {
        _ <- Task.sleep(300.millis)
        _ <- traceStart
        _ <- browser.value("return window.__calibrate()")
        _ <- Task.sleep(200.millis)
        _ <- traceEnd
        runs = tasks()
      } yield runs.map(_._2).maxOption.getOrElse(0.0)
      for {
        _ <- browser.addScript(instruments)
        _ <- browser.size(1600, 1000)
        _ <- browser.navigate(page)
        _ <- DevTools.until(Task(browser.lines.toArray.exists(_.toString.contains("switch page ready"))), 30.0)(identity)
        _ <- browser.value("window.__watch(); return 0")
        // every workspace shown once, made, then once more, kept
        _ <- all((0 until 8).toList.map(i => press(i % 4).flatMap(_ => Task.sleep(700.millis))))
        before <- all((0 until 5).toList.map(_ => calibrated))
        ones <- all((0 until switches).toList.map(i => timed(i % 4)))
        after <- all((0 until 5).toList.map(_ => calibrated))
        // the pointer at rest on a tile while an agent works in the main area (a bar moved every frame): over a switch
        // and the 5 s after it, and then 3 s of the bar alone
        _ <- browser.value("everyuiSwitch.working(true); return 0")
        _ <- Task.sleep(1000.millis)
        _ <- reset
        _ <- press((ones.size + 1) % 4)
        _ <- Task.sleep(5000.millis)
        moving <- hits
        _ <- reset
        _ <- Task.sleep(3000.millis)
        still <- hits
        // and still the pointer follows what moves under it: the tile it rests on and the next change places, and the
        // other is over (`event.pointer.over`), then back
        _ <- press(0)
        _ <- Task.sleep(300.millis)
        onFirst <- over()
        _ <- browser.value("everyuiSwitch.swapTiles(); return 0")
        swapped <- DevTools.until(over(), 5.0)(_ == Vector(1))
        _ <- browser.value("everyuiSwitch.swapTiles(); return 0")
        back <- DevTools.until(over(), 5.0)(_ == Vector(0))
        _ <- browser.value("everyuiSwitch.working(false); return 0")
        follows = onFirst == Vector(0) && swapped == Vector(1) && back == Vector(0)
        // the census, a round of its own: style writes by whether they land on a box
        census <- all((0 until 8).toList.map { i =>
          for {
            _ <- Task.sleep(600.millis)
            _ <- browser.value("window.__census = {}; " + (if (debug) "window.__who = window.__who || {}; " else "") +
              "return 0")
            _ <- press(i % 4)
            _ <- Task.sleep(1000.millis)
            c <- browser.value("var c = window.__census; window.__census = null; " +
              "return [c.hidden || 0, c.gone || 0, c.boxed || 0]")
          } yield c.asVector.map(_.asInt)
        })
        _ <- if (!debug) Task.unit else browser.value("return JSON.stringify(Object.entries(window.__who || {})" +
          ".sort(function(a, b) { return b[1] - a[1]; }).slice(0, 30))").map(j => println("[who] " + j.asString))
        // last, a strip of more tabs than it shows: it scrolls with no scrollbar over its tabs (the shown one's
        // underline under the thumb, Voidcraft's ask for 0.1.100), and its "▾" is there
        _ <- browser.value("everyuiSwitch.manyTabs(); return 0")
        strips <- DevTools.until(browser.value(stripsScript).map(_.asVector.map(_.asVector.map(_.asDouble))), 10.0)(
          _.exists(s => s(0) > 0.0))
        lists <- browser.value("return document.querySelectorAll('[aria-label=\"Show all tabs\"]').length").map(_.asInt)
        barless = strips.nonEmpty && strips.exists(_(0) > 0.0) && strips.forall(_(1) == 0.0)
        // every tab of every strip says whether it is the one shown, one of each strip's saying it is
        said <- browser.value(selectedScript).map(_.asVector.map(_.asVector.map(_.asInt)))
        tabsSaid = said.exists(_(0) > 0) && said.forall(s => s(0) == 0 || (s(1) == 0 && s(2) == 1))
        errors = browser.lines.toArray.map(_.toString).filter(l => l.toLowerCase.contains("uncaught") || l.contains("ERROR"))
      } yield {
        def median(xs: Seq[Double]): Double = { val s = xs.sorted; s(s.size / 2) }
        def r(d: Double): String = (math.round(d * 10.0) / 10.0).toString
        def each(xs: Seq[Double]): String = xs.map(r).mkString(", ")
        val boxless = census.map(c => c(0) + c(1))
        val calibration = median(before ++ after)
        // (how much slower than on a quiet machine a millisecond of the page's work runs now: never taken as faster)
        val pace = math.max(1.0, calibration / quietCalibration)
        val lines = List(
          "switches " + ones.size,
          "calibration ms, the thread's own time of a fixed piece of the page's kind of work: median " + r(calibration) +
            " (" + each(before ++ after) + "), quiet " + r(quietCalibration) + ": the machine at " + r(pace) +
            " times its quiet pace, the main thread's budget " + r(budgets("main thread ms") * pace) + " ms",
          "main thread ms, the thread's own time of all tasks from the press to 1.5 s after: median " +
            r(median(ones.map(_.cpu))) + " (" + each(ones.map(_.cpu)) + ")",
          "main thread ms by the clock: median " + r(median(ones.map(_.wall))) + " (" + each(ones.map(_.wall)) + ")",
          "longest task ms, the thread's own time: median " + r(median(ones.map(_.longestCpu))) + " (" +
            each(ones.map(_.longestCpu)) + "); by the clock: median " + r(median(ones.map(_.longestWall))) + " (" +
            each(ones.map(_.longestWall)) + ")",
          "readsAfterAWrite: max " + ones.map(_.forced).max + " (" + ones.map(_.forced).mkString(", ") + ")",
          "reads: max " + ones.map(_.reads).max + ", writes: max " + ones.map(_.writes).max + ", measured: max " +
            ones.map(_.measured).max + ", fits: max " + ones.map(_.fits).max,
          "readsAfterAWriteOf (last): " + ones.last.forcedOf,
          "hit tests in a switch's 1.5 s (nothing else moving): max " + ones.map(_.hits).max + ", ms max " +
            r(ones.map(_.hitMs).max),
          "hit tests over a switch and the 5 s after it, a bar moving away from the pointer: " + moving(0).toInt + " (" +
            r(moving(1)) + " ms)",
          "hit tests over 3 s of the bar alone, the pointer still: " + still(0).toInt + " (" + r(still(1)) + " ms)",
          "a still pointer follows tiles moved under it: " + follows + " (over " + onFirst.mkString("+") + ", swapped " +
            swapped.mkString("+") + ", back " + back.mkString("+") + ")",
          "boxless style writes: max " + boxless.max + " (hidden+gone: " + census.map(c => c(0).toString + "+" + c(1))
            .mkString(", ") + "); boxed: " + census.map(_(2)).mkString(", "),
          "strips of tabs, [overflowing, scrollbar height]: " + strips.map(_.map(_.toInt).mkString("/")).mkString(", ") +
            "; no scrollbar over an overflowing strip: " + barless + "; \"Show all tabs\" buttons: " + lists,
          "tabs saying aria-selected, [tabs, saying nothing, true] per strip: " + said.map(_.mkString("/")).mkString(", ") +
            "; every tab says it, one shown in each strip: " + tabsSaid)
        if (args.contains("--console")) browser.lines.toArray.foreach(l => println("[console] " + l))
        lines.foreach(l => println("[switch] " + l))
        report.foreach(p => Files.writeString(p, lines.mkString("\n") + "\n"))
        val measured = Map("main thread ms" -> median(ones.map(_.cpu)), "readsAfterAWrite" -> ones.map(_.forced).max.toDouble,
          "boxless writes" -> boxless.max.toDouble, "still hit tests" -> still(0))
        // (the main thread's time held to its budget at the machine's pace: `quietCalibration`)
        val held = budgets.map { case (k, b) => k -> (if (k == "main thread ms") b * pace else b) }
        val overBudget = held.toList.sortBy(_._1).filter { case (k, b) => measured(k) > b }
        overBudget.foreach { case (k, b) => println("[switch] OVER " + k + ": " + r(measured(k)) + " > " + r(b)) }
        if (!follows) println("[switch] the still pointer did not follow the tiles moved under it")
        if (!barless) println("[switch] a strip of tabs that overflows draws a scrollbar, or none overflowed")
        if (!tabsSaid) println("[switch] a tab says nothing of aria-selected, or a strip has not exactly one selected")
        if (errors.nonEmpty) println("[switch] errors: " + errors.mkString("; "))
        if (gated && (overBudget.nonEmpty || errors.nonEmpty || !follows || !barless || !tabsSaid)) {
          println("[switch] FAILED")
          sys.exit(1)
        }
        println("[switch] " + (if (gated) "all within budget" else "measured"))
      }
    }
  }
}
