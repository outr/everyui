package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import scala.sys.process.*

/** The podman image the Qt bundle is made in (QtBundle): Ubuntu 24.04 LTS with a compiler, CMake and the development
  * files Qt's own CMake packages ask for, and no Qt of its own, so nothing can be built against any Qt but the bundled
  * one. In it Qt's archives are unpacked (bsdtar, which keeps their links), the JVM edition's libraries are built
  * against the bundled Qt (QtNatives), and fcitx5's Qt 6 plugin from its sources (Fcitx5Qt). The image is named for
  * what it is made from, so a change to it makes a new one; made the first time it is wanted and kept. */
object QtBundleImage {
  val containerfile: String =
    """FROM docker.io/library/ubuntu:24.04
      |RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
      |    g++ make cmake ninja-build pkgconf binutils patchelf libarchive-tools zstd xz-utils ca-certificates \
      |    extra-cmake-modules libxkbcommon-dev libxcb1-dev libx11-dev libgl-dev libegl-dev libvulkan-dev \
      |    libfontconfig-dev libfreetype-dev libglib2.0-dev libdbus-1-dev libwayland-dev \
      | && rm -rf /var/lib/apt/lists/*
      |""".stripMargin

  /** The image's name, its tag a digest of the Containerfile. */
  val image: String = "localhost/everyui-qt-bundle:" + digest(containerfile)

  /** Runs a command (its words) in the container, answering its exit code and what it printed. */
  type Shell = Seq[String] => (Int, String)

  /** Whether podman is here. */
  def podman: Boolean = scala.util.Try(Process(Seq("podman", "--version")).!!).isSuccess

  /** The image, made unless it is there (its Containerfile written in `work` for the build, and taken away after). */
  def ensure(work: File, log: String => Unit): Unit = synchronized {
    if (!podman) throw new IllegalStateException("The Qt bundle is made in a podman container (Ubuntu 24.04, without " +
      "Qt): install podman (rootless)")
    if (Process(Seq("podman", "image", "exists", image)).! != 0) {
      log("QtBundle: making the image " + image + " (Ubuntu 24.04, g++, CMake; no Qt), once")
      val dir = new File(work, "image-" + System.nanoTime())
      dir.mkdirs()
      try {
        val file = new File(dir, "Containerfile")
        Files.write(file.toPath, containerfile.getBytes("UTF-8"))
        val made = Process(Seq("nice", "-n", "19", "podman", "build", "-t", image, "-f", file.getPath, dir.getPath))
          .!(ProcessLogger(log, log))
        if (made != 0) throw new IllegalStateException("QtBundle: the image " + image + " was not made (podman build)")
      } finally {
        new File(dir, "Containerfile").delete()
        dir.delete()
      }
    }
  }

  /** `f` with a container of the image, each of `readOnly` and `writable` mounted at its own path (so a path means the
    * same inside as out), no network, and the environment `env`; the container is removed after. */
  def withContainer[A](work: File, readOnly: Seq[File], writable: Seq[File], env: Map[String, String], log: String => Unit)
                      (f: Shell => A): A = {
    ensure(work, log)
    writable.foreach(_.mkdirs())
    val name = "everyui-qt-bundle-" + ProcessHandle.current().pid() + "-" + System.nanoTime()
    val mounts = readOnly.distinct.flatMap(d => Seq("-v", d.getAbsolutePath + ":" + d.getAbsolutePath + ":ro")) ++
      writable.distinct.flatMap(d => Seq("-v", d.getAbsolutePath + ":" + d.getAbsolutePath))
    val started = Process(Seq("podman", "run", "-d", "--rm", "--name", name, "--network=none") ++
      mounts ++ Seq(image, "sleep", "infinity")).!(ProcessLogger(_ => (), log))
    if (started != 0) throw new IllegalStateException("QtBundle: the container " + name + " did not start")
    try {
      val vars = env.toSeq.sortBy(_._1).flatMap { case (k, v) => Seq("-e", k + "=" + v) }
      f(command => QtNatives.local(Seq("nice", "-n", "19", "podman", "exec") ++ vars ++ Seq(name) ++ command))
    } finally Process(Seq("podman", "rm", "-f", "-t", "0", name)).!(ProcessLogger(_ => (), _ => ()))
  }

  /** `command` run by `shell`, its output answered; throws, with what it said, where it fails. */
  def run(shell: Shell, command: Seq[String]): String = {
    val (code, said) = shell(command)
    if (code != 0) throw new IllegalStateException("QtBundle: " + command.mkString(" ") + " failed (" + code + "):\n" + said)
    said
  }

  private def digest(s: String): String =
    MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")).take(6).map(b => f"${b & 0xff}%02x").mkString
}
