import sbt.*

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.TimeUnit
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
  val demos: Seq[String] = Seq("", "chat", "markdown", "composer", "seam", "textmeasure", "launch", "quality", "hello",
    "bench", "easings", "youibench", "input", "widgets", "blur", "hidden", "autofill", "rtlscroll", "rows", "busy",
    "colors", "richlist", "letterspacing", "italic", "readonly", "bubbles", "menus", "tabs", "panes")

  /** How long each demo runs, and how many run at once. */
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
        val args = Seq(runner, zip.getAbsolutePath) ++ (if (demo.isEmpty) Nil else Seq("-k", "demo=" + demo))
        new ProcessBuilder(args *).redirectErrorStream(true).redirectOutput(logOf(demo)).start()
      }
      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds.toLong)
      running.foreach { p =>
        p.waitFor(math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)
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
      else {
        log("ok     " + name)
        None
      }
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
