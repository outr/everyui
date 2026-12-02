package everyui.qt

import java.io.File

/** An accessibility bus of a check's own, as a desktop's is, so nothing of it reaches the person's session: a session bus
  * (`dbus-daemon` on a socket of its own), the AT-SPI bus beside it (another), each starting no service of its own, and
  * the registry on the second (`at-spi2-registryd`), which tells an app what a reader listens for, on `display`. Each
  * process starts with an environment of its own making, every address in it given, none set in this one's. at-spi2's
  * own `at-spi-bus-launcher` is not used: run from a process in a systemd user unit it starts the bus as
  * `dbus-broker-launch --scope user`, which hands the registry's start to the person's own systemd. `env` is what an app
  * is given to find it (its session bus, the AT-SPI bus by AT_SPI_BUS_ADDRESS, which Qt and at-spi2 read first, and Qt's
  * accessibility on); `stop()` ends all three. */
class AtSpiBus(display: String, dir: File) {
  dir.mkdirs()
  // (short: a socket's path is at most 108 bytes)
  private val sockets: File = {
    val tray = new File("/data/storage/everyui-scratch/tray")
    tray.mkdirs()
    java.nio.file.Files.createTempDirectory(tray.toPath, "a11y").toFile
  }
  private val sessionPath = new File(sockets, "s").getPath
  private val a11yPath = new File(sockets, "a").getPath
  private var started = List.empty[Process]

  /** What an app is given to find the bus. */
  val env: Map[String, String] = Map(
    "DBUS_SESSION_BUS_ADDRESS" -> ("unix:path=" + sessionPath),
    "AT_SPI_BUS_ADDRESS" -> ("unix:path=" + a11yPath),
    "QT_LINUX_ACCESSIBILITY_ALWAYS_ON" -> "1")

  // a process of the bus's, its environment its own: the check's display and buses alone, its settings in `dir`
  private def start(log: String, command: String*): Process = {
    val pb = new ProcessBuilder(command*)
    val e = pb.environment()
    e.clear()
    e.put("PATH", "/usr/bin")
    e.put("HOME", dir.getAbsolutePath)
    e.put("DISPLAY", display)
    e.put("XDG_RUNTIME_DIR", sockets.getAbsolutePath)
    e.put("XDG_CONFIG_HOME", dir.getAbsolutePath)
    e.put("GSETTINGS_BACKEND", "memory")
    e.put("DBUS_SESSION_BUS_ADDRESS", env("DBUS_SESSION_BUS_ADDRESS"))
    e.put("AT_SPI_BUS_ADDRESS", env("AT_SPI_BUS_ADDRESS"))
    val p = pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(new File(dir, log))).start()
    started = p :: started
    p
  }

  // a bus at `path` that starts no service of its own (no service directories): nothing it is asked for runs but what is
  // started here (a desktop portal, a wallet, a document portal's mount, asked for by the app, would otherwise start)
  private def config(path: String): File = {
    val f = new File(path + ".conf")
    java.nio.file.Files.write(f.toPath, ("<!DOCTYPE busconfig PUBLIC " +
      "\"-//freedesktop//DTD D-Bus Bus Configuration 1.0//EN\" " +
      "\"http://www.freedesktop.org/standards/dbus/1.0/busconfig.dtd\">\n<busconfig><type>session</type>" +
      "<listen>unix:path=" + path + "</listen><auth>EXTERNAL</auth><policy context=\"default\">" +
      "<allow send_destination=\"*\" eavesdrop=\"true\"/><allow eavesdrop=\"true\"/><allow own=\"*\"/></policy>" +
      "</busconfig>\n").getBytes("UTF-8"))
    f
  }

  private def daemon(path: String): Unit = {
    val p = start("dbus.log", "dbus-daemon", "--config-file=" + config(path).getPath, "--nofork", "--nopidfile")
    val until = System.nanoTime() + 10000000000L
    while (!new File(path).exists && p.isAlive && System.nanoTime() < until) Thread.sleep(10L)
    if (!new File(path).exists) {
      stop()
      throw new IllegalStateException("no bus came up at " + path)
    }
  }

  daemon(sessionPath)
  daemon(a11yPath)
  private val registry: Process = start("registryd.log", "/usr/lib/at-spi2-registryd")

  /** The AT-SPI bus's socket, for a reader to connect to. */
  val path: String = a11yPath

  /** Whether the registry is running. */
  def registryAlive: Boolean = registry.isAlive

  /** Every process of the bus's stopped, and its sockets let go: waited for a short wait at a time (Scala Native's timed
    * `waitFor` may come back for another child). */
  def stop(): Unit = {
    started.foreach(_.destroy())
    val until = System.nanoTime() + 10000000000L
    while (started.exists(_.isAlive) && System.nanoTime() < until) Thread.sleep(20L)
    started.filter(_.isAlive).foreach(_.destroyForcibly())
    while (started.exists(_.isAlive)) Thread.sleep(20L)
    started = Nil
    removeAll(sockets)
  }

  private def removeAll(f: File): Unit = {
    Option(f.listFiles()).toList.flatten.foreach(removeAll)
    f.delete()
  }
}
