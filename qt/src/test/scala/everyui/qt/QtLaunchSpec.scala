package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A chat app's launch on Qt, as Voidcraft profiled its own: the example's `--demo=startup` (StartupDemo: a list of
  * conversations with their pictures, an answer in Markdown, the microphone asked about as the window is built, and a
  * web guest shown eight seconds after it), run as a program of its own on an X display of the spec's own (QtOnDisplay,
  * its environment made from nothing: no bus, no sound server), under each renderer, with `--measure=1`: the first
  * window's build (from Qt up to its loop), its first paint, and the drawing thread's turns (QtWalk's `turns`: each turn
  * of the loop from the first event it delivers to its asking for more), from the loop's start to three seconds after
  * the first paint, and then around the first web guest. Each run's numbers are logged (`launch ...`). */
class QtLaunchSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-launch-spec").getAbsoluteFile

  /** What a launch said: its build and its content's (ms), its first paint (ms after the process began), the
    * microphone's answer and how long it took, and the drawing thread's longest turn (ms) from the loop's start to three
    * seconds after the first paint, and around the first web guest. */
  case class Launch(build: Long, content: Long, painted: Long, microphone: Option[(Boolean, Long)], longest: Double,
                    embedLongest: Double, lines: List[String]) {
    /** The longest turn begun before the first paint (the turn that drew it among them), and after it, to three seconds on. */
    def paintTurn: Double = turn("before")
    def afterTurn: Double = turn("after")
    private def turn(which: String): Double = lines.find(_.contains("[measure] turns ")).flatMap(l => (which +
      " ([0-9.]+)").r.findFirstMatchIn(l)).map(_.group(1).toDouble).getOrElse(-1.0)
    /** The web engine's start ahead of the first guest: how long it took, and how long after the first paint it began. */
    def warmed: Option[(Long, Long)] = lines.flatMap(l => "web engine warmed in ([0-9]+) ms, (-?[0-9]+) ms after".r
      .findFirstMatchIn(l).map(m => (m.group(1).toLong, m.group(2).toLong))).headOption
    /** The pictures decoded by the layer's threads and on the drawing thread, the nodes given one decoded off it, and the
      * files handed over, in order. */
    def pictures: Option[(Int, Int, Int, List[String])] = lines.flatMap(l =>
      "pictures off ([0-9]+) there ([0-9]+) shown ([0-9]+) order (.*)".r.findFirstMatchIn(l).map(m => (m.group(1).toInt,
        m.group(2).toInt, m.group(3).toInt, m.group(4).trim.split(',').toList.filter(_.nonEmpty).map(p => new File(p).getName)))).headOption
    /** How many times words were laid out in the first window's build, and how many views of words it has. */
    def words: Option[(Int, Int)] = lines.flatMap(l => "words laid ([0-9]+) words ([0-9]+)".r.findFirstMatchIn(l)
      .map(m => (m.group(1).toInt, m.group(2).toInt))).headOption
    /** Whether the engine had said what it plays as the first guest was put in. */
    def playsKnown: Option[Boolean] = lines.flatMap(l => "startup embed shown, plays known (true|false)".r
      .findFirstMatchIn(l).map(_.group(1).toBoolean)).headOption
  }

  private def launch(renderer: String, args: Seq[String] = Nil, env: Map[String, String] = Map.empty): Launch = {
    val pictures = LaunchPictures.write(new File(root, "pictures"), 24, 640)
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=startup", "--measure=1", "--size=1280x800", "--embed=8",
      "--pictures=" + pictures.getAbsolutePath) ++ args,
      "until:first paint:60;wait:3;turns;pictures;until:startup embed shown:60;wait:3;turns;quit", "1",
      new File(root, renderer + args.mkString), seconds = 120, renderer = renderer, env = _ => QtWebFileSpec.silent ++ env,
      scratch = true)
    withClue(ran.lines.takeRight(30).mkString("\n")) {
      ran.code shouldBe 0
      ran.lines.exists(_.contains("ran out")) shouldBe false
    }
    def number(pattern: String): Option[String] = ran.lines.flatMap(l => pattern.r.findFirstMatchIn(l).map(_.group(1)))
      .headOption
    val turns = ran.lines.filter(_.contains("[measure] turns ")).map(l => "longest ([0-9.]+)".r.findFirstMatchIn(l)
      .map(_.group(1).toDouble).getOrElse(-1.0))
    val heard = ran.lines.flatMap(l => "startup microphone (true|false) in ([0-9]+) ms".r.findFirstMatchIn(l)
      .map(m => (m.group(1).toBoolean, m.group(2).toLong))).headOption
    val l = Launch(number("first window built in ([0-9]+) ms").map(_.toLong).getOrElse(-1L),
      number("its content ([0-9]+) ms").map(_.toLong).getOrElse(-1L),
      number("first paint ([0-9]+) ms").map(_.toLong).getOrElse(-1L), heard, turns.headOption.getOrElse(-1.0),
      turns.lift(1).getOrElse(-1.0), ran.lines)
    info("launch build " + l.build + " ms (content " + l.content + "), first paint " + l.painted + " ms, microphone " +
      l.microphone.map(m => m._1.toString + " in " + m._2 + " ms").getOrElse("-") + ", longest turn " + l.longest +
      " ms, around the first guest " + l.embedLongest + " ms; " +
      ran.lines.filter(_.contains("[measure] turns")).map(_.split("\\[measure\\] ").last).mkString(" | "))
    l
  }

  /** How a launch's first window came up (QtDesktop's `Qt up` and `first paint` lines): eui_init's time (ms), the
    * renderer that drew, whether raster's widgets were composed through the RHI, quick's check (ms) and how it was
    * answered, quick's first window (ms, -1 under raster), and its first paint (ms after the process began); and of
    * eui_init and of the time to the first paint, how long the threads that bring the window up waited, runnable, for a
    * CPU (`Progress.waitedStarting`): the machine's load, not the launch's own work. */
  case class Start(init: Long, renderer: String, rhi: Int, check: Long, how: String, window: Long, painted: Long,
                   initWaited: Long, paintWaited: Long) {
    /** eui_init's time and the first paint's, less what of each was spent waiting for a CPU: each launch's own work,
      * as it would be on an idle machine. */
    def initOwn: Long = init - initWaited
    def paintedOwn: Long = painted - paintWaited
  }

  /** The startup demo to its first paint and no further (no guest, no web engine warmed), its start read. */
  private def start(renderer: String, run: Int): Start = {
    val pictures = LaunchPictures.write(new File(root, "pictures"), 24, 640)
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=startup", "--measure=1", "--size=1280x800",
      "--pictures=" + pictures.getAbsolutePath), "until:first paint:60;quit", "1",
      new File(root, "start-" + renderer + "-" + run.toString), seconds = 90, renderer = renderer,
      env = _ => QtWebFileSpec.silent, scratch = true)
    withClue(ran.lines.takeRight(30).mkString("\n")) {
      ran.code shouldBe 0
    }
    val up = ran.lines.flatMap(l => ("Qt up: init ([0-9]+) app [0-9]+ renderer ([a-z]+) rhi ([0-9]+)" +
      "(?: check (-?[0-9]+) ([a-z]+) window (-?[0-9]+))?").r.findFirstMatchIn(l)).headOption
    val painted = ran.lines.flatMap(l => "first paint ([0-9]+) ms".r.findFirstMatchIn(l).map(_.group(1).toLong))
      .headOption.getOrElse(-1L)
    def waited(pattern: String): Long = ran.lines.flatMap(l => pattern.r.findFirstMatchIn(l).map(_.group(1).toLong))
      .headOption.getOrElse(0L)
    withClue(ran.lines.filter(_.contains("[measure]")).mkString("\n")) {
      up.nonEmpty shouldBe true
    }
    val m = up.get
    def group(i: Int, or: String): String = Option(m.group(i)).getOrElse(or)
    Start(m.group(1).toLong, m.group(2), m.group(3).toInt, group(4, "-1").toLong, group(5, "none"),
      group(6, "-1").toLong, painted, waited("init waited ([0-9]+) ms for a CPU"),
      waited("first paint [0-9]+ ms after the process began, ([0-9]+) ms of it waiting for a CPU"))
  }

  "A chat app's first window under the quick renderer" should {
    // Voidcraft measured its launch on 0.1.80's candidate (the JVM edition): its content began 997 ms after the process
    // under quick and 796 under raster. Before the content, inside eui_init, quick made its first window's undisplayed
    // model a native window composed through the RHI (QT_WIDGETS_RHI, which eui_share_gl set for raster: a GL surface,
    // a context and a QRhi for a window never on the screen), and a context made and dropped to see GL works, beside
    // the one Qt makes to choose Qt Quick's render loop (DESIGN.md: "The quick renderer's first window"). Three launches
    // of each renderer, interleaved, the least of each held: a launch is a process, and the machine's load moves any one;
    // and each less the time its threads waited for a CPU (`Start.initOwn`, `paintedOwn`): on a starved machine (load at
    // three times its cores) the least of three by the clock was still the load's, and the margins ran over
    lazy val starts: Map[String, List[Start]] = {
      val runs = (1 to 3).toList.flatMap(i => QtOnDisplay.renderers.map(r => r -> start(r, i)))
      runs.groupBy(_._1).map((r, s) => r -> s.map(_._2))
    }
    def least(r: String, f: Start => Long): Long = starts(r).map(f).min
    def said: String = QtOnDisplay.renderers.map(r => r + ": " + starts(r).map(s => "init " + s.init + " (" + s.how +
      " check " + s.check + ", window " + s.window + ", waited " + s.initWaited + "), first paint " + s.painted + " (waited " +
      s.paintWaited + ")").mkString("; ")).mkString(" | ")

    "make no RHI for raster's undisplayed widgets beside its window" in {
      info(said)
      withClue(said) {
        starts("quick").foreach { s =>
          s.renderer shouldBe "quick"
          s.rhi shouldBe 0
          s.window should be >= 0L
          // asked of Qt where it answers; Xvfb's llvmpipe is GL Qt keeps to one thread, so there a context is made
          Set("qt", "probe") should contain(s.how)
        }
        // raster, the example having embeds, still composed through the RHI from the first (QtAirspaceSpec)
        starts("raster").foreach { s =>
          s.renderer shouldBe "raster"
          s.rhi shouldBe 1
          s.window shouldBe -1L
        }
      }
    }
    "be up, and first drawn, within a margin of raster's" in {
      val (quickInit, rasterInit) = (least("quick", _.initOwn), least("raster", _.initOwn))
      val (quickPaint, rasterPaint) = (least("quick", _.paintedOwn), least("raster", _.paintedOwn))
      info("Qt up in " + quickInit + " ms under quick, " + rasterInit + " under raster; first paint " + quickPaint +
        " ms after the process began under quick, " + rasterPaint +
        " under raster (least of three, less the time spent waiting for a CPU)")
      withClue(said) {
        rasterPaint should be > 0L
        quickPaint should be > 0L
        // quick still makes its QQuickWindow in eui_init (Qt chooses its render loop there, which brings the platform's
        // GL up); raster makes nothing of GL before its window is shown
        quickInit should be <= rasterInit + 100L
        // raster's first paint makes its RHI's context on the drawing thread; quick's, its scene graph's on its own
        quickPaint should be <= rasterPaint + 250L
      }
    }
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A chat app's launch under the $renderer renderer" should {
      lazy val first = launch(renderer)

      "be measured: its first window's build, its first paint, and the drawing thread's turns" in {
        withClue(first.lines.filter(_.contains("[measure]")).mkString("\n")) {
          first.build should be > 0L
          first.content should (be > 0L and be <= first.build)
          first.painted should be > 0L
          first.longest should be > 0.0
          first.embedLongest should be >= 0.0
        }
      }
      "start the web engine after the first paint, so the first guest does not pay for it" in {
        // before: the engine started inside the turn that drew the first paint (WebGuest.preparePlays, half a second after
        // the window was made, run late in that turn: 350 ms of its 520 to 860 here); without it started ahead, the first
        // guest's turn starts it (`--warm=0`)
        lazy val cold = launch(renderer, Seq("--warm=0"))
        info("turn that drew the first paint " + first.paintTurn + " ms; engine warmed in " +
          first.warmed.map(w => w._1.toString + " ms, " + w._2 + " ms after the first paint").getOrElse("-") +
          "; the first guest's turn " + first.embedLongest + " ms, without the engine warmed " + cold.embedLongest + " ms")
        withClue(first.lines.filter(l => l.contains("[measure]") || l.contains("startup")).mkString("\n")) {
          first.warmed.nonEmpty shouldBe true
          first.warmed.get._2 should be >= 0L
          first.playsKnown shouldBe Some(true)
          // the guest's turn a part of what starting the engine took, whatever the machine's load
          first.embedLongest should be < math.max(first.warmed.get._1.toDouble, 100.0)
          first.embedLongest should be < 1000.0
        }
        withClue(cold.lines.filter(l => l.contains("[measure]") || l.contains("startup")).mkString("\n")) {
          cold.warmed shouldBe None
          cold.playsKnown shouldBe Some(false)
        }
      }
      "hold the web engine's start until the app's first content is drawn, where the app says it will tell" in {
        // Voidcraft on raster: the engine's start, half a second after the first paint, held the drawing thread 0.5 s and
        // more between the chat's first paint and its transcript ("chat drawn" 3,312 ms after the process began, 2,883
        // before the engine was started ahead); an app that says it will tell (FirstContent) has the engine started only
        // a moment after it has, and still ahead of its first guest
        lazy val held = launch(renderer, Seq("--content=2"))
        val drawnAt = held.lines.indexWhere(_.contains("startup content drawn"))
        val warmedAt = held.lines.indexWhere(_.contains("web engine warmed in"))
        info("content drawn, then the engine warmed " + held.warmed.map(w => w._1.toString + " ms, " + w._2 +
          " ms after the first paint").getOrElse("-") + "; the first guest's turn " + held.embedLongest + " ms")
        withClue(held.lines.filter(l => l.contains("[measure]") || l.contains("startup")).mkString("\n")) {
          drawnAt should be >= 0
          warmedAt should be > drawnAt
          held.warmed.get._2 should be > 600L
          held.playsKnown shouldBe Some(true)
        }
      }
      "decode its pictures off the drawing thread, handing them over in the order they were asked for" in {
        // before: each file decoded on the drawing thread as its node was given it (QPixmap(path)), 145 ms of the
        // JVM's build here for its 24 pictures of 640 px (sampled), 0.1 to 0.4 s of Voidcraft's launch
        info("pictures " + first.pictures.map(p => p._1.toString + " decoded off the drawing thread, " + p._2 +
          " on it").getOrElse("-"))
        withClue(first.lines.filter(_.contains("[measure]")).mkString("\n")) {
          first.pictures.nonEmpty shouldBe true
          val (off, there, shown, order) = first.pictures.get
          there shouldBe 0
          off should be >= 24
          // and drawn: each of the list's nodes given its picture
          shown should be >= 24
          // asked for in their names' order (StartupDemo), handed over in it, whatever order they were decoded in
          order.take(24) shouldBe (1 to 24).map(i => "p" + (if (i < 10) "0" else "") + i.toString + ".png").toList
        }
      }
      "lay its words out in their own faces, never looking for a character in every face the system has" in {
        // before: each view of words laid out again as each of its font's properties was set, the platform's defaults
        // first (an icon's glyph looked for in every fallback family before its own face was set), and the word joiner
        // after a slash looked for in all of them for each face of Roboto Mono's that laid out code: 940 fontconfig
        // matches here (FC_DEBUG), some 100 ms; the build 1.1 to 1.3 s on Scala Native, 1.5 to 2.1 s on the JVM
        lazy val traced = launch(renderer, Seq("--fontconfig=traced"), Map("FC_DEBUG" -> "1"))
        val matches = traced.lines.count(_.startsWith("Match Pattern has 1 elts"))
        info("words laid out " + first.words.map(w => w._1.toString + " times for " + w._2 + " views").getOrElse("-") +
          "; " + matches + " fontconfig matches of one family (fallbacks looked through); build " + first.build +
          " ms, its content " + first.content + " ms")
        withClue(first.lines.filter(_.contains("[measure]")).mkString("\n")) {
          first.words.nonEmpty shouldBe true
          matches should be < 100
        }
      }
      "answer whether the microphone records at once, Qt Multimedia's own answer coming in on a thread of its own" in {
        // before: 560 to 860 ms here, the drawing thread held while FFmpeg's backend asked every hardware decoder
        val known = first.lines.flatMap(l => "startup microphone known (true|false) after ([0-9]+) ms".r
          .findFirstMatchIn(l).map(m => (m.group(1).toBoolean, m.group(2).toLong))).headOption
        info("microphone answered in " + first.microphone.map(_._2.toString + " ms").getOrElse("-") +
          ", Qt Multimedia's own answer (" + known.map(_._1.toString).getOrElse("-") + ") after " +
          known.map(_._2.toString + " ms").getOrElse("-"))
        withClue(first.lines.filter(_.contains("startup")).mkString("\n")) {
          first.microphone.nonEmpty shouldBe true
          first.microphone.get._1 shouldBe true
          first.microphone.get._2 should be < 100L
          known.nonEmpty shouldBe true
          known.get._2 should be < 20000L
        }
      }
    }
  }
}
