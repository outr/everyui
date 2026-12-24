package everyui.qt

import everyui.component.Container
import everyui.render.Nodes
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A popup (`eui_popup`: what a tray icon's click opens beside it, TrayPopover) is a window of its own drawn by the
  * renderer the app draws with: under the quick renderer a Qt Quick window of its own with a view of its own, as each
  * of the app's windows is (DESIGN.md: "Embeds on Quick"), and under raster its widget's own window. Its pixels as it
  * is drawn (`eui_screenshot` with the popup as the target), and its window let go as it closes. On both editions, and
  * in qt/quickTest and qtJvm/quickTest under the quick renderer. */
class QtPopupSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def pump(ms: Double = 80.0): Unit = Abi.eui_test_pump(ms)

  "A popup" should {
    "be drawn in a window of its own by the renderer the app draws with, and let go as it closes" in OnQtThread.run {
      val box = Nodes.container()
      box.setWidth(120.0)
      box.setHeight(80.0)
      box.setBackgroundColor("#ff0000")
      val half = Nodes.container()
      half.setX(60.0)
      half.setWidth(60.0)
      half.setHeight(80.0)
      half.setBackgroundColor("#00ff00")
      box.append(half)
      Abi.eui_popup(box.sg, 40, 40, 120, 80, 1)
      pump(400.0)
      val drawn = Abi.eui_get_str(box.sg, Ids.Info)
      withClue(drawn + ": ") {
        drawn.startsWith(if (QtOnDisplay.renderer == "quick") "Quick" else "Widgets") shouldBe true
      }
      val file = java.io.File.createTempFile("everyui-popup", ".png")
      try {
        Abi.eui_test_target(box.sg)
        Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
        val (px, w, h) = QtOnDisplay.decode(file)
        def at(fx: Double, fy: Double): Int = px(math.floor(fy * h).toInt * w + math.floor(fx * w).toInt) & 0xffffff
        withClue(f"${w}x$h, left #${at(0.25, 0.5)}%06x, right #${at(0.75, 0.5)}%06x: ") {
          (w.toDouble / h) shouldBe (1.5 +- 0.05)
          at(0.25, 0.5) shouldBe 0xff0000
          at(0.75, 0.5) shouldBe 0x00ff00
        }
      } finally {
        Abi.eui_test_target(0L)
        file.delete()
      }
      Abi.eui_popup(box.sg, 0, 0, 0, 0, 0)
      pump(200.0)
      Abi.eui_get_str(box.sg, Ids.Info) shouldBe ""
      box.dispose()
      pump()
    }

    "be drawn whole in each picture of it taken before its first frame" in OnQtThread.run {
      val box = Nodes.container()
      box.setWidth(160.0)
      box.setHeight(60.0)
      box.setBackgroundColor("#ffffff")
      val words = Nodes.text()
      words.setText("Twice")
      words.setFontSize(30.0)
      words.setColor("#000000")
      box.append(words)
      // (no turn of the loop between the window and its pictures: it is not on the screen yet)
      Abi.eui_popup(box.sg, 40, 40, 160, 60, 1)
      def dark(): Int = {
        val file = java.io.File.createTempFile("everyui-popup", ".png")
        try {
          Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
          QtOnDisplay.decode(file)._1.count(p => (p & 0xff) < 0x80)
        } finally file.delete()
      }
      try {
        Abi.eui_test_target(box.sg)
        val first = dark()
        first should be > 50
        dark() shouldBe first
        dark() shouldBe first
      } finally {
        Abi.eui_test_target(0L)
        Abi.eui_popup(box.sg, 0, 0, 0, 0, 0)
        pump(200.0)
        box.dispose()
        pump()
      }
    }

    "leave what is made after it hearing the pointer over it" in OnQtThread.run {
      Abi.eui_window(0L, 800, 600, 1)
      val popped = Nodes.container()
      Abi.eui_popup(popped.sg, 40, 40, 120, 80, 1)
      pump(200.0)
      Abi.eui_popup(popped.sg, 0, 0, 0, 0, 0)
      pump(200.0)
      popped.dispose()
      val after = new Container {
        size.width @= 200.0
        size.height @= 100.0
      }
      var moves = 0
      after.event.pointer.move.attach(_ => moves += 1)
      everyui.ui.children += after
      pump()
      try {
        (1 to 8).foreach { i =>
          Abi.eui_test_window_pointer(2, after.absoluteLeft + 20.0 * i, after.absoluteTop + 50.0, 0, 0)
          pump(5.0)
        }
        moves should be >= 8
      } finally {
        Abi.eui_test_window_pointer(6, 0.0, 0.0, 0, 0)
        everyui.ui.children -= after
        after.dispose()
        pump()
      }
    }
  }
}
