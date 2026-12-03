package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A colour emoji on the oldest Qt the backend supports, Qt 6.4 (Voidcraft's desktop audit: it adds a COLRv1 Noto Color
  * Emoji of the same family as the system's colour emoji): Qt 6.4 draws a COLRv1 face as nothing, so the layer leaves it
  * out (`eui_load_font` answers 2) and the CBDT face draws. The example's `--demo=emoji` (EmojiDemo) in the floor's own
  * container (FloorApp), on an X display of the spec's own (QtOnDisplay), its fonts/ the two faces cut to 😀
  * (qt/src/test/data/emoji, the floor having no colour emoji face of its own), the screen read as the window shows it. */
class QtFloorEmojiSpec extends AnyWordSpec with Matchers {
  private val name = "everyui-floor-emoji-" + ProcessHandle.current().pid() + "-" + System.nanoTime()

  private lazy val ran: (QtOnDisplay.Ran, File) = {
    val dir = new File("target/everyui-qt-floor-emoji-spec").getAbsoluteFile
    val assets = new File(dir, "assets")
    new File(assets, "fonts").mkdirs()
    val data = new File("qt/src/test/data/emoji").getAbsoluteFile
    List("NotoColorEmoji-COLRv1-subset.ttf", "NotoColorEmoji-CBDT-subset.ttf").foreach(f =>
      java.nio.file.Files.copy(new File(data, f).toPath, new File(assets, "fonts/" + f).toPath,
        java.nio.file.StandardCopyOption.REPLACE_EXISTING))
    val screen = new File(dir, "screen.png")
    screen.delete()
    try {
      val run = QtOnDisplay.run(FloorApp.command(name), Seq("--demo=emoji", "--size=480x320",
        "--assets=" + assets.getPath), "wait:4;screen:" + screen.getPath + ";quit", "1", dir, seconds = 300,
        renderer = "raster")
      (run, screen)
    } finally FloorApp.remove(name)
  }

  // the screen's pixels of a colour, not a grey: what a colour emoji draws, and nothing or a black outline does not
  private def coloured(png: File): Int = {
    val img = javax.imageio.ImageIO.read(png)
    (for (y <- 0 until img.getHeight; x <- 0 until img.getWidth) yield img.getRGB(x, y)).count { p =>
      val (r, g, b) = ((p >> 16) & 0xff, (p >> 8) & 0xff, p & 0xff)
      math.max(r, math.max(g, b)) - math.min(r, math.min(g, b)) > 60
    }
  }

  "A colour emoji on Qt 6.4" should {
    "draw in colour, the COLRv1 face left out for the CBDT one" in withClue(ran._1.lines.takeRight(30).mkString("\n")) {
      ran._1.code shouldBe 0
      val faces = ran._1.lines.find(_.contains("emoji faces ")).getOrElse("")
      faces should include ("on Qt 6.4.")
      faces should include ("NotoColorEmoji-COLRv1-subset.ttf=2")
      faces should include ("NotoColorEmoji-CBDT-subset.ttf=0")
      ran._2.isFile shouldBe true
      // most of a 160-point face's disc is its yellow
      coloured(ran._2) should be > 6000
    }
  }
}
