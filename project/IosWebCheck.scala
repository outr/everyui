import sbt.*

import java.io.{BufferedReader, InputStreamReader}
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/** A sandboxed WebView's page on iOS, run (tvos/iosWebCheck): the example as `tvos/emitSwift` emits it (the same
  * Swift, its iOS branches compiled for the iPhone) shipped to the Mac by rsync, built there with Xcode's swiftc for the
  * iPhone simulator, and run headless in a simulator of its own by tools/ios-web-check.sh: demo=webview's sandboxed
  * page heard (`--hear=1`), its origin `null` and its parent, cookies and storage blocked with "allow-scripts", and
  * with "allow-same-origin" beside it an origin of its address's, its parent still out of reach (the framing of
  * 6c5730f8, which no iOS app had run). The Mac is TvosMacCheck's (`EVERYUI_MAC`, default `mbp`: the command line only,
  * low priority, everything under ~/everyui-builds); where it does not answer the check is not run and says so,
  * EVERYUI_MAC_REQUIRED=1 making that a failure. */
object IosWebCheck {
  /** Where on the Mac, from its home. */
  val dir: String = "everyui-builds/ios-web-check"
  /** How long a page has to be heard. */
  val seconds: Int = 60

  private val ssh: Seq[String] = Seq("ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=10", "-o", "VisualHostKey=no")

  /** Whether the Mac answers over ssh with the iPhone simulator's SDK; why not, where it does not. */
  def reachable(): Either[String, Unit] = {
    val p = new ProcessBuilder((ssh ++ Seq(TvosMacCheck.host, "xcrun --sdk iphonesimulator --show-sdk-version")) *)
      .redirectErrorStream(true).start()
    val said = new String(p.getInputStream.readAllBytes(), StandardCharsets.UTF_8).trim
    if (!p.waitFor(40, TimeUnit.SECONDS)) {
      p.destroyForcibly()
      Left(TvosMacCheck.host + " did not answer in 40 s")
    }
    else if (p.exitValue() != 0) Left(TvosMacCheck.host + " is not reachable over ssh, or has no iOS simulator SDK: " +
      said.linesIterator.toList.lastOption.getOrElse("exit " + p.exitValue()))
    else Right(())
  }

  /** Said where the Mac does not answer: not run, never passed. */
  def notRun(why: String, log: Logger): Unit = {
    val line = "tvos/iosWebCheck: NOT RUN: " + why + ". The app was not built for iOS nor run; run it again where the " +
      "Mac answers."
    if (sys.env.get("EVERYUI_MAC_REQUIRED").contains("1")) sys.error(line)
    log.warn(line)
  }

  private def run(command: Seq[String], log: String => Unit): Int = {
    val p = new ProcessBuilder(command *).redirectErrorStream(true).start()
    val in = new BufferedReader(new InputStreamReader(p.getInputStream, StandardCharsets.UTF_8))
    Iterator.continually(in.readLine()).takeWhile(_ != null).foreach(log)
    p.waitFor()
  }

  /** The app in `swift` (tvos/emitSwift's out-swift) shipped, built for the iPhone simulator and run on the Mac; its
    * logs fetched to `out`. */
  def check(swift: File, root: File, out: File, log: Logger): Unit = {
    val host = TvosMacCheck.host
    val rsync = Seq("rsync", "-a", "--delete", "-e", ssh.mkString(" "))
    val shipped = run(ssh ++ Seq(host, "mkdir -p " + dir), log.info(_)) == 0 &&
      run(rsync ++ Seq(swift.getAbsolutePath + "/", host + ":" + dir + "/src/"), log.info(_)) == 0 &&
      run(Seq("rsync", "-a", "-e", ssh.mkString(" "), (root / "tools" / "ios-web-check.sh").getAbsolutePath,
        (root / "tools" / "vlckit.sh").getAbsolutePath, host + ":" + dir + "/"), log.info(_)) == 0
    if (!shipped) sys.error("tvos/iosWebCheck: could not ship the app to " + host + ":" + dir)
    log.info("tvos/iosWebCheck: building for the iPhone simulator and running on " + host + ":" + dir)
    var lines = Vector.empty[String]
    val status = run(ssh ++ Seq(host, "cd " + dir + " && bash ios-web-check.sh " + seconds),
      { l => lines :+= l; log.info(l) })
    IO.delete(out)
    IO.createDirectory(out)
    run(rsync ++ Seq(host + ":" + dir + "/logs/", out.getAbsolutePath + "/"), _ => ())
    val failed = lines.filter(_.startsWith("FAILED"))
    if (!lines.exists(_.startsWith("iosWebCheck: ")))
      sys.error("tvos/iosWebCheck: the Mac's run ended before it finished (exit " + status + "; logs in " + out + ")")
    else if (failed.nonEmpty || status != 0)
      sys.error("tvos/iosWebCheck: " + failed.size + " failed on " + host + " (logs in " + out + "):\n" + failed.mkString("\n"))
    else log.info("tvos/iosWebCheck: passed on " + host + " (logs in " + out + ")")
  }
}
