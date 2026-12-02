package everyui.tray

import java.io.File

/** A session bus of a spec's own that reaches nothing of the person's: `dbus-daemon` on a socket in the scratch
  * directory, with a configuration of no service directories (nothing it is asked for is started: no notification
  * daemon, no portal, no wallet), started with an environment of its own making (no DISPLAY, no WAYLAND_DISPLAY, no
  * HOME of the person's, no session bus but its own). Its socket's path is passed to what the spec checks explicitly
  * (`DesktopNotices.busPath`, `Tray.busPath`), never through an environment variable set at run time. `stop()` ends it. */
class QuietBus {
  // (short: a socket's path is at most 108 bytes)
  private val dir: File = {
    val tray = new File("/data/storage/everyui-scratch/tray")
    tray.mkdirs()
    java.nio.file.Files.createTempDirectory(tray.toPath, "quiet").toFile
  }
  val path: String = new File(dir, "s").getPath

  private val config: File = {
    val f = new File(dir, "bus.conf")
    java.nio.file.Files.write(f.toPath, ("<!DOCTYPE busconfig PUBLIC " +
      "\"-//freedesktop//DTD D-Bus Bus Configuration 1.0//EN\" " +
      "\"http://www.freedesktop.org/standards/dbus/1.0/busconfig.dtd\">\n<busconfig><type>session</type>" +
      "<listen>unix:path=" + path + "</listen><auth>EXTERNAL</auth><policy context=\"default\">" +
      "<allow send_destination=\"*\" eavesdrop=\"true\"/><allow eavesdrop=\"true\"/><allow own=\"*\"/></policy>" +
      "</busconfig>\n").getBytes("UTF-8"))
    f
  }

  private val process: Process = {
    val pb = new ProcessBuilder("dbus-daemon", "--config-file=" + config.getPath, "--nofork", "--nopidfile")
    val e = pb.environment()
    e.clear()
    e.put("PATH", "/usr/bin")
    e.put("HOME", dir.getAbsolutePath)
    e.put("XDG_RUNTIME_DIR", dir.getAbsolutePath)
    e.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=" + path)
    pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(new File(dir, "dbus.log"))).start()
  }

  // until its socket is there to connect to
  locally {
    val until = System.nanoTime() + 10000000000L
    while (!new File(path).exists && process.isAlive && System.nanoTime() < until) Thread.sleep(10L)
    if (!new File(path).exists) {
      stop()
      throw new IllegalStateException("no bus came up at " + path)
    }
  }

  /** A connection to it, its messages handled on the thread that reads them. */
  def connect(): DBusConnection = DBusConnection.open(path, f => f()).getOrElse(throw new IllegalStateException(
    "no connection to the spec's bus at " + path))

  /** Ended, waited for a short wait at a time (Scala Native's timed `waitFor` may come back for another child), and
    * its directory removed. */
  def stop(): Unit = {
    process.destroy()
    val until = System.nanoTime() + 10000000000L
    while (process.isAlive && System.nanoTime() < until) Thread.sleep(20L)
    if (process.isAlive) process.destroyForcibly()
    Option(dir.listFiles()).toList.flatten.foreach(_.delete())
    dir.delete()
  }
}
