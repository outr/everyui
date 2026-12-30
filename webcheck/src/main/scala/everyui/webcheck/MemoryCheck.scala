package everyui.webcheck

import everyui.memory.{MemoryRow, MemoryTable}
import fabric.*
import rapid.*
import robobrowser.{BrowserConfig, RoboBrowser, RoboBrowserConfig, TabSelector}

import java.nio.file.{Files, Path, Paths}

/** The web's memory check: each case of the memory page (memory/web, `MemoryPage`) in a headless Chrome, measured over
  * the DevTools protocol, against the baseline. For each case, on a page of its own: the case's rig is put on the
  * screen and given a step of its units, and the page is let settle (its clips playing) and read: the JavaScript heap
  * used, and Blink's, where the DOM's nodes and styles live (`Runtime.getHeapUsage`), each the least of `collections`
  * or more readings taken straight after a collection (`HeapProfiler.collectGarbage`); the DOM nodes and event
  * listeners (`Performance.getMetrics`); the live components (`Component.liveNow`). Then another step, read again, and
  * the rig taken apart, read once more. A unit costs the difference between the two steps over the step, so what the
  * first of them set up once is left out; "components left" is what taking the rig apart did not let go, per unit, and
  * "theme reactions left" the same of the reactions held by the theme's and the language's values (`ThemeReactions`):
  * a view dropped undisposed and still bound to one, which holds it and all it held for as long as the page is open.
  * Where the case shows a clock (`MemoryRig.tick`), it is moved on `ticks` seconds before the rig is taken apart, each
  * let draw, and the DOM nodes the page made meanwhile counted, per unit and second ("nodes made per tick"; a
  * MutationObserver's added nodes, with what each holds): a line whose time moves on writes its words in place, and
  * makes nothing. So are its role and ARIA attributes written meanwhile ("aria writes per tick"): a name that followed
  * the clock would be written each second, and a screen reader on it could say it again each time, where its time
  * belongs in its description, which is words in place.
  *
  * Each case taken apart must hold no player (`everyuiMemory.media()`: the page's elements with a source, hls.js's
  * players, `MediaSupport.held`): one that does fails the check, whatever its numbers.
  *
  * The table is written to `out`, and each measure held to the baseline's with a tenth's margin (`margin`, and a heap's
  * noise, `slack`): one over fails the check. With `--update` the table becomes the baseline instead.
  *
  *   MemoryCheck <page dir> <baseline.md> <out.md> [--update] [--only=<case name>]
  */
object MemoryCheck extends RapidApp {
  private val columns = Vector("JS heap bytes", "DOM heap bytes", "DOM nodes", "listeners", "components",
    "components left", "nodes made per tick", "aria writes per tick", "theme reactions left")
  /** How far over its baseline each measure may go: a tenth. Blink's heap had a quarter while it moved by up to a
    * quarter from run to run, which was a transcript's hidden spinner turning (`RenderNode.setMotion`) and its clock
    * (`collections`); read as it is now, it moves by a few bytes in ten runs. */
  def margin(column: String): Double = 0.1

  /** How many seconds a case's clock is moved on (`MemoryRig.tick`) while the nodes the page makes are counted. */
  val ticks: Int = 10

  /** How many times at least each reading collects the garbage and reads the heaps, the least of them kept. A heap read
    * straight after a collection is what is live, but for what the page allocated between the two: a transcript's
    * clock, which moves on every second, now and then lands there, and what it allocated (some 25 KB of JavaScript and
    * 400 KB of Blink's heap in a transcript of 400 messages) is read with the heap until the next collection. One
    * reading in ten or so was caught that way; the least of four is caught only where all four are. A playing clip
    * keeps the page busy throughout: its player allocates in Blink's heap as it plays, up to some 350 KB with 8 clips
    * between a collection and the read after it, and on a loaded machine all four were caught now and then (2 runs in
    * 20 of the VideoView case read 80,674 and 94,340 bytes a clip where its least is 58,910). So Blink's heap is read
    * again, up to `most` collections in all, until its least has been read twice (`steady`). The JavaScript heap is
    * not held so: its first reading after a step is often a few KB under the rest, and never read again. */
  val collections: Int = 4

  /** The most collections a reading takes, waiting for the least of Blink's heap to be read twice. */
  val most: Int = 24

  /** How near two readings of Blink's heap are to be the same: what is live reads the same within some hundreds of
    * bytes. */
  val steady: Double = 1024.0

  /** What a measure may move by with nothing changed: a heap read after collecting moves by some tens of kilobytes over
    * a step, which is less per unit the more units a step has; a count does not move. */
  def slack(steps: Map[String, Int])(name: String, column: String): Double =
    if (column.endsWith("bytes")) 65536.0 / steps.getOrElse(name, 1) else 0.01

  // the cases that left a player held once taken apart (everyuiMemory.media): each fails the check
  private var holding = List.empty[String]

  override def run(args: List[String]): Task[Unit] = {
    val page = Paths.get(args.headOption.getOrElse(sys.error("usage: MemoryCheck <page dir> <baseline.md> <out.md> " +
      "[--update] [--only=<case>]"))).toAbsolutePath.resolve("index.html").toUri.toString
    val baseline = Paths.get(args(1))
    val out = Paths.get(args(2))
    val update = args.contains("--update")
    val only = args.collectFirst { case a if a.startsWith("--only=") => a.stripPrefix("--only=") }
    Profiles.around(RoboBrowser.withBrowser(RoboBrowserConfig(
      browserConfig = BrowserConfig(noSandbox = true, extraArgs = List("--mute-audio", "--disable-extensions", "--window-size=1920,1080")),
      tabSelector = TabSelector.FirstPage
    )) { browser =>
      for {
        _ <- load(browser, page)
        listed <- browser.eval("return everyuiMemory.cases()")
        cases = text(listed).split("\n").toList.map(_.split("\t")).map(c => (c(0), c(1), c(2).toInt))
          .filter(c => only.forall(_ == c._1))
        rows <- cases.foldLeft(Task.pure(Vector.empty[MemoryRow])) { case (done, (name, unit, step)) =>
          done.flatMap(rows => measure(browser, page, name, unit, step).map(rows :+ _))
        }
      } yield report(MemoryTable(columns, rows), cases.map(c => c._1 -> c._3).toMap, baseline, out, update)
    }).map(within => if (!within || holding.nonEmpty) sys.exit(1)) // once the browser is closed
  }

  // the table written, and held to the baseline: whether it is within its budgets
  private def report(table: MemoryTable, steps: Map[String, Int], baseline: Path, out: Path,
                     update: Boolean): Boolean = {
    val heading = "# EveryUI's memory on the web, per unit of each case (MemoryCheck; headless Chrome)\n\n"
    Files.createDirectories(out.toAbsolutePath.getParent)
    Files.writeString(out, heading + table.markdown)
    println(table.markdown)
    if (update) {
      Files.writeString(baseline, heading + table.markdown)
      println("[memory] baseline written: " + baseline)
      true
    }
    else if (!Files.exists(baseline)) {
      println("[memory] no baseline at " + baseline + ": nothing to hold the run to")
      true
    }
    else {
      val over = table.over(MemoryTable.parse(Files.readString(baseline)), margin, slack(steps))
      over.foreach(o => println("[memory] OVER " + o))
      if (over.isEmpty) println("[memory] ok: " + table.rows.size.toString + " cases within their budgets")
      over.isEmpty
    }
  }

  private def load(browser: RoboBrowser, page: String): Task[Unit] = for {
    _ <- browser.navigate(page)
    _ <- browser.waitForLoaded()
    // the page up, or a minute gone: a page that failed to start fails the check rather than holding it
    _ <- browser.eval("return new Promise((r, no) => { const until = Date.now() + 60000; const wait = () => " +
      "window.everyuiMemory ? r(true) : Date.now() > until ? no('the memory page did not start') : " +
      "setTimeout(wait, 50); " +
      "wait(); })", awaitPromise = true)
    _ <- browser.send("Performance.enable")
  } yield ()

  private def measure(browser: RoboBrowser, page: String, name: String, unit: String, step: Int): Task[MemoryRow] = {
    val quoted = "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    for {
      _ <- load(browser, page)
      before <- read(browser)
      _ <- browser.eval("everyuiMemory.start(" + quoted + "); everyuiMemory.add(" + step.toString + "); return 0")
      first <- read(browser)
      _ <- browser.eval("everyuiMemory.add(" + step.toString + "); return 0")
      second <- read(browser)
      ticking <- ticked(browser)
      _ <- browser.eval("everyuiMemory.dispose(); return 0")
      media <- browser.eval("return everyuiMemory.media()")
      after <- read(browser)
    } yield {
      // a player held after the case was taken apart: a decoder a TV would not get back
      val players = media("result")("value").asVector.map(_.asInt)
      if (players.exists(_ != 0)) {
        holding :+= name
        println("[memory] HELD " + name + ": after it was taken apart, " + players(0) + " elements with a source, " +
          players(1) + " hls.js players, MediaSupport.held " + players(2))
      }
      // (the reactions on the theme counted only as left: a step's views hold theirs while they show)
      val per = (0 until 5).map(i => (second(i) - first(i)) / step).toVector
      val row = MemoryRow(name, unit, per :+ (after(4) - before(4)) / (2 * step) :+
        ticking._1 / (ticks * 2 * step) :+ ticking._2 / (ticks * 2 * step) :+ (after(5) - before(5)) / (2 * step))
      println("[memory] " + name + ": " + columns.indices.map(i => columns(i) + " " +
        MemoryTable.show(columns(i), row.values(i))).mkString(", "))
      System.out.flush()
      row
    }
  }

  // the DOM nodes the page made, and the role and ARIA attributes it wrote, as the case's clock moved on `ticks`
  // seconds, each let draw (two frames and a turn): none where it shows no clock
  private def ticked(browser: RoboBrowser): Task[(Double, Double)] = for {
    seen <- browser.eval("return new Promise(r => { let made = 0, aria = 0; const count = n => { let c = 1; " +
      "for (const k of n.childNodes) c += count(k); return c; }; " +
      "const heard = ms => ms.forEach(m => { if (m.type == 'childList') m.addedNodes.forEach(n => made += count(n)); " +
      "else if (m.attributeName == 'role' || m.attributeName.startsWith('aria-')) aria++; }); " +
      "const watch = new MutationObserver(heard); " +
      "watch.observe(document.body, { subtree: true, childList: true, attributes: true }); let left = " +
      ticks.toString + "; " +
      "const next = () => { if (left-- == 0 || !everyuiMemory.tick()) { " +
      "heard(watch.takeRecords()); watch.disconnect(); r([made, aria]); " +
      "} else { requestAnimationFrame(() => " +
      "requestAnimationFrame(() => setTimeout(next, 0))); } }; next(); })", awaitPromise = true)
  } yield {
    val both = seen("result")("value").asVector
    (both(0).asDouble, both(1).asDouble)
  }

  // the page settled, then: the heaps used, the least of each heap's readings straight after a collection
  // (`collected`), the DOM nodes, the listeners, the live components. Settled is a second, two frames and a turn, after
  // every clip on the page is playing (each element with a source has data to play on and has begun, `played`), or 30
  // seconds have gone: a clip loaded by the second reading and not the first would be counted as the second step's
  // (and then every clip paused for the reading, `stilled`: a clip playing allocates in Blink's heap between a collection
  // and the read after it, which no number of readings kept clear of on a loaded machine; paused, it holds what it has
  // loaded and decoded, and allocates nothing)
  private def read(browser: RoboBrowser): Task[Vector[Double]] = for {
    _ <- browser.eval("return new Promise(r => { const until = Date.now() + 30000; const playing = () => " +
      "Array.from(document.querySelectorAll('video, audio')).every(v => !v.currentSrc || " +
      "(v.readyState >= 3 && !v.paused && v.played.length > 0)); const settle = () => setTimeout(() => " +
      "requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(() => r(0), 100))), 1000); " +
      "const wait = () => playing() || Date.now() > until ? settle() : setTimeout(wait, 50); wait(); })",
      awaitPromise = true)
    // every clip held still while the heaps are read (`stilled`), and set playing again after
    _ <- browser.eval("window.everyuiStilled = Array.from(document.querySelectorAll('video, audio')).filter(v => " +
      "!v.paused); window.everyuiStilled.forEach(v => v.pause()); return new Promise(r => requestAnimationFrame(() => " +
      "setTimeout(() => r(0), 100)))", awaitPromise = true)
    heaps <- collected(browser, Vector.empty)
    metrics <- browser.send("Performance.getMetrics")
    live <- browser.eval("return everyuiMemory.live()")
    themed <- browser.eval("return everyuiMemory.themeReactions()")
    _ <- browser.eval("(window.everyuiStilled || []).forEach(v => v.play().catch(() => {})); window.everyuiStilled = []; " +
      "return 0")
  } yield {
    val named = metrics.result.value("metrics").asVector.map(m => m("name").asString -> m("value").asDouble).toMap
    Vector(heaps.map(_._1).min, heaps.map(_._2).min, named("Nodes"), named("JSEventListeners"),
      live("result")("value").asDouble, themed("result")("value").asDouble)
  }

  // the heaps read straight after a collection, again, until there have been `collections` readings and the least of
  // Blink's heap has been read twice, or there have been `most`
  private def collected(browser: RoboBrowser, done: Vector[(Double, Double)]): Task[Vector[(Double, Double)]] = {
    def twice(heap: Vector[Double]): Boolean = heap.count(_ <= heap.min + steady) >= 2
    if (done.size >= collections && twice(done.map(_._2))) Task.pure(done)
    else if (done.size >= most) {
      println("[memory] the least of Blink's heap read once only in " + most.toString + " collections, and kept")
      Task.pure(done)
    }
    else browser.send("HeapProfiler.collectGarbage").flatMap(_ => browser.send("Runtime.getHeapUsage")).flatMap { h =>
      collected(browser, done :+ (h.result.value("usedSize").asDouble, h.result.value("embedderHeapUsedSize").asDouble))
    }
  }

  private def text(result: Json): String = result("result")("value").asString
}
