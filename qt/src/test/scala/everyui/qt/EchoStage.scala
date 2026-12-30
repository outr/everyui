package everyui.qt

import java.io.File
import java.nio.file.{Files, StandardCopyOption}
import java.util.concurrent.TimeUnit

/** A desktop's sound of a spec's own, and nothing of the person's (qt/src/test/resources/everyui-echo-stage.sh, which
  * tools/qt-echo runs too): PipeWire with WirePlumber's policy and no sound card, camera, Bluetooth or bus, speakers and
  * a microphone that are its null devices, and PulseAudio's door to it (pipewire-pulse) for Qt Multimedia. What is put
  * into the microphone is all it hears.
  *
  * One process here, as ScreenCastStage's, and what is done on it handed to that in files (`ask`). `available` where
  * PipeWire, WirePlumber and pipewire-pulse are here. */
class EchoStage(dir: File) {
  private val log = new File(dir, "stage.log")
  private var shell: Option[Process] = None
  private var asked = 0

  private def read(f: File): String = if (f.isFile) new String(Files.readAllBytes(f.toPath), "UTF-8") else ""
  private def pids: Seq[Long] = shell.toSeq.map(_.pid())

  /** Whether it all runs. */
  val available: Boolean = {
    dir.mkdirs()
    val script = Seq("qt/src/test/resources", "src/test/resources", "../qt/src/test/resources")
      .map(d => new File(d, "everyui-echo-stage.sh")).find(_.isFile)
    script.nonEmpty && {
      val pb = new ProcessBuilder("bash", script.get.getAbsolutePath, dir.getAbsolutePath)
      pb.environment().clear()
      pb.environment().put("PATH", "/usr/bin:/bin")
      pb.environment().put("LANG", "C.UTF-8")
      pb.redirectErrorStream(true).redirectOutput(log)
      shell = Some(pb.start())
      Progress.until(pids, 120.0)(read(log).contains("stage "))
      read(log).contains("stage ready")
    }
  }

  /** What it said where it does not run. */
  def why: String = read(log).trim

  // its runtime directory, short as a socket's path is
  private lazy val runtime: String =
    read(log).linesIterator.find(_.startsWith("stage ready ")).map(_.drop("stage ready ".length).trim).getOrElse("")

  /** A program's environment besides QtOnDisplay's: this sound, and no other (no ALSA device named at all). */
  def env: Map[String, String] = Map("PIPEWIRE_REMOTE" -> (runtime + "/pipewire-0"),
    "PULSE_SERVER" -> ("unix:" + runtime + "/pulse/native"), "ALSA_CONFIG_PATH" -> "/dev/null",
    "DBUS_SYSTEM_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-echo-spec-bus")

  /** `command` run on it (its own functions: `device`, `unplug`, `room`, `play`, `say`, `hush`), and what that said. */
  def ask(command: String): String = {
    asked += 1
    val whole = new File(dir, "asking")
    Files.write(whole.toPath, (command + "\n").getBytes("UTF-8"))
    Files.move(whole.toPath, new File(dir, "do-" + asked).toPath, StandardCopyOption.ATOMIC_MOVE)
    val said = new File(dir, "said-" + asked)
    if (!Progress.until(pids, 60.0, 0.05)(said.isFile))
      throw new IllegalStateException("the stage did not do: " + command + "\n" + read(new File(dir, "saying-" + asked)))
    read(said)
  }

  /** What is linked: each input's name, and the outputs it hears. */
  def links: Map[String, List[String]] = {
    var port = ""
    ask("pw-link -l").linesIterator.toList.flatMap { l =>
      if (!l.startsWith(" ")) port = l.trim
      if (l.trim.startsWith("|<-")) Some(port -> l.trim.drop(3).trim) else None
    }.groupMap(_._1)(_._2)
  }

  /** The names of the nodes there are. */
  def nodes: List[String] = ask("pw-cli ls Node").linesIterator.filter(_.contains("node.name = "))
    .map(_.split('"').lift(1).getOrElse("")).toList

  /** What the session manager says of the defaults, a line a value. pw-metadata goes once the server has answered it, which
    * on a busy machine may be before the session manager, whose values they are, has: it then says it found them and none
    * of them. So it is asked again, up to twenty times, until it says some; none each time is none. */
  def defaults: String = Iterator.continually(ask("pw-metadata")).take(20).find(_.contains("key:'default.")).getOrElse("")

  /** The name of the default speakers (`sink`) or microphone (`source`), "" for none. */
  def default(kind: String): String = defaults.linesIterator.filter(_.contains("'default.audio." + kind + "'"))
    .flatMap(l => "\"name\":\"([^\"]*)\"".r.findFirstMatchIn(l).map(_.group(1))).toList.lastOption.getOrElse("")

  /** The files the session manager keeps between runs that have `words` in them. */
  def kept(words: String): String = ask("grep -rl '" + words + "' state config cache")

  /** All of it ended: the shell told, and it ends what it started. */
  def stop(): Unit = shell.foreach { p =>
    p.destroy()
    p.waitFor(20L, TimeUnit.SECONDS)
  }
}

object EchoStage {
  /** Twenty seconds of a voice, said three times over, as a WAV of 48 kHz: syllables of a pitch from `low` to `high`
    * gliding, two formants to each, at `level` decibels below full scale. Not steady, as a tone or a hiss is, which the
    * canceller's noise suppression takes out by itself. The same for the same `seed`. */
  def voice(file: File, seed: Int, low: Double, high: Double, level: Double): File = {
    val rate = 48000
    val random = new scala.util.Random(seed)
    val samples = new Array[Double](rate * 20)
    var at = 0
    while (at < samples.length) {
      val length = (rate * (0.16 + 0.16 * random.nextDouble())).toInt
      val from = low + (high - low) * random.nextDouble()
      val to = from * (0.85 + 0.3 * random.nextDouble())
      val first = 350.0 + 500.0 * random.nextDouble()
      val second = 900.0 + 1400.0 * random.nextDouble()
      val loud = 0.5 + 0.5 * random.nextDouble()
      // (each harmonic's part in the syllable, at its middle pitch)
      val middle = (from + to) / 2.0
      val parts = (1 to (4000.0 / middle).toInt).map { k =>
        val f = k * middle
        math.exp(-math.pow((f - first) / 120.0, 2.0)) + 0.6 * math.exp(-math.pow((f - second) / 160.0, 2.0)) + 0.03
      }.toArray
      var phase = 0.0
      var i = 0
      while (i < length && at + i < samples.length) {
        val t = i.toDouble / length
        phase += 2.0 * math.Pi * (from + (to - from) * t) / rate
        var v = 0.0
        var k = 0
        while (k < parts.length) {
          v += parts(k) * math.sin((k + 1) * phase)
          k += 1
        }
        samples(at + i) = v * loud * math.sin(math.Pi * t)
        i += 1
      }
      at += length + (rate * (0.03 + 0.09 * random.nextDouble())).toInt
    }
    val scale = math.pow(10.0, level / 20.0) / math.sqrt(samples.map(v => v * v).sum / samples.length) * 32767.0
    val once = new Array[Byte](samples.length * 2)
    var i = 0
    while (i < samples.length) {
      val v = math.max(-32767.0, math.min(32767.0, samples(i) * scale)).toInt
      once(i * 2) = v.toByte
      once(i * 2 + 1) = (v >> 8).toByte
      i += 1
    }
    val size = once.length * 3
    val head = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    head.put("RIFF".getBytes("US-ASCII")).putInt(36 + size).put("WAVEfmt ".getBytes("US-ASCII")).putInt(16)
      .putShort(1.toShort).putShort(1.toShort).putInt(rate).putInt(rate * 2).putShort(2.toShort).putShort(16.toShort)
      .put("data".getBytes("US-ASCII")).putInt(size)
    Files.write(file.toPath, head.array() ++ once ++ once ++ once)
    file
  }
}
