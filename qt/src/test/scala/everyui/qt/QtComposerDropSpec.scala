package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Files held over a chat's Composer, under each renderer: the example's `demo=composer` (900 by 600, its composer at
  * (70, 527), 760 by 57, as it logs it) on an X display of the spec's own, a file dragged from outside the app over its
  * field and held there (QtWalk's `hold`, the window handed the drag as the system hands one: `eui_test_window_drop`),
  * taken away, then held again and let go. Qt hands a drag to the deepest widget that takes drops, and a field's own
  * editor takes them (as a paste), so the Composer round it never heard the files held over it: its drop highlight
  * (the 2 px accent edge and the veil, "Drop files to attach") never showed while files were held, though the files
  * still landed through the field's paste. The drop now goes to the nearest node that takes files from the one under
  * the pointer up, the Composer. */
class QtComposerDropSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  for (renderer <- QtOnDisplay.renderers) {
    s"Files held over a Composer's field under the $renderer renderer" should {
      lazy val dir = new File("target/everyui-qt-composer-drop-spec/" + renderer).getAbsoluteFile
      def shot(name: String): File = new File(dir, name + ".png")
      lazy val file = {
        dir.mkdirs()
        val f = new File(dir, "notes.txt")
        java.nio.file.Files.write(f.toPath, "notes".getBytes("UTF-8"))
        f
      }
      lazy val ran = {
        List("before", "held", "gone").foreach(n => shot(n).delete())
        QtOnDisplay.run(SpecApps.example, Seq("--demo=composer", "--size=900x600", "--assets=" + QtOnDisplay.assets),
          List("until:composer box:60", "wait:0.5", "screen:" + shot("before"), "hold:450:555:" + file, "wait:0.5",
            "screen:" + shot("held"), "letgo", "wait:0.5", "screen:" + shot("gone"), "hold:450:555:" + file,
            "dropheld:450:555", "wait:1", "quit").mkString(";"), "1", dir, renderer = renderer)
      }
      def clue: String = ran.lines.takeRight(40).mkString("\n")
      // the card's ground away from its words and its caret, at its two ends
      def ground(name: String): List[Int] = {
        val (px, w, _) = QtOnDisplay.decode(shot(name))
        List(px(540 * w + 120), px(570 * w + 780)).map(_ & 0xffffff)
      }

      "run to its end, the composer where the walk holds the files" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[ui] composer box 70 526 760 58")) shouldBe true
        }
      }
      "take the files held over its field" in {
        withClue(clue) { ran.lines.filter(_.contains("[walk] drag ")).map(_.split("drag ").last.trim) shouldBe List("1", "1", "1") }
      }
      "show its drop highlight while they are held, and not once they are taken away" in {
        val before = ground("before")
        val held = ground("held")
        withClue(s"before $before, held $held: ") {
          held.foreach(c => before should not contain c)
          // (the veil's accent tint: bluer than the card's grey)
          held.foreach(c => (c & 0xff) should be > ((c >> 16) & 0xff) + 8)
        }
        ground("gone") shouldBe before
      }
      "attach them once they are let go, once" in {
        withClue(clue) { ran.lines.filter(_.contains("[ui] composer attached ")).map(_.split("attached ").last.trim) shouldBe List("notes.txt") }
      }
    }
  }
}
