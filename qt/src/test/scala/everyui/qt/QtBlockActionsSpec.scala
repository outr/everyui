package everyui.qt

import everyui.markdown.{BlockActionButton, MarkdownView, QuoteView}
import everyui.render.{ClipboardAccess, Nodes, RenderNode}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** A Markdown quote's Copy quote on the Qt backend, driven through the layer's own input (`eui_test_mouse`): not drawn
  * until the pointer comes onto the quote (its Enter told as the layer tells it), drawn then in its top right corner, clear of the words, and a click on it
  * puts the quote's words on the clipboard as plain prose and turns it to a tick. */
class QtBlockActionsSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def move(x: Double, y: Double): Unit = Abi.eui_test_mouse(2, x, y, 0)
  private def click(x: Double, y: Double): Unit = {
    Abi.eui_test_mouse(1, x, y, 0)
    Abi.eui_test_mouse(3, x, y, 0)
  }

  // the window's pixels, ARGB, and its width
  private def shot(): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-actions", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath)
      val size = new Array[Int](2)
      val px = Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size)
      (px, size(0))
    } finally file.delete()
  }

  // the pixels in `b`'s box that are not the white page
  private def drawn(b: BlockActionButton): Int = {
    val (px, w) = shot()
    val x0 = b.absoluteLeft.toInt
    val y0 = b.absoluteTop.toInt
    (x0 until x0 + b.size.width().toInt).flatMap(x => (y0 until y0 + b.size.height().toInt).map(y => px(y * w + x)))
      .count(c => (c & 0xffffff) != 0xffffff)
  }

  "A Markdown quote" should {
    "show its Copy quote as the pointer comes onto it, clear of its words, and copy them as plain prose" in {
      Abi.eui_window(800, 600, 1)
      val p = Nodes.container()
      p.setWidth(800.0)
      p.setHeight(600.0)
      p.setBackgroundColor("#ffffff")
      val md = new MarkdownView("> One **quoted** line.\n\nAfter it.")
      md.position.left @= 20.0
      md.position.top @= 20.0
      md.size.width @= 600.0
      p.append(md.node)
      QtLayerSpec.rootNode.append(p)
      Abi.eui_test_pump(50.0)
      var q0: Option[QuoteView] = None
      try {
        val q = md.children().collectFirst { case q: QuoteView => q }.get
        q0 = Some(q)
        val b = q.actionButtons.head
        b.semantics().label shouldBe "Copy quote"
        // top right, the quote as tall as the button
        (b.absoluteLeft + b.size.width()) shouldBe (q.absoluteLeft + q.size.width() - 4.0 +- 0.01)
        b.absoluteTop shouldBe q.absoluteTop
        q.size.height() should be >= b.size.height()
        move(700.0, 400.0)
        Abi.eui_test_pump(30.0)
        drawn(b) shouldBe 0
        // the pointer coming onto the quote draws it: Qt's Enter, which the layer's test input does not make (it hands
        // the layer a move alone), told as the layer tells it
        move(q.absoluteLeft + 30.0, q.absoluteTop + 8.0)
        q.event.pointer.heard(q.event.pointer.enter, everyui.event.PointerKind.Enter, q.absoluteLeft + 30.0,
          q.absoluteTop + 8.0)
        Abi.eui_test_pump(30.0)
        drawn(b) should be > 20
        click(b.absoluteLeft + b.size.width() / 2.0, b.absoluteTop + b.size.height() / 2.0)
        Abi.eui_test_pump(30.0)
        var got = ""
        ClipboardAccess.read(c => got = c.getOrElse(""))
        got shouldBe "One quoted line."
        b.acknowledging shouldBe true
        b.tooltip() shouldBe "Copied"
      } finally {
        move(790.0, 590.0)
        q0.foreach(q => q.event.pointer.heard(q.event.pointer.leave, everyui.event.PointerKind.Leave, 790.0, 590.0))
        p.dispose()
      }
    }
  }
}
