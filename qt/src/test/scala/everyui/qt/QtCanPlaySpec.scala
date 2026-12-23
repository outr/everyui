package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What `Platform.canPlay` says of a player (PlayIn.VideoView) is what the player does: a tiny file of each kind it knows
  * (qt/src/test/data/media), played from its start to its end by the example's `--demo=plays` (PlaysDemo), as a program
  * of its own on a display of its own, and one no player here reads. No sound: at no volume, with no sound server to reach
  * (QtWebFileSpec.silent). Every wait counts waiting the program did, not the clock (QtWalk's `until`).
  *
  * Qt's own list of what its FFmpeg decodes is of what it encodes, and the FFmpeg in Qt's binaries (a bundle's) has no
  * encoder of MP3, Vorbis, Opus or Theora, and the graphics card's alone of H.264, VP8 and VP9: MP3 and Ogg were told no,
  * and an MP4 or a WebM where the machine had no such card. A distribution's FFmpeg has them all, so here Qt is told to
  * leave them out too (QT_FFMPEG_EXCLUDE_ENCODERS, which an older Qt passes over). */
class QtCanPlaySpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val media: File = new File("qt/src/test/data/media").getAbsoluteFile

  private val kinds: List[(String, String)] = List(
    "audio/mpeg" -> "tone.mp3",
    "audio/mp3" -> "tone.mp3",
    "audio/ogg" -> "tone-opus.ogg",
    "audio/ogg" -> "tone-vorbis.ogg",
    "audio/opus" -> "tone-opus.ogg",
    "audio/webm" -> "tone.weba",
    "audio/wav" -> "tone.wav",
    "audio/flac" -> "tone.flac",
    "audio/mp4" -> "tone.m4a",
    "audio/aac" -> "tone.aac",
    "video/mp4" -> "clip.mp4",
    "video/quicktime" -> "clip.mov",
    "video/x-matroska" -> "clip.mkv",
    "video/webm" -> "clip.webm",
    "video/ogg" -> "clip.ogv",
    "application/vnd.apple.mpegurl" -> "clip.m3u8")

  // played by every FFmpeg, whatever codecs its build leaves out for their licences
  private val free: Set[String] = Set("audio/mpeg", "audio/mp3", "audio/ogg", "audio/opus", "audio/webm", "audio/wav",
    "audio/flac", "video/webm", "video/ogg")

  // the encoders of what a kind is asked for, by FFmpeg's names
  private val encoders: String = (List("libmp3lame", "libvorbis", "libopus", "libtheora", "libvpx", "libvpx-vp9",
    "libx264", "libx264rgb", "libopenh264", "libx265", "libaom-av1", "librav1e", "libsvtav1") ++
    (for (codec <- List("h264", "hevc", "vp8", "vp9", "av1"); by <- List("nvenc", "vaapi", "qsv", "amf", "vulkan", "v4l2m2m"))
      yield codec + "_" + by)).mkString(",")

  private def check(name: String, env: Map[String, String]): Unit = {
    val dir = SpecTarget("everyui-qt-canplay-spec/" + name)
    dir.mkdirs()
    // a kind it does not play: a MIDI tune of nothing (its header, and one track that ends)
    val tune = new File(dir, "tune.mid")
    java.nio.file.Files.write(tune.toPath, "MThd\u0000\u0000\u0000\u0006\u0000\u0000\u0000\u0001\u0000\u0060MTrk".getBytes("US-ASCII") ++
      Array[Byte](0, 0, 0, 4, 0, 0xff.toByte, 0x2f, 0))
    val files = kinds.map((kind, file) => kind -> new File(media, file)) :+ ("audio/midi" -> tune)
    files.foreach((_, file) => withClue(file.getPath + ": ") { file.isFile shouldBe true })
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=plays", "--size=360x280",
      "--files=" + files.map((kind, file) => kind + "=" + file.getPath).mkString(",")), "until:plays done:120;quit", "1", dir,
      env = _ => QtWebFileSpec.silent ++ env)
    withClue(ran.lines.takeRight(40).mkString("\n")) {
      ran.code shouldBe 0
      ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
      // each file's kind and name, what was said of the kind, and whether it played to its end
      val told = ran.lines.filter(l => l.contains("plays ") && l.contains(" said "))
        .map(_.split("plays ", 2).last.split(' ').toList).map(w => (w(0), w(1), w(3).toBoolean, w(5).toBoolean))
      told.map(t => (t._1, t._2)) shouldBe files.map((kind, file) => (kind, file.getName))
      told.filter(t => t._3 != t._4) shouldBe Nil
      told.filter(t => free(t._1) && !t._3) shouldBe Nil
      told.last._3 shouldBe false
    }
  }

  "Platform.canPlay of a player on Qt" should {
    "say of each kind what the player does with a file of it" in check("as-built", Map.empty)
    "say the same where the build's FFmpeg can encode few of them, as the one in Qt's binaries" in
      check("few-encoders", Map("QT_FFMPEG_EXCLUDE_ENCODERS" -> encoders))
  }
}
