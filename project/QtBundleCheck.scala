import everyui.sbt.{QtBundle, QtLicenceGate, QtSdk}
import sbt.*
import sbt.internal.util.MessageOnlyException

import java.nio.file.Files
import java.security.MessageDigest
import scala.sys.process.*

/** The check of the Qt bundle (sbt-everyui's everyuiQtBundle): the example and the Monaco gallery, each bundled on both
  * editions, run in a podman container of a current desktop with no Qt (qt/bundle/check.Containerfile), by
  * qt/bundle/check.sh: each starts from what it carries on X11 and on Wayland, its web guest in the bundle's Qt
  * WebEngine; its file chooser is the desktop portal's; typing reaches Monaco's editor through IBus and through fcitx5.
  * Beside it the licence gate (QtLicenceGate) passes on the real bundles and fails on Qt Charts (GPL only) carried. */
object QtBundleCheck {
  private def digest(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(6).map(b => f"${b & 0xff}%02x").mkString

  /** The check's image, named for its Containerfile, made unless it is there. */
  def image(root: File, log: String => Unit): String = {
    val file = root / "qt" / "bundle" / "check.Containerfile"
    val name = "localhost/everyui-qt-bundle-check:" + digest(Files.readAllBytes(file.toPath))
    if (Process(Seq("podman", "image", "exists", name)).! != 0) {
      log("qtBundleCheck: making the image " + name + " (Arch Linux, no Qt), once")
      val made = Process(Seq("nice", "-n", "19", "podman", "build", "-t", name, "-f", file.getPath, (root / "qt" / "bundle").getPath))
        .!(ProcessLogger(log, log))
      if (made != 0) throw new MessageOnlyException("qtBundleCheck: the image " + name + " was not made")
    }
    name
  }

  /** check.sh run for each edition (`label`, the example's bundle and the Monaco gallery's), the results in `out`: the
    * lines of every check, and which failed. */
  def run(root: File, out: File, editions: Seq[(String, File, File)], java: File, log: String => Unit): Seq[String] = {
    IO.delete(out)
    out.mkdirs()
    val name = image(root, log)
    editions.flatMap { case (label, example, monaco) =>
      val container = "everyui-qt-bundle-check-" + label + "-" + ProcessHandle.current().pid()
      // the JDK, and what of it is a link out of it (a distribution's, conf/ in /etc)
      val jdk = java +: Seq("conf", "lib/security/cacerts").map(java / _).filter(_.exists).map(_.getCanonicalFile)
        .filterNot(_.getPath.startsWith(java.getCanonicalPath))
      val mounts = (Seq(root / "qt" / "bundle", root / "assets", example, monaco) ++ jdk).flatMap(d =>
        Seq("-v", d.getAbsolutePath + ":" + d.getAbsolutePath + ":ro")) ++ Seq("-v", out.getAbsolutePath + ":" + out.getAbsolutePath)
      val launcher = (b: File) => (b / b.getName).getAbsolutePath
      val command = Seq("podman", "run", "--rm", "--name", container, "--network=none", "--shm-size=1g",
        "-e", "JAVA_HOME=" + java.getAbsolutePath) ++ mounts ++ Seq(name, "bash",
        (root / "qt" / "bundle" / "check.sh").getAbsolutePath, out.getAbsolutePath, label, launcher(example),
        launcher(monaco), (root / "assets").getAbsolutePath)
      log("qtBundleCheck: " + label)
      val code = try Process(Seq("nice", "-n", "19") ++ command).!(ProcessLogger(log, log))
        finally Process(Seq("podman", "rm", "-f", "-t", "0", container)).!(ProcessLogger(_ => (), _ => ()))
      val results = out / (label + ".results")
      val lines = if (results.isFile) IO.readLines(results) else Seq("FAILED " + label + ": no results (exit " + code + ")")
      lines.foreach(l => log(label + ": " + l))
      lines.filter(_.startsWith("FAILED")).map(label + ": " + _)
    }
  }

  /** A bundle's size unpacked, and as its .tar.gz beside it. */
  def sizes(bundle: File): String = {
    val unpacked = everyui.sbt.QtFiles.size(bundle)
    val archive = new File(bundle.getParentFile, bundle.getName + ".tar.gz")
    QtBundle.mb(unpacked) + " unpacked, " + QtBundle.mb(archive.length()) + " as " + archive.getName
  }

  /** What a bundle took from Qt, by its LICENSES/INDEX.txt. */
  def taken(bundle: File): Seq[String] = IO.readLines(bundle / "LICENSES" / "INDEX.txt")
    .filter(l => Seq("lib/", "plugins/", "libexec/", "resources/", "translations/").exists(l.startsWith))

  /** The licence gate on `bundles` (each one's files taken from Qt, by their place in `prefix`): it passes on each, and
    * fails on Qt Charts (GPL only, fetched with Qt's base into a cache of its own) and for Charts alone, not for what
    * Charts needs of Qt's base. */
  def gate(cache: File, version: String, prefix: File, bundles: Seq[(String, Seq[String])], log: String => Unit): Seq[String] = {
    val real = bundles.flatMap { case (label, taken) =>
      val problems = QtLicenceGate.problems(prefix, taken)
      log("qtBundleCheck: the licence gate on " + label + "'s " + taken.size + " files of Qt's: " +
        (if (problems.isEmpty) "passes" else problems.mkString("; ")))
      problems.map(label + ": the gate fails: " + _)
    }
    val gpl = QtSdk.fetch(new File(cache, "gate-check"), version, Seq("qtbase", "icu", "qtcharts"), log)
    val charts = new File(gpl, "lib/libQt6Charts.so.6")
    val (needed, _) = QtBundle.libraries(gpl, Seq(charts))
    val withCharts = ("libQt6Charts.so.6" +: needed).map(n => QtBundle.real(gpl, "lib/" + n))
    val problems = QtLicenceGate.problems(gpl, withCharts)
    log("qtBundleCheck: the licence gate on Qt Charts and what it needs (" + withCharts.mkString(", ") + "): " +
      (if (problems.isEmpty) "passes" else "fails: " + problems.mkString("; ")))
    real ++ (if (problems.isEmpty) Seq("the licence gate passed Qt Charts (GPL only)")
      else problems.filterNot(_.contains("Charts")).map("the gate fails on more than Qt Charts: " + _))
  }
}
