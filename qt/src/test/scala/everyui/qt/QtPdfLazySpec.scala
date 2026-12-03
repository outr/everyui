package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Qt PDF is loaded by name, as the players are, and only as a PdfView needs it (Voidcraft: the media library linked
  * Qt PDF, so on a machine without it neither a video, a sound nor a PDF showed): the example run with Qt PDF hidden
  * from the loader (a directory of the spec's own first on LD_LIBRARY_PATH, its libQt6Pdf.so.6 no library at all, so
  * loading it fails as a missing one does). Its players, a video and a sound of bars.webm, muted and looping
  * (`--demo=exit --end=stay`), still load and play, the video's frames drawn in its box; and a PdfView (`--demo=pdf`)
  * says it has no renderer, the PDFs' library not loaded. On the edition the specs run on, on a display of its own
  * (QtOnDisplay), in an environment of its own (no bus or sound server of the person's). */
class QtPdfLazySpec extends AnyWordSpec with Matchers {
  private lazy val base = new File("target/everyui-qt-pdf-lazy-spec").getAbsoluteFile

  // (a file the loader takes for libQt6Pdf.so.6 and refuses: "file too short")
  private lazy val hidden: File = {
    val dir = new File(base, "no-qt-pdf")
    dir.mkdirs()
    java.nio.file.Files.write(new File(dir, "libQt6Pdf.so.6").toPath, "not Qt PDF\n".getBytes("UTF-8"))
    dir
  }

  private def run(name: String, args: Seq[String], walk: List[String]): QtOnDisplay.Ran =
    QtOnDisplay.run(SpecApps.example, args, walk.mkString(";"), "1", new File(base, name), seconds = 120,
      env = _ => Map("LD_LIBRARY_PATH" -> hidden.getAbsolutePath), scratch = true)

  private def clean(ran: QtOnDisplay.Ran): Unit = withClue(ran.lines.takeRight(40).mkString("\n")) {
    ran.code shouldBe 0
    ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
  }

  "With Qt PDF hidden from the loader, the Qt backend" should {
    lazy val shot = new File(base, "players/shot.png")
    lazy val players = {
      shot.delete()
      val source = "file://" + new File(QtOnDisplay.assets, "media/bars.webm").getAbsolutePath
      run("players", Seq("--demo=exit", "--end=stay", "--src=" + source, "--assets=" + QtOnDisplay.assets,
        "--size=400x260"), List("until:exit players ready:60", "wait:1.5", "screen:" + shot, "quit"))
    }
    "still load its players, which play muted, a video's frames drawn in its box" in {
      clean(players)
      players.lines.exists(_.contains("exit players ready")) shouldBe true
      players.lines.filter(l => l.contains("SIGSEGV") || l.contains("did not load")) shouldBe Nil
      // the video at (20, 20), 320 by 180, over the demo's ground (#203040): its bars drawn there
      val (px, w, h) = QtOnDisplay.decode(shot)
      val box = for {
        y <- 30 until 190
        x <- 30 until 330
        if x < w && y < h
      } yield px(y * w + x) & 0xffffff
      box.count(_ != 0x203040).toDouble / box.size should be > 0.8
    }

    // (the problem is said as the source is set, before the walk begins: a wait, then the log read)
    lazy val pdf = run("pdf", Seq("--demo=pdf", "--size=900x640"), List("wait:3", "quit"))
    "say a PdfView has no renderer, the PDFs' library not loaded" in {
      clean(pdf)
      // (in English: the app's environment is C.UTF-8's)
      pdf.lines.exists(_.contains("pdf problem PDFs can't be shown here.")) shouldBe true
      pdf.lines.exists(_.contains("the PDFs' library did not load")) shouldBe true
      pdf.lines.exists(_.contains("pdf pages")) shouldBe false
    }
  }
}
