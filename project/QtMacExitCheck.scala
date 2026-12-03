import sbt.*

import everyui.sbt.QtPackages

import java.io.{BufferedReader, InputStreamReader}
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/** QtExitSpec's cases on macOS (qt/macExitCheck): the Qt layer's exit (everyui_exit.cpp, with everyui_exit.h and
  * everyui.h) built on the Mac into a Scala Native probe of Homebrew's Qt Widgets that stands in for the rest of the layer
  * (qt/mac-exit), linked with the exit options EveryUIQtPlugin gives a Scala Native program on macOS
  * (QtPackages.exitOptions, cppLibrary), and once without them, shipped by rsync and built and run there by
  * tools/qt-mac-exit-check.sh on Qt's offscreen platform: each way a program ends (quit, System.exit on another thread
  * and in a handler, before the loop, an exception out of main, main's return, and a handler of C's exit ending Qt
  * registered before or as Qt starts) ends with its status, no signal and no crash report, Qt let go first but in the
  * handler. The Mac is TvosMacCheck's (`EVERYUI_MAC`, default `mbp`: the command line only, low priority, everything
  * under ~/everyui-builds); where it does not answer the check is not run and says so, EVERYUI_MAC_REQUIRED=1 making
  * that a failure. */
object QtMacExitCheck {
  /** Where on the Mac, from its home. */
  val dir: String = "everyui-builds/qt-mac-exit"
  /** The OS the probe is linked for, as the JVM names it there. */
  val os: String = "Mac OS X"

  private val ssh: Seq[String] = Seq("ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=10", "-o", "VisualHostKey=no")

  /** Whether the Mac answers over ssh with Homebrew's sbt and Qt Widgets; why not, where it does not. */
  def reachable(): Either[String, Unit] = {
    val p = new ProcessBuilder((ssh ++ Seq(TvosMacCheck.host,
      "test -x /opt/homebrew/bin/sbt && /opt/homebrew/bin/pkg-config --modversion Qt6Widgets")) *)
      .redirectErrorStream(true).start()
    val said = new String(p.getInputStream.readAllBytes(), StandardCharsets.UTF_8).trim
    if (!p.waitFor(40, TimeUnit.SECONDS)) {
      p.destroyForcibly()
      Left(TvosMacCheck.host + " did not answer in 40 s")
    }
    else if (p.exitValue() != 0) Left(TvosMacCheck.host + " is not reachable over ssh, or has no Homebrew sbt and Qt " +
      "(qtbase): " + said.linesIterator.toList.lastOption.getOrElse("exit " + p.exitValue()))
    else Right(())
  }

  /** Said where the Mac does not answer: not run, never passed. */
  def notRun(why: String, log: Logger): Unit = {
    val line = "qt/macExitCheck: NOT RUN: " + why + ". The layer's exit was not built for macOS nor run; run it again " +
      "where the Mac answers."
    if (sys.env.get("EVERYUI_MAC_REQUIRED").contains("1")) sys.error(line)
    log.warn(line)
  }

  private def run(command: Seq[String], log: String => Unit): Int = {
    val p = new ProcessBuilder(command *).redirectErrorStream(true).start()
    val in = new BufferedReader(new InputStreamReader(p.getInputStream, StandardCharsets.UTF_8))
    Iterator.continually(in.readLine()).takeWhile(_ != null).foreach(log)
    p.waitFor()
  }

  /** The probe's build in `stage`: qt/mac-exit, the layer's exit beside its C++, and project/ with the Scala, Scala
    * Native and sbt versions of this build (`scalaVersion`, `sbtVersion`) and the exit options for macOS. */
  def stage(root: File, stage: File, scalaVersion: String, sbtVersion: String): File = {
    IO.delete(stage)
    val probe = stage / "probe"
    IO.copyDirectory(root / "qt" / "mac-exit", probe)
    val layer = root / "qt" / "src" / "main" / "resources" / "scala-native"
    Seq("everyui_exit.cpp", "everyui_exit.h", "everyui.h")
      .foreach(n => IO.copyFile(layer / n, probe / "src" / "main" / "resources" / "scala-native" / n))
    IO.copyFile(root / "tools" / "qt-mac-exit-check.sh", stage / "qt-mac-exit-check.sh")
    def strings(s: Seq[String]) = s.map("\"" + _ + "\"").mkString("Seq(", ", ", ")")
    val (cpp, link) = QtPackages.exitOptions(os)
    IO.write(probe / "project" / "build.properties", "sbt.version=" + sbtVersion + "\n")
    IO.write(probe / "project" / "plugins.sbt",
      "addSbtPlugin(\"org.scala-native\" % \"sbt-scala-native\" % \"" + _root_.scala.scalanative.nir.Versions.current + "\")\n")
    IO.write(probe / "project" / "Probe.scala",
      s"""// written by QtMacExitCheck: this build's versions, and what EveryUIQtPlugin links a program with on macOS
         |object Probe {
         |  val scala: String = "$scalaVersion"
         |  val exitCpp: Seq[String] = ${strings(cpp)}
         |  val exitLink: Seq[String] = ${strings(link)}
         |  val library: Seq[String] = ${strings(QtPackages.cppLibrary(os))}
         |}
         |""".stripMargin)
    stage
  }

  /** The probe staged in `stage` shipped, built and run on the Mac; its logs fetched to `out`. */
  def check(stage: File, out: File, log: Logger): Unit = {
    val host = TvosMacCheck.host
    // (the Mac's own builds and logs kept, so that a probe whose sources did not change links at once)
    val rsync = Seq("rsync", "-a", "--delete", "--exclude=/probe/target", "--exclude=/probe/project/target",
      "--exclude=/probe/project/project", "--exclude=/probe/probe", "--exclude=/probe/unwrapped", "--exclude=/probe/built",
      "--exclude=/logs", "-e", ssh.mkString(" "))
    val shipped = run(ssh ++ Seq(host, "mkdir -p " + dir), log.info(_)) == 0 &&
      run(rsync ++ Seq(stage.getAbsolutePath + "/", host + ":" + dir + "/"), log.info(_)) == 0
    if (!shipped) sys.error("qt/macExitCheck: could not ship the probe to " + host + ":" + dir)
    log.info("qt/macExitCheck: building the probe and running its cases on " + host + ":" + dir)
    var lines = Vector.empty[String]
    val status = run(ssh ++ Seq(host, "cd " + dir + " && bash qt-mac-exit-check.sh"), { l => lines :+= l; log.info(l) })
    IO.delete(out)
    IO.createDirectory(out)
    run(Seq("rsync", "-a", "-e", ssh.mkString(" "), host + ":" + dir + "/logs/", out.getAbsolutePath + "/"), _ => ())
    val failed = lines.filter(_.startsWith("FAILED"))
    if (!lines.exists(_.startsWith("macExitCheck: ")))
      sys.error("qt/macExitCheck: the Mac's run ended before it finished (exit " + status + "; logs in " + out + ")")
    else if (failed.nonEmpty || status != 0)
      sys.error("qt/macExitCheck: " + failed.size + " failed on " + host + " (logs in " + out + "):\n" + failed.mkString("\n"))
    else log.info("qt/macExitCheck: passed on " + host + " (logs in " + out + ")")
  }
}
