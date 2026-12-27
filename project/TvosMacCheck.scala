import sbt.*

import java.io.{BufferedReader, InputStreamReader}
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/** The tvOS app built and run on a Mac (tvos/macCheck): the example app as `tvos/emitSwift` emits it shipped to the
  * Mac by rsync, built there with Xcode's swiftc for the Apple TV simulator, and run headless in a simulator of its own
  * by tools/tvos-mac-check.sh: roku/demoCheck's demos (RokuDemos.demos), the lifecycle (an address handed to another
  * app, Home, the app switcher), servers held to a key and what is kept sealed (swift/pincheck, demo=pinned and
  * demo=sealed) and what VoiceOver reads (demo=speech, through XCTest's accessibility tree). Linux has no swiftc, so nothing else compiles the Swift runtime.
  *
  * The Mac is `EVERYUI_MAC` (default `mbp`, Matt's: the command line only, low priority, everything under
  * ~/everyui-builds). Where it does not answer, the check is not run and says so ("NOT RUN") rather than passing;
  * EVERYUI_MAC_REQUIRED=1 makes that a failure. */
object TvosMacCheck {
  val host: String = sys.env.getOrElse("EVERYUI_MAC", "mbp")
  /** Where on the Mac, from its home. */
  val dir: String = "everyui-builds/tvos-mac-check"
  /** How long each demo runs before it is stopped. */
  val seconds: Int = 12

  private val ssh: Seq[String] = Seq("ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=10", "-o", "VisualHostKey=no")

  /** Whether the Mac answers over ssh with Xcode's tools; why not, where it does not. */
  def reachable(): Either[String, Unit] = {
    val p = new ProcessBuilder((ssh ++ Seq(host, "xcrun --sdk appletvsimulator --show-sdk-version")) *)
      .redirectErrorStream(true).start()
    val said = new String(p.getInputStream.readAllBytes(), StandardCharsets.UTF_8).trim
    if (!p.waitFor(40, TimeUnit.SECONDS)) {
      p.destroyForcibly()
      Left(host + " did not answer in 40 s")
    }
    else if (p.exitValue() != 0) Left(host + " is not reachable over ssh, or has no tvOS simulator SDK: " +
      said.linesIterator.toList.lastOption.getOrElse("exit " + p.exitValue()))
    else Right(())
  }

  /** Said where the Mac does not answer: not run, never passed. */
  def notRun(why: String, log: Logger): Unit = {
    val line = "tvos/macCheck: NOT RUN: " + why + ". The Swift was not compiled and the app not run; run it again " +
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

  /** The app in `swift` (tvos/emitSwift's out-swift) shipped, built and run on the Mac; its logs fetched to `out`. */
  def check(swift: File, root: File, out: File, log: Logger): Unit = {
    val rsync = Seq("rsync", "-a", "--delete", "-e", ssh.mkString(" "))
    val shipped = run(ssh ++ Seq(host, "mkdir -p " + dir), log.info(_)) == 0 &&
      run(rsync ++ Seq(swift.getAbsolutePath + "/", host + ":" + dir + "/src/"), log.info(_)) == 0 &&
      run(rsync ++ Seq((root / "swift" / "uitest").getAbsolutePath + "/", host + ":" + dir + "/uitest/"), log.info(_)) == 0 &&
      run(rsync ++ Seq((root / "swift" / "pincheck").getAbsolutePath + "/", host + ":" + dir + "/pincheck/"), log.info(_)) == 0 &&
      run(Seq("rsync", "-a", "-e", ssh.mkString(" "), (root / "tools" / "tvos-mac-check.sh").getAbsolutePath,
        (root / "tools" / "vlckit.sh").getAbsolutePath, host + ":" + dir + "/"), log.info(_)) == 0
    if (!shipped) sys.error("tvos/macCheck: could not ship the app to " + host + ":" + dir)
    val demos = RokuDemos.demos.map(d => if (d.isEmpty) "default" else d)
    log.info("tvos/macCheck: building and running on " + host + ":" + dir + " (" + demos.size + " demos, " + seconds +
      " s each)")
    var lines = Vector.empty[String]
    val status = run(ssh ++ Seq(host, "cd " + dir + " && bash tvos-mac-check.sh " + seconds + " " + demos.mkString(" ")),
      { l => lines :+= l; log.info(l) })
    IO.delete(out)
    IO.createDirectory(out)
    run(rsync ++ Seq(host + ":" + dir + "/logs/", out.getAbsolutePath + "/"), _ => ())
    val failed = lines.filter(_.startsWith("FAILED"))
    if (!lines.exists(_.startsWith("macCheck: ")))
      sys.error("tvos/macCheck: the Mac's run ended before it finished (exit " + status + "; logs in " + out + ")")
    else if (failed.nonEmpty || status != 0)
      sys.error("tvos/macCheck: " + failed.size + " failed on " + host + " (logs in " + out + "):\n" + failed.mkString("\n"))
    else log.info("tvos/macCheck: passed on " + host + " (logs in " + out + ")")
  }
}
