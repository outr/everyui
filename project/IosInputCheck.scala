import sbt.*

import java.io.{BufferedReader, InputStreamReader}
import java.nio.charset.StandardCharsets

/** An iPhone's own text fields, typed into (tvos/iosInputCheck): the example as `tvos/emitSwift` emits it (the same
  * Swift, its iOS branches compiled for the iPhone: `Platform.nativeInput`, FieldBox) shipped to the Mac by rsync with
  * swift/uitest-ios's UI tests, built there with Xcode's swiftc for the iPhone simulator (tvos/iosWebCheck's binary
  * taken where it was built from the same Swift), and run headless in a simulator of its own by
  * tools/ios-input-check.sh: demo=fields (FieldsDemo) tapped, typed into and read through XCTest, a step at a time,
  * the app's console read after each: the keyboard up and in the field, the words the app's, the caret, Return as a
  * TextInput's submit and as a DeviceField's action, an email address's keyboard, a hidden PIN on the number pad, the
  * app's `focusInput` both ways, an input method's marked words (through the app's drive), and a box of lines under the
  * keyboard brought above it. The Mac is TvosMacCheck's (`EVERYUI_MAC`, default `mbp`); where it does not answer the
  * check is not run and says so, EVERYUI_MAC_REQUIRED=1 making that a failure. An Apple TV's fields staying the
  * platform's keyboard's is tvos/macCheck's (demo=fields there). */
object IosInputCheck {
  /** Where on the Mac, from its home: beside tvos/iosWebCheck's, whose binary it takes where it is the same. */
  val dir: String = "everyui-builds/ios-input-check"
  /** How long the app has to start and say what it has. */
  val seconds: Int = 60

  private val ssh: Seq[String] = Seq("ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=10", "-o", "VisualHostKey=no")

  /** Said where the Mac does not answer: not run, never passed. */
  def notRun(why: String, log: Logger): Unit = {
    val line = "tvos/iosInputCheck: NOT RUN: " + why + ". The app was not built for iOS nor typed into; run it again " +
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

  /** The app in `swift` (tvos/emitSwift's out-swift) and the UI tests shipped, built for the iPhone simulator and run
    * on the Mac; its logs fetched to `out`. */
  def check(swift: File, root: File, out: File, log: Logger): Unit = {
    val host = TvosMacCheck.host
    val rsync = Seq("rsync", "-a", "--delete", "-e", ssh.mkString(" "))
    val shipped = run(ssh ++ Seq(host, "mkdir -p " + dir), log.info(_)) == 0 &&
      run(rsync ++ Seq(swift.getAbsolutePath + "/", host + ":" + dir + "/src/"), log.info(_)) == 0 &&
      run(rsync ++ Seq((root / "swift" / "uitest-ios").getAbsolutePath + "/", host + ":" + dir + "/uitest-ios/"),
        log.info(_)) == 0 &&
      run(Seq("rsync", "-a", "-e", ssh.mkString(" "), (root / "tools" / "ios-input-check.sh").getAbsolutePath,
        (root / "tools" / "vlckit.sh").getAbsolutePath, host + ":" + dir + "/"), log.info(_)) == 0
    if (!shipped) sys.error("tvos/iosInputCheck: could not ship the app to " + host + ":" + dir)
    log.info("tvos/iosInputCheck: building for the iPhone simulator and typing into demo=fields on " + host + ":" + dir)
    var lines = Vector.empty[String]
    val status = run(ssh ++ Seq(host, "cd " + dir + " && bash ios-input-check.sh " + seconds),
      { l => lines :+= l; log.info(l) })
    IO.delete(out)
    IO.createDirectory(out)
    run(rsync ++ Seq(host + ":" + dir + "/logs/", out.getAbsolutePath + "/"), _ => ())
    val failed = lines.filter(_.startsWith("FAILED"))
    if (!lines.exists(_.startsWith("iosInputCheck: ")))
      sys.error("tvos/iosInputCheck: the Mac's run ended before it finished (exit " + status + "; logs in " + out + ")")
    else if (failed.nonEmpty || status != 0)
      sys.error("tvos/iosInputCheck: " + failed.size + " failed on " + host + " (logs in " + out + "):\n" +
        failed.mkString("\n"))
    else log.info("tvos/iosInputCheck: passed on " + host + " (logs in " + out + ")")
  }
}
