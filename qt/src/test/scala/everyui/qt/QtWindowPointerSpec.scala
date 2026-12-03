package everyui.qt

import everyui.list.VirtualList
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** The pointer handed to the window as the system hands a mouse's (`eui_test_window_pointer`: Qt finds the widget under
  * the point) reaches what is there, as it does in a program: on Scala Native the specs' runner made the application on
  * a thread Qt does not take for its main one, where the application's event filters, the layer's own hearing of input
  * among them, hear nothing, so moves sent to the window never reached a list (a spec had to hand them to the layer
  * itself, `eui_test_mouse`). The hook now hands each widget's event to the layer's input as the filter would. */
class QtWindowPointerSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  "The pointer handed to the window" should {
    "reach a list under it as it moves, presses and lets go" in {
      Abi.eui_window(0L, 800, 600, 1)
      val items = Var((0 until 50).map(i => "item " + i).toVector)
      val list = VirtualList.text[String](items, s => s, s => s)
      list.size.width @= 400.0
      list.size.height @= 280.0
      list.hoverShades @= true
      everyui.ui.children += list
      Abi.eui_test_pump(100.0)
      var moves = 0
      var presses = 0
      list.event.pointer.move.attach(_ => moves += 1)
      list.event.pointer.down.attach(_ => presses += 1)
      try {
        var y = 10.0
        while (y < 270.0) {
          Abi.eui_test_window_pointer(2, list.absoluteLeft + 20.0, list.absoluteTop + y, 0, 0)
          Abi.eui_test_pump(5.0)
          y += 20.0
        }
        Abi.eui_test_window_pointer(1, list.absoluteLeft + 20.0, list.absoluteTop + 40.0, 1, 0)
        Abi.eui_test_window_pointer(3, list.absoluteLeft + 20.0, list.absoluteTop + 40.0, 1, 0)
        Abi.eui_test_pump(30.0)
        withClue("moves heard " + moves + ", presses " + presses + ": ") {
          moves should be >= 13
          presses shouldBe 1
        }
      } finally {
        Abi.eui_test_window_pointer(6, 0.0, 0.0, 0, 0)
        everyui.ui.children -= list
        list.dispose()
        Abi.eui_test_pump(30.0)
      }
    }
  }
}
