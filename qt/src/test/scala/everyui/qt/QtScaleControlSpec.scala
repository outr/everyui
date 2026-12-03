package everyui.qt

import everyui.focus.Focus
import everyui.kit.ScaleControl
import everyui.theme.UiScale
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** ScaleControl's − and + as a mouse clicks them, handed to the layer as Qt hands it a mouse's: each a step, though the
  * step changes the size the click is read over as it climbs, and the control's own click (Enter, OK on a remote) back to 100% only for its own key or its percentage. Before, a click on
  * − or + was read over the new size by the control under it, which took a click it did not know as consumed and went
  * back to 100%: − and + did nothing. On both editions. */
class QtScaleControlSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val left = 40.0
  private val top = 40.0

  // a press and release of the primary button at the layout point `x`, `y`, in the root's pixels at the size now, handed
  // to the layer's own hearing of input as Qt hands it a mouse's, climbing from the widget there (eui_test_point: the
  // application's filters run only on Qt's main thread, which the spec runner's is not on Scala Native)
  private def click(x: Double, y: Double): Unit = {
    val s = UiScale()
    Abi.eui_test_point(x * s, y * s)
    Abi.eui_test_pump(100.0)
  }
  private def minus(): Unit = click(left + ScaleControl.height / 2.0, top + ScaleControl.height / 2.0)
  private def plus(): Unit = click(left + ScaleControl.width - ScaleControl.height / 2.0, top + ScaleControl.height / 2.0)
  private def percentage(): Unit = click(left + ScaleControl.width / 2.0, top + ScaleControl.height / 2.0)
  private def key(name: String): Unit = {
    Abi.eui_test_key(name, 1)
    Abi.eui_test_key(name, 0)
    Abi.eui_test_pump(100.0)
  }

  "A scale control" should {
    "step with − and + as a mouse clicks them, and go back to 100% only on its percentage or its own key" in {
      info("drawn by " + QtOnDisplay.renderer)
      Abi.eui_window(0L, 800, 600, 1)
      val c = new ScaleControl("Size")
      c.position.left @= left
      c.position.top @= top
      everyui.ui.children += c
      // what heard the clicks, in order, for a failure to say
      val heard = scala.collection.mutable.ListBuffer.empty[String]
      c.childComponents.zip(List("−", "percentage", "+")).foreach { case (k, name) => k.event.click.attach(_ => heard += name) }
      c.event.click.attach(_ => heard += "control")
      def clue: String = "heard " + heard.mkString(", ") + "; the window's root holds " +
        everyui.ui.childComponents.map(_.kind).mkString(", ")
      try {
        Abi.eui_test_pump(300.0)
        UiScale() shouldBe 1.0
        plus()
        withClue(clue) { UiScale() shouldBe 1.1 }
        plus()
        UiScale() shouldBe 1.2
        minus()
        UiScale() shouldBe 1.1
        minus()
        minus()
        UiScale() shouldBe 0.9
        percentage()
        UiScale() shouldBe 1.0
        minus()
        UiScale() shouldBe 0.9
        // its own key: Enter with the focus on it, back to 100%; + and - a step
        c.focus()
        Abi.eui_test_pump(100.0)
        Focus.focused().exists(_ eq c) shouldBe true
        key("+")
        UiScale() shouldBe 1.0
        key("+")
        UiScale() shouldBe 1.1
        key("Enter")
        UiScale() shouldBe 1.0
        // and the mouse's again, with the focus on it
        plus()
        UiScale() shouldBe 1.1
        minus()
        UiScale() shouldBe 1.0
      } finally {
        UiScale.reset()
        Focus.focused @= None
        everyui.ui.children -= c
        Abi.eui_test_pump(100.0)
        Abi.eui_window(0L, 0, 0, 0)
      }
    }
  }
}
