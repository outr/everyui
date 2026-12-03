package everyui.qt

import java.io.File

/** What the call specs (QtCallSpec, QtCallScreenSpec) share: a directory of a run's own, emptied, and the environment
  * the app runs in (built from nothing, QtOnDisplay's `scratch`): Chromium's fake camera and microphone (hearing
  * `tone`), its sound muted, the loopback let into WebRTC (where the spec's LiveKit is), no sound server, no bus but
  * `bus`, its settings in `dir`. */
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

  def fresh(dir: File): File = {
    def remove(f: File): Unit = {
      Option(f.listFiles()).toList.flatten.foreach(remove)
      f.delete()
    }
    remove(dir)
    dir.mkdirs()
    dir
  }

  def env(dir: File, bus: String = "unix:path=/nonexistent/everyui-call-spec-bus"): Map[String, String] = Map(
    "QTWEBENGINE_CHROMIUM_FLAGS" -> ("--use-fake-device-for-media-stream --mute-audio --allow-loopback-in-peer-connection " +
      "--use-file-for-fake-audio-capture=" + tone(dir).getAbsolutePath),
    "PULSE_SERVER" -> "unix:/nonexistent/everyui-call-spec-pulse",
    "PIPEWIRE_REMOTE" -> "/nonexistent/everyui-call-spec-pipewire",
    "DBUS_SESSION_BUS_ADDRESS" -> bus,
    "XDG_CONFIG_HOME" -> dir.getAbsolutePath, "XDG_DATA_HOME" -> dir.getAbsolutePath,
    "XDG_CACHE_HOME" -> dir.getAbsolutePath)
}
