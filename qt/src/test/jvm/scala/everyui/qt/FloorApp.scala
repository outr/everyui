package everyui.qt

import java.io.File

/** The example as a program in the floor's own container (qt/jvm/floor.Containerfile, Ubuntu 24.04's Qt 6.4.2, the image
  * the JVM edition's libraries are built in), for a spec of the oldest Qt the backend supports (QtFloorAccessSpec,
  * QtFloorEmojiSpec): the app runs on the spec's JVM (mounted, with the class path and the libraries, at their own
  * paths), as the person whose files they are, with no network, and the container goes with the run. */
object FloorApp {
  /** The image, as the build names it (Test / envVars). */
  def image: String = sys.env.getOrElse("EVERYUI_QT_FLOOR_IMAGE",
    throw new IllegalStateException("EVERYUI_QT_FLOOR_IMAGE names no image: the build sets it (Test / envVars)"))

  // the directories the app reads (its JVM, its class path, the libraries, the assets), each mounted where it is: the
  // first three parts of each path and of its real one (an output kept in the build's shared cache is a link into it)
  private def mounts(paths: Seq[String]): List[String] = {
    def top(p: java.nio.file.Path): Option[String] = {
      val a = p.toAbsolutePath.normalize
      if (a.getNameCount < 3) None else Some("/" + a.subpath(0, 3).toString)
    }
    val all = paths.flatMap { s =>
      val p = java.nio.file.Paths.get(s)
      top(p).toList ++ (try top(p.toRealPath()).toList catch { case _: java.io.IOException => Nil })
    }.distinct.filterNot(_.startsWith("/tmp"))
    all.filterNot(t => all.exists(o => o != t && t.startsWith(o + "/"))).toList.sorted
  }

  // what the app's environment is given inside, from what QtOnDisplay and the bus give it outside (no AT-SPI bus
  // address: AtSpiLauncher)
  private val passed = List("DISPLAY", "QT_QPA_PLATFORM", "QT_SCALE_FACTOR", "EVERYUI_QT_RENDERER",
    "DBUS_SESSION_BUS_ADDRESS", "QT_LINUX_ACCESSIBILITY_ALWAYS_ON", "XDG_CONFIG_HOME",
    "XDG_DATA_HOME", "XDG_CACHE_HOME", "XDG_RUNTIME_DIR")

  /** The example in the floor's container: podman with the person's own storage and runtime directory (not the run's
    * settings, which the specs' environment moves), no bus of anyone's (cgroupfs, no events), no image pulled, and the
    * app's environment passed in by name. */
  def command(name: String): Seq[String] = {
    val example = SpecApps.example
    val classpath = example.dropWhile(_ != "-cp").drop(1).headOption.getOrElse("").split(':').toSeq
    val java = new File(System.getProperty("java.home")).getCanonicalPath
    val lib = System.getProperty("everyui.qt.lib")
    val read = mounts(classpath ++ Seq(java, lib, QtOnDisplay.assets, new File(".").getAbsolutePath))
    // (the run's directory and the bus's sockets are written to; the rest is only read)
    val written = List(new File(".").getAbsoluteFile.toPath.normalize.toString, "/data/storage/everyui-scratch/tray")
    val uid = new com.sun.security.auth.module.UnixSystem().getUid
    val script = "exec env -u DBUS_SESSION_BUS_ADDRESS -u AT_SPI_BUS_ADDRESS -u XDG_CONFIG_HOME -u XDG_DATA_HOME " +
      "-u XDG_CACHE_HOME XDG_RUNTIME_DIR=/run/user/" + uid +
      " podman --cgroup-manager=cgroupfs --events-backend=none run --rm --pull=never --name " + name +
      " --userns=keep-id --network=none --shm-size=1g -e QTWEBENGINE_DISABLE_SANDBOX=1 " +
      passed.map(v => "-e " + v + "=\"$" + v + "\"").mkString(" ") + " " +
      read.map(m => "-v " + m + ":" + m + (if (written.exists(w => w == m || w.startsWith(m + "/"))) "" else ":ro"))
        .mkString(" ") + " -v /tmp:/tmp " + image + " " +
      (java + "/bin/java") + " " + example.drop(1).map(a => "'" + a.replace("'", "'\\''") + "'").mkString(" ") + " \"$@\""
    Seq("sh", "-c", script, "sh")
  }

  /** The container `name` let go (a run that ended badly leaves it). */
  def remove(name: String): Unit =
    new ProcessBuilder("podman", "rm", "-f", "-t", "0", name).redirectErrorStream(true)
      .redirectOutput(new File("/dev/null")).start().waitFor()
}
