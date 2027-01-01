import sbt.*

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.{ZipEntry, ZipOutputStream}

/** The example channel's demos run in brs-engine (roku/demoCheck): each launched as `demo=<name>`, left `seconds` to
  * run, and stopped; a demo whose console has a runtime error, or never launched, fails the check. A strict emit and
  * the lint pass a channel that stops at its first `.` on `invalid` (`Double.NegativeInfinity` written as
  * `Double_.NegativeInfinity` took the chat and Markdown demos down that way, and landed): only running it finds that.
  *
  * brs-engine's command line runner is `brs-cli` (the npm package brs-node), named by EVERYUI_BRS_CLI or found on the
  * PATH; without it the check fails rather than passing unrun. */
object RokuDemos {
  /** The demos run: the ones that draw most of EveryUI's components, and `demo=seam`'s probes. "" is the channel with
    * no demo named (the example app). Not those that play sound or video, or need a server. */
  val demos: Seq[String] = Seq("", "chat", "markdown", "composer", "seam", "pdf", "textmeasure", "launch", "quality",
    "hello", "bench", "easings", "youibench", "input", "widgets", "blur", "hidden", "autofill", "rtlscroll", "rows",
    "busy", "colors", "richlist", "letterspacing", "italic", "readonly", "bubbles", "menus", "tabs", "panes", "speech",
    "fields", "screenshot", "net", "looks", "taps")

  /** What a demo is launched with besides its name: `speech` says on the console what the Audio Guide is told, and `net`
    * asks nothing of any server. */
  val launchedWith: Map[String, String] = Map("speech" -> "speech=heard", "net" -> "public=0")

  /** The lines a demo's console must have, in this order (others between them): what `speech` (SpeechDemo) has the
    * Audio Guide told as the focus moves through a heading, a button its hint describes, a check box, a slider named by
    * the words beside it, and an announcement; and `seam` (SeamDemo) that none of its checks failed, which it logs as
    * a line, not an error; `fields` (FieldsDemo) that a Roku has no field of its own (`Platform.nativeInput`); and
    * `screenshot` (ScreenshotDemo) that nothing takes a picture there, and says so; and `net`
    * (NetDemo) that bytes go into a `data:` address and back, and one JSON object into another. */
  val expected: Map[String, Seq[String]] = Map("speech" -> Seq(
    "[audio guide] Speech check, heading, level 1",
    "[audio guide] Save, button. Saves your changes",
    "[audio guide] Remember me, check box, checked",
    "[audio guide] Volume, slider, 40%",
    "[audio guide] Saved",
    "[ui] speech done"),
    "seam" -> Seq("[ui] seam done: 0 failed"),
    "fields" -> Seq("[ui] fields: native false on Roku"),
    "screenshot" -> Seq("[ui] screenshot: supported false on Roku, at once 0", "[ui] screenshot: none taken"),
    "net" -> Seq("[ui] net data ok data:image/png;base64,w6kh", "[ui] net merge ok 1 3 true kept true 2 true",
      "[ui] net done ok=5 fail=0"))

  /** How long each demo runs, in seconds of the time it is given to run (RanClock), and how many run at once. */
  val seconds: Int = 40
  val parallel: Int = 5

  /** A line of a brs-engine console that says the channel stopped: the runtime's error hook and brs-engine's own
    * report (`[error] 'Dot' Operator attempted with invalid ...`), its backtrace, and a device's words for the same. */
  private val failure = """^\[error\]|runtime error|BRIGHTSCRIPT: ERROR|(?i)syntax error|pkg:/(components|source)/\S+:\d+\s*$""".r

  /** brs-engine's runner, where it is installed. */
  def cli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => new File(p).canExecute).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(new File(_, "brs-cli")).find(_.canExecute)
        .map(_.getAbsolutePath)
    }

  /** Every demo of the channel in `channel` run, a console log each in `out`: the demos that failed, each with its
    * first error. */
  def check(channel: File, out: File, log: String => Unit): Seq[String] = {
    val runner = cli.getOrElse(sys.error("roku/demoCheck: brs-engine's brs-cli is not installed (npm i brs-node; " +
      "EVERYUI_BRS_CLI=<path to brs-cli> or on the PATH)"))
    IO.delete(out)
    IO.createDirectory(out)
    val zip = out / "channel.zip"
    zipTo(channel, zip)
    def logOf(demo: String): File = out / ((if (demo.isEmpty) "default" else demo) + ".log")
    demos.grouped(parallel).foreach { wave =>
      val running = wave.map { demo =>
        val args = Seq(runner, zip.getAbsolutePath) ++ (if (demo.isEmpty) Nil
          else Seq("-k", (("demo=" + demo) +: launchedWith.get(demo).toSeq).mkString(",")))
        new ProcessBuilder(args *).redirectErrorStream(true).redirectOutput(logOf(demo)).start()
      }
      // (`seconds` of the time the wave's processes were given to run, not the clock's: RanClock)
      val clock = new RanClock(() => running.flatMap(p => p.pid() +: p.descendants().toArray.toSeq
        .map(_.asInstanceOf[ProcessHandle].pid())))
      while (running.exists(_.isAlive) && !clock.over(seconds.toDouble)) Thread.sleep(250)
      running.foreach { p =>
        p.descendants().forEach(d => { d.destroyForcibly(); () })
        p.destroyForcibly().waitFor()
      }
    }
    demos.flatMap { demo =>
      val name = if (demo.isEmpty) "(no demo)" else demo
      val lines = new String(Files.readAllBytes(logOf(demo).toPath), StandardCharsets.UTF_8).linesIterator.toList
      val errors = lines.filter(l => failure.findFirstIn(l).isDefined)
      val launched = lines.exists(_.startsWith("[launch]"))
      if (errors.nonEmpty) {
        log("FAILED " + name + ": " + errors.head + errors.drop(1).take(3).map("\n         " + _).mkString)
        Some(name + ": " + errors.head)
      }
      else if (!launched) {
        log("FAILED " + name + ": never launched: " + lines.takeRight(5).mkString(" | "))
        Some(name + ": never launched")
      }
      else if (missing(lines, expected.getOrElse(demo, Nil)).nonEmpty) {
        val gone = missing(lines, expected.getOrElse(demo, Nil))
        log("FAILED " + name + ": never said \"" + gone.head + "\" (in order): " +
          lines.filter(l => l.startsWith("[audio") || l.contains(" FAILED "))
          .mkString(" | "))
        Some(name + ": never said " + gone.head)
      }
      else {
        log("ok     " + name)
        None
      }
    }
  }

  /** Those of `wanted` not found in `lines` in their order: from the first not found on. */
  private def missing(lines: List[String], wanted: Seq[String]): Seq[String] = {
    var rest = lines
    wanted.dropWhile { w =>
      val at = rest.indexWhere(_.trim == w)
      if (at >= 0) rest = rest.drop(at + 1)
      at >= 0
    }
  }

  /** The files of `dir` in a zip at `zip`, by their paths in it (as a Roku is sent a channel). */
  private def zipTo(dir: File, zip: File): Unit = {
    val zos = new ZipOutputStream(Files.newOutputStream(zip.toPath))
    try {
      val base = dir.toPath
      Files.walk(base).sorted().forEach { f =>
        if (Files.isRegularFile(f)) {
          zos.putNextEntry(new ZipEntry(base.relativize(f).toString.replace(java.io.File.separatorChar, '/')))
          Files.copy(f, zos)
          zos.closeEntry()
        }
      }
    }
    finally zos.close()
  }
}
