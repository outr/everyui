package everyui.qt

import everyui.Color
import everyui.component.TextView
import everyui.render.Nodes
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A colour emoji draws in colour on Qt whatever colour emoji face an app adds (Voidcraft's desktop audit: its stage puts
  * a COLRv1 Noto Color Emoji in fonts/, of the same family as the system's CBDT one). A COLRv1 face draws only on a Qt
  * whose FreeType has COLRv1's paints (Arch's 6.12.0 here), and as nothing on the bundle's 6.12.1 and Ubuntu 24.04's
  * 6.4.2 (QtFloorEmojiSpec), where it hid the system's face and its emoji drew blank: the layer leaves such a face out
  * (`eui_load_font` answers 2), and the CBDT face draws. 😀 cut from each build of Noto Color Emoji
  * (qt/src/test/data/emoji), drawn large on white, read from the window's pixels. */
class QtEmojiSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private lazy val data: java.io.File = Iterator.iterate(new java.io.File("").getAbsoluteFile)(_.getParentFile)
    .takeWhile(_ != null).map(d => new java.io.File(d, "qt/src/test/data/emoji")).find(_.isDirectory)
    .getOrElse(sys.error("qt/src/test/data/emoji is not under the working directory"))

  // the window's pixels (RGB), and the screen's pixels to one of the window's
  private def window(): (Array[Int], Double) = {
    val file = java.io.File.createTempFile("everyui-emoji", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val size = new Array[Int](2)
      (Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size).map(_ & 0xffffff), size(0) / 400.0)
    } finally file.delete()
  }

  // the pixels of a colour, not a grey: what a colour emoji draws and a face's black outline or nothing does not
  private def coloured(px: Array[Int]): Int = px.count { p =>
    val (r, g, b) = ((p >> 16) & 0xff, (p >> 8) & 0xff, p & 0xff)
    math.max(r, math.max(g, b)) - math.min(r, math.min(g, b)) > 60
  }

  "A colour emoji on Qt" should {
    "draw in colour, a COLRv1 face this Qt draws as nothing left out for the CBDT one" in {
      Abi.eui_load_font(new java.io.File(data, "NotoColorEmoji-CBDT-subset.ttf").getAbsolutePath) shouldBe 0
      val colr = Abi.eui_load_font(new java.io.File(data, "NotoColorEmoji-COLRv1-subset.ttf").getAbsolutePath)
      Set(0, 2) should contain (colr)
      info(Abi.eui_get_str(0L, Ids.Toolkit) + ": the COLRv1 face " + (if (colr == 0) "drawn" else "left out"))
      Abi.eui_window(0L, 400, 300, 1)
      val page = Nodes.container()
      page.setWidth(400.0)
      page.setHeight(300.0)
      page.setBackgroundColor("#ffffff")
      val face = TextView("😀", 120.0, Color.Black)
      face.position.left @= 40.0
      face.position.top @= 40.0
      page.append(face.node)
      QtLayerSpec.rootNode.append(page)
      Abi.eui_test_pump(150.0)
      try {
        val (px, scale) = window()
        // most of a 120-point face's disc is its yellow
        withClue("coloured pixels: ") { coloured(px) should be > (4000 * scale * scale).toInt }
      } finally {
        face.dispose()
        page.dispose()
        Abi.eui_window(0L, 800, 600, 1)
      }
    }
  }
}
