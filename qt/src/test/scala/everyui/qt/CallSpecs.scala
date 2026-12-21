package everyui.qt

import java.io.File

/** What the call specs (QtCallSpec, QtCallScreenSpec) share: a directory of a run's own, emptied, and the environment
  * the app runs in (built from nothing, QtOnDisplay's `scratch`): Chromium's fake camera and microphone (hearing
  * `tone`), its sound muted, the loopback let into WebRTC (where the spec's LiveKit is), no sound server, no bus but
  * `bus`, its settings in `dir`; and a spell in which the app does not run at all (`frozen`). */
object CallSpecs {
  /** What the fake microphone hears, over and over: a steady tone, loud enough that the room says whoever sends it is
    * speaking (Chromium's own fake sound is a short beep a second, which a room heard now and then). */
  def tone(dir: File): File = {
    val f = new File(dir, "tone.wav")
    if (!f.isFile) {
      dir.mkdirs()
      val rate = 48000
      val out = java.nio.ByteBuffer.allocate(44 + rate * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
      out.put("RIFF".getBytes("US-ASCII")).putInt(36 + rate * 4).put("WAVEfmt ".getBytes("US-ASCII"))
        .putInt(16).putShort(1.toShort).putShort(1.toShort).putInt(rate).putInt(rate * 2).putShort(2.toShort)
        .putShort(16.toShort).put("data".getBytes("US-ASCII")).putInt(rate * 4)
      (0 until rate * 2).foreach(i => out.putShort((math.sin(2 * math.Pi * 440 * i / rate) * 16000).toShort))
      java.nio.file.Files.write(f.toPath, out.array())
    }
    f
  }

  /** The processes of the app whose command line holds `mark`, and all theirs (Qt WebEngine's, which hold the call's
    * page, its sound and its pictures), stopped for `seconds` and let go on: a spell in which the program does not run at
    * all, as a machine whose memory is short (its pages read back from swap, a slice held at its limit) gives one. */
  def frozen(mark: String, seconds: Int): Unit = {
    val all = family(QtOnDisplay.holding(mark))
    signal("STOP", all)
    try Thread.sleep(seconds * 1000L) finally signal("CONT", all)
  }

  // `pids` and every process under them, by /proc's parents
  private def family(pids: List[Long]): List[Long] = {
    val parents = Option(new File("/proc").listFiles()).toList.flatten.filter(_.getName.forall(_.isDigit)).flatMap { p =>
      try {
        val stat = new String(java.nio.file.Files.readAllBytes(new File(p, "stat").toPath), "UTF-8")
        stat.substring(stat.lastIndexOf(')') + 2).split(' ').lift(1).flatMap(_.toLongOption).map(p.getName.toLong -> _)
      } catch { case _: Throwable => None }
    }
    var found = pids.toSet
    var more = true
    while (more) {
      val next = found ++ parents.collect { case (child, parent) if found.contains(parent) => child }
      more = next.size > found.size
      found = next
    }
    found.toList
  }

  private def signal(name: String, pids: List[Long]): Unit = if (pids.nonEmpty)
    new ProcessBuilder(("kill" :: ("-" + name) :: pids.map(_.toString))*).start()
      .waitFor(10L, java.util.concurrent.TimeUnit.SECONDS)

  def fresh(dir: File): File = {
    def remove(f: File): Unit = {
      Option(f.listFiles()).toList.flatten.foreach(remove)
      f.delete()
    }
    remove(dir)
    dir.mkdirs()
    dir
  }

  // (`--disable-audio-output`: no sound device opened at all. With the sound servers named away below, Chromium's audio
  // process now and then never came back from opening ALSA's default, and until its own watchdog ended it, minutes on,
  // no camera went live and no level was heard)
  def env(dir: File, bus: String = "unix:path=/nonexistent/everyui-call-spec-bus"): Map[String, String] = Map(
    "QTWEBENGINE_CHROMIUM_FLAGS" -> ("--use-fake-device-for-media-stream --mute-audio --disable-audio-output " +
      "--allow-loopback-in-peer-connection " +
      "--use-file-for-fake-audio-capture=" + tone(dir).getAbsolutePath),
    "PULSE_SERVER" -> "unix:/nonexistent/everyui-call-spec-pulse",
    "PIPEWIRE_REMOTE" -> "/nonexistent/everyui-call-spec-pipewire",
    "DBUS_SESSION_BUS_ADDRESS" -> bus,
    "XDG_CONFIG_HOME" -> dir.getAbsolutePath, "XDG_DATA_HOME" -> dir.getAbsolutePath,
    "XDG_CACHE_HOME" -> dir.getAbsolutePath)
}
