package everyui.debug

import everyui.component.Component
import everyui.render.{DebugProbe, Platform}
import reactify.*

/** Debug logging of what an app costs, opt in, on every platform: its frames, its memory, its threads, what wakes it,
  * its network, and a line every few seconds, each a category (`DebugCategory`) on or off of its own. Off, as it is
  * by default, it adds nothing anywhere (no listener, no timer, no allocation): what it hooks tests a flag.
  *
  * Turned on by any of:
  *
  *  - `EVERYUI_DEBUG=perf,memory,threads,events,network,summary` (or `all`) in the environment, or the system property
  *    `everyui.debug` (the desktop, Qt);
  *  - a launch argument: `--debug=perf,memory` (the desktop, Qt), `?debug=perf` (the web), `--es debug perf` (Android),
  *    a Roku's or an Apple TV's launch parameter `debug`;
  *  - on the web, `localStorage["everyui.debug"]`;
  *  - at runtime, `Debug.enable(DebugCategory.Perf)`, `Debug.enable("perf,memory")` (`enableNamed`, the same),
  *    `Debug.disable(...)`, or `Debug.enabled` set (a Settings switch).
  *
  * `--idleAudit=1` and `EVERYUI_IDLE_AUDIT=1` (the idle audit's, Qt's and Android's) are `idle`: events, memory,
  * threads and summary. Options go in the same list or as arguments of their own: `every=<s>` (`--debugEvery`, the
  * period of the reports, 5 s; `--idleEvery` too), `slowMs=<ms>` (`--debugSlowMs`, a slow frame, 50 ms; 0 says every
  * frame) and `largeKb=<KB>` (`--debugLargeKb`, a large allocation, 512 KB).
  *
  * Each line goes to the platform's log (stderr, logcat, the console) as `[debug <category>] <reason> | <owner> |
  * <fields>`, unless `toLog` is false, and to `lines`, for an app to send on (its own log forwarding, its server).
  * Every line names what it is about (`owner`: a component's path from its screen, `Debug.owner`) and why it was
  * said. */
object Debug {
  // the switches, read by the hooks across EveryUI: a field each, so off costs a test
  @volatile private[everyui] var perf: Boolean = false
  @volatile private[everyui] var memory: Boolean = false
  @volatile private[everyui] var threads: Boolean = false
  @volatile private[everyui] var events: Boolean = false
  @volatile private[everyui] var network: Boolean = false
  @volatile private[everyui] var summary: Boolean = false
  /** Whether any category is on. */
  @volatile private[everyui] var any: Boolean = false

  /** The categories on: set it, or `enable` and `disable`, to turn them on and off as the app runs. */
  val enabled: Var[Set[DebugCategory]] = Var(Set.empty[DebugCategory])
  /** Every line said, on the thread that draws, for an app to send on. */
  val lines: Channel[DebugLine] = Channel[DebugLine]
  /** Whether each line goes to the platform's log too. */
  @volatile var toLog: Boolean = true
  /** How often the reports (`summary`, and each category's window) are said, in seconds. */
  @volatile var every: Double = 5.0
  /** A frame this long or longer, in ms, is slow, and said with its cause: 0 says every frame. */
  @volatile var slowMs: Double = 50.0
  /** An allocation this large or larger, in bytes, is said with its owner: a picture decoded, a body or a frame. */
  @volatile var largeBytes: Double = 524288.0

  private var launched = false
  // the reports' loop: which one runs (a loop started again replaces the one before), and when its window opened
  private var loop = 0
  private var reporting = false
  /** Whether the reports' timer runs: a spec's look. */
  private[everyui] def reportingNow: Boolean = reporting
  private var openedAt = 0.0
  // while Debug posts its own call or timer: not counted as the app's
  @volatile private[everyui] var posting: Boolean = false

  enabled.attach(set => switched(set))

  /** The categories asked for at launch (the environment, the launch arguments, the page's storage), turned on: the
    * screen manager calls it as it runs, and an app that wants them sooner may. Once. */
  def launch(): Unit = if (!launched) {
    launched = true
    val asked = List(Platform.launchArg("debug"), DebugProbe.asked(),
      if (Platform.launchArg("idleAudit") == "1") "idle" else "").filter(_.nonEmpty)
    option("every", Platform.launchArg("idleEvery"))
    option("every", Platform.launchArg("debugEvery"))
    option("slowMs", Platform.launchArg("debugSlowMs"))
    option("largeKb", Platform.launchArg("debugLargeKb"))
    if (asked.nonEmpty) enable(asked.mkString(","))
  }

  /** `categories` on, with those on already. */
  def enable(categories: DebugCategory*): Unit = enabled @= enabled() ++ categories.toSet

  /** The categories `spec` names on, with its options: [[enableNamed]]. */
  def enable(spec: String): Unit = enableNamed(spec)

  /** The categories `spec` names on (`"perf,memory"`, `"all"`, `"idle"`), with its options (`every=10`, `slowMs=30`,
    * `largeKb=256`). A name it does not know is said and passed over. */
  def enableNamed(spec: String): Unit = {
    var on = enabled()
    spec.split(",").toList.map(_.trim).filter(_.nonEmpty).foreach { word =>
      val eq = word.indexOf('=')
      if (eq > 0) option(word.substring(0, eq).trim, word.substring(eq + 1).trim)
      else {
        val named = parse(word)
        if (named.isEmpty && word != "0" && word != "off") Platform.log("[debug] no such category: " + word)
        on = on ++ named
      }
    }
    enabled @= on
  }

  /** `categories` off; none named, every one. */
  def disable(categories: DebugCategory*): Unit =
    enabled @= (if (categories.isEmpty) Set.empty[DebugCategory] else enabled() -- categories.toSet)

  /** Whether `category` is on. */
  def isOn(category: DebugCategory): Boolean = enabled().contains(category)

  // every category, in the order they are named
  private val allCategories: List[DebugCategory] = List(DebugCategory.Perf, DebugCategory.Memory, DebugCategory.Threads,
    DebugCategory.Events, DebugCategory.Network, DebugCategory.Summary)

  /** The categories `word` names: one by its name, `all` for every one, `idle` for the idle audit's. */
  def parse(word: String): Set[DebugCategory] = word.toLowerCase match {
    case "all" | "1" | "true" => allCategories.toSet
    case "idle" => Set(DebugCategory.Events, DebugCategory.Memory, DebugCategory.Threads, DebugCategory.Summary)
    case w => allCategories.filter(c => nameOf(c) == w).toSet
  }

  /** A category's name, as it is asked for and logged. */
  def nameOf(category: DebugCategory): String = category.toString.toLowerCase

  private def option(name: String, value: String): Unit = if (value.nonEmpty) {
    val n = value.toDoubleOption.getOrElse(-1.0)
    if (n >= 0.0) name match {
      case "every" => if (n > 0.0) every = n
      case "slowMs" | "slow" => slowMs = n
      case "largeKb" | "large" => largeBytes = n * 1024.0
      case _ => Platform.log("[debug] no such option: " + name)
    }
  }

  // each category started or stopped as it is turned on or off
  private def switched(set: Set[DebugCategory]): Unit = {
    val wasPerf = perf
    val wasMemory = memory
    val wasThreads = threads
    val wasEvents = events
    val wasNetwork = network
    val wasSummary = summary
    perf = set.contains(DebugCategory.Perf)
    memory = set.contains(DebugCategory.Memory)
    threads = set.contains(DebugCategory.Threads)
    events = set.contains(DebugCategory.Events)
    network = set.contains(DebugCategory.Network)
    summary = set.contains(DebugCategory.Summary)
    any = set.nonEmpty
    if (perf != wasPerf) { if (perf) DebugPerf.start() else DebugPerf.stop() }
    if (memory != wasMemory) { if (memory) DebugMemory.start() else DebugMemory.stop() }
    if (threads != wasThreads && threads) DebugThreads.start()
    if (events != wasEvents) { if (events) DebugEvents.start() else DebugEvents.stop() }
    if (network != wasNetwork) { if (network) DebugNetwork.start() else DebugNetwork.stop() }
    if (summary != wasSummary && summary) DebugSummary.start()
    // the collections, which the frames and the memory report both look at
    if ((perf || memory) && !(wasPerf || wasMemory)) DebugGc.start()
    // the frame loop's watcher, for perf's causes and events' wakes
    everyui.task.Frames.watched = perf || events
    everyui.task.Frames.watcher = if (perf || events) (kind: String) => asked(kind) else (_: String) => ()
    if (any && !reporting) {
      reporting = true
      loop += 1
      openedAt = Platform.ticks()
      Platform.log("[debug] on: " + set.toList.map(nameOf).sorted.mkString(",") + "; a report every " +
        everyui.perf.FrameLog.tenths(every) + " s")
      next(loop)
    }
    else if (!any && reporting) {
      reporting = false
      loop += 1
      Platform.log("[debug] off")
    }
    else if (any) Platform.log("[debug] on: " + set.toList.map(nameOf).sorted.mkString(","))
  }

  // the frame loop asked for a frame (a wake, a request, a hold), before it runs again if it was idle
  private def asked(kind: String): Unit = {
    if (perf) DebugPerf.asked(kind)
    if (events && !everyui.task.Frames.running) DebugEvents.woke(kind)
  }

  private def next(of: Int): Unit = {
    posting = true
    try Platform.after(every, () => if (of == loop && any) {
      report()
      next(of)
    })
    finally posting = false
  }

  /** Each category's report of the window now closing: what the timer says every `every` seconds, and what a spec
    * asks for at once. */
  def report(): Unit = {
    val now = Platform.ticks()
    val seconds = math.max(0.001, (now - openedAt) / 1000.0)
    openedAt = now
    // the summary first, over the counts the others then say in full and begin again
    if (summary) DebugSummary.report(seconds)
    if (perf) DebugPerf.report(seconds)
    if (events) DebugEvents.report(seconds)
    if (memory) DebugMemory.report(seconds)
    if (threads) DebugThreads.report(seconds)
    if (network) DebugNetwork.report(seconds)
    // the windows' counts begin again
    DebugSummary.window()
    DebugGc.window()
  }

  /** A frame of the screen manager's loop begins (`DebugPerf.began`). */
  private[everyui] def frameBegan(): Unit = if (perf) DebugPerf.began()

  /** The frame begun last ended, `ms` from its start to the next's, `updateMs` of it the app's update. */
  private[everyui] def frameEnded(ms: Double, updateMs: Double): Unit = {
    if (summary) DebugSummary.framed()
    if (perf) DebugPerf.frame(ms, updateMs)
  }

  /** Said: to the platform's log, and to `lines` on the thread that draws (posted there from any other). */
  def say(category: DebugCategory, reason: String, owner: String, fields: List[(String, String)]): Unit = {
    val line = DebugLine(category, reason, owner, fields, everyui.util.Clock.real())
    if (toLog) Platform.log(line.line)
    if (Platform.onDrawingThread()) lines @= line
    else post(() => lines @= line)
  }

  /** Something the app holds that is large (`bytes`, a `kind` of thing: "bytes", "string", "picture"), said under
    * memory where it is `largeBytes` or more, with what holds it (`owner`, `Debug.owner` of a component) and why it was
    * made: what an app reports of its own big buffers. Nothing where memory is off. */
  def large(kind: String, bytes: Double, owner: String, reason: String): Unit =
    if (memory && bytes >= largeBytes) DebugMemory.large(kind, bytes, owner, reason)

  /** `bytes` handed to EveryUI to hold (a file's, a picture's), said as `large` does, owned by where it was handed
    * from. */
  private[everyui] def held(bytes: Int, why: String): Unit =
    if (memory && bytes.toDouble >= largeBytes) DebugMemory.large("bytes", bytes.toDouble, caller(), why)

  /** A component's place, as a line names its owner: its screen (the showing screen's class, where it is in it), then
    * each component from there down to it by its class, with its label where its kind has one (`Button(Save)`) and
    * otherwise its place among its parent's children (`Column#2`); the middle of a deep one cut to `…`. One in no
    * container under `ui` begins `(detached)`. */
  def owner(c: Component): String = if (c == null) "" else {
    var names: List[String] = Nil
    var at: Component = c
    var depth = 0
    var screen = ""
    var rooted = false
    val root = activeRoot()
    while (at != null) {
      if (root != null && (at eq root)) {
        screen = screenName()
        at = null
      }
      else {
        val up = at.parent()
        if (up.isEmpty) {
          rooted = at eq everyui.ui
          // the top of what is detached is named too, there being no screen or `ui` to name it under
          if (!rooted) names = className(at) :: names
          at = null
        }
        else {
          if (depth < 12) names = segment(at, up.get) :: names
          depth += 1
          at = up.get
        }
      }
    }
    val path = if (names.size > 7) names.take(2) ++ List("…") ++ names.drop(names.size - 4) else names
    val head = if (screen.nonEmpty) List(screen) else if (rooted) List("ui") else List("(detached)")
    (head ++ path).mkString(" > ")
  }

  /** The showing screen, as an owner names it: its class, or `ui` where none shows. */
  private[everyui] def screenOwner(): String = {
    val s = screenName()
    if (s.nonEmpty) s else "ui"
  }

  // the showing screen's class
  private def screenName(): String =
    everyui.app.screen.ScreenManager.running.flatMap(_.active()).map(_.getClass.getSimpleName).getOrElse("")

  // the showing screen's root, or null
  private def activeRoot(): Component = everyui.app.screen.ScreenManager.running.flatMap(_.active()) match {
    case Some(s: everyui.app.screen.UIScreen) => s.screenRoot
    case _ => null
  }

  /** `c`'s class as a line names it: an anonymous one (`new ImageView { ... }`) by its kind. */
  private[debug] def className(c: Component): String = {
    val simple = c.getClass.getSimpleName
    if (simple.nonEmpty && !simple.startsWith("anon") && simple.indexOf('$') < 0 && simple.indexOf("_anon") < 0) simple
    else {
      val kind = c.kind
      val open = kind.indexOf("(")
      if (open > 0) kind.substring(0, open) else kind
    }
  }

  /** `f` on the thread that draws, on its next turn: Debug's own post, not counted as the app's. */
  private[everyui] def post(f: () => Unit): Unit = {
    posting = true
    try Platform.later(f)
    finally posting = false
  }

  /** `c` as its owner names it, under `parent`. */
  private[debug] def segment(c: Component, parent: Component): String = {
    val name = className(c)
    val kind = c.kind
    val open = kind.indexOf("(")
    if (open >= 0) {
      val label = kind.substring(open)
      name + (if (label.length > 32) label.substring(0, 31) + "…)" else label)
    }
    else {
      val i = parent.childComponents.indexWhere(_ eq c)
      if (i >= 0 && parent.childComponents.size > 1) name + "#" + i.toString else name
    }
  }

  /** The frames of the stack that called, the app's own, as the platform has them ("" where it has none: a Roku, an
    * Apple TV). */
  private[everyui] def caller(): String = DebugProbe.caller()

  /** Bytes as KB or MB, as a line says them. */
  def bytes(n: Double): String =
    if (n < 0.0) "?" else if (n < 1024.0) math.round(n).toString + " B"
    else if (n < 1048576.0) everyui.perf.FrameLog.tenths(n / 1024.0) + " KB"
    else everyui.perf.FrameLog.megabytes(n) + " MB"
}
