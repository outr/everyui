package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A PDF given as bytes shows in a WebView, through `Files.source` and Qt WebEngine's PDF viewer, as a file viewer shows
  * it (Voidcraft's): the example's `--demo=webfile` (the sample PDF, `everyui.app.SamplePdf`) on an X display of the
  * spec's own (QtOnDisplay), under each renderer. The viewer draws the first page with its red square, found by its
  * pixels on the screen; without the viewer (its setting off, as Qt WebEngine has it by default) the page is the
  * engine's blank, and the walk runs out. */
class QtWebFileSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val red = Integer.parseInt(everyui.app.SamplePdf.colours.head, 16)
  private def close(c: Int, rgb: Int, by: Int): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((rgb >> s) & 0xff)) <= by)

  for (renderer <- QtOnDisplay.renderers) {
    s"A PDF given as bytes under the $renderer renderer" should {
      lazy val dir = new File("target/everyui-qt-webfile-spec/" + renderer).getAbsoluteFile
      lazy val shot = new File(dir, "pdf.png")
      lazy val ran = {
        shot.delete()
        // the viewer's first page, centred right of its thumbnails: its red square under the window's (610, 220)
        QtOnDisplay.run(SpecApps.example, Seq("--demo=webfile", "--size=900x640"),
          List("shows:610:220:" + everyui.app.SamplePdf.colours.head + ":40:120", "screen:" + shot,
            // the viewer's download button, at the right of its bar: the PDF handed to the WebView's onDownload
            "click:776:48", "until:webfile download:60", "quit").mkString(";"), "1", dir, renderer = renderer)
      }

      "be given an address of the app's own, a file named for its type" in {
        val up = ran.lines.find(_.contains("webfile up "))
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          up.nonEmpty shouldBe true
          up.get should include("file://")
          up.get should endWith(".pdf")
        }
      }
      "show its first page, drawn by the engine's PDF viewer" in {
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[walk] shows ran out")) shouldBe false
          shot.isFile shouldBe true
        }
        val (px, w, h) = QtOnDisplay.decode(shot)
        // the square is 160 points (213 CSS pixels at the viewer's 100%): most of it red inside the view
        val reds = px.count(c => close(c, red, 40))
        withClue(s"red pixels: $reds of ${w}x$h: ") { reds should be > 150 * 150 }
      }

      "hand what the viewer downloads to the WebView's onDownload" in {
        val said = ran.lines.find(_.contains("webfile download "))
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          said.nonEmpty shouldBe true
          said.get should include(".pdf application/pdf")
        }
      }
      "show a video given as bytes, played by the engine's own player" in {
        val videoDir = new File(dir, "video")
        val file = new File(videoDir, "video.png")
        file.delete()
        // bars.webm (VP8, 320 by 180, no sound) centred in the view: its green bar under the window's (450, 270)
        val run = QtOnDisplay.run(SpecApps.example, Seq("--demo=webfile", "--size=900x640",
          "--file=" + new File(QtOnDisplay.assets, "media/bars.webm").getAbsolutePath, "--type=video/webm"),
          List("shows:450:270:00c000:48:120", "screen:" + file, "quit").mkString(";"), "1", videoDir,
          renderer = renderer, env = _ => QtWebFileSpec.silent)
        withClue(run.lines.takeRight(30).mkString("\n")) {
          run.code shouldBe 0
          run.lines.exists(_.contains("[walk] shows ran out")) shouldBe false
          run.lines.find(_.contains("webfile up ")).exists(_.endsWith(".webm")) shouldBe true
        }
      }
      "show a sound given as bytes in the engine's own player" in {
        val soundDir = new File(dir, "sound")
        soundDir.mkdirs()
        val wav = new File(soundDir, "tone.wav")
        java.nio.file.Files.write(wav.toPath, QtWebFileSpec.tone())
        val file = new File(soundDir, "sound.png")
        file.delete()
        // the player's controls, a light pill on the page's black across the middle of the view: above its slider
        val run = QtOnDisplay.run(SpecApps.example, Seq("--demo=webfile", "--size=900x640", "--file=" + wav.getAbsolutePath,
          "--type=audio/wav"), List("shows:450:350:f1f3f4:24:120", "screen:" + file, "quit").mkString(";"),
          "1", soundDir, renderer = renderer, env = _ => QtWebFileSpec.silent)
        withClue(run.lines.takeRight(30).mkString("\n")) {
          run.code shouldBe 0
          run.lines.exists(_.contains("[walk] shows ran out")) shouldBe false
        }
      }
    }
  }
}

object QtWebFileSpec {
  /** No sound from a spec's app (a player's, through Qt WebEngine): the engine muted, and no sound server to reach. */
  val silent: Map[String, String] = Map("QTWEBENGINE_CHROMIUM_FLAGS" -> "--mute-audio",
    "PULSE_SERVER" -> "unix:/nonexistent/everyui-spec-pulse", "PIPEWIRE_REMOTE" -> "/nonexistent/everyui-spec-pipewire")

  /** A second of a 440 Hz tone, as a WAV file's bytes (16-bit mono, 8 kHz). */
  def tone(): Array[Byte] = {
    val rate = 8000
    val out = java.nio.ByteBuffer.allocate(44 + rate * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    out.put("RIFF".getBytes("US-ASCII")).putInt(36 + rate * 2).put("WAVEfmt ".getBytes("US-ASCII"))
      .putInt(16).putShort(1.toShort).putShort(1.toShort).putInt(rate).putInt(rate * 2).putShort(2.toShort)
      .putShort(16.toShort).put("data".getBytes("US-ASCII")).putInt(rate * 2)
    (0 until rate).foreach(i => out.putShort((math.sin(2 * math.Pi * 440 * i / rate) * 8000).toShort))
    out.array()
  }
}
