package everyui.render

import javafx.scene.Scene
import javafx.scene.input.MouseEvent

/** Whether the pointer coming onto a node, or going off it, came of the pointer moving (`Pointer.moved`). JavaFX picks
  * what is under the pointer again at every pulse and says a still pointer came onto what moved under it (a row the keys
  * scrolled under it, a menu put up under it) at the place it already was; on a move it says the pointer came onto
  * things before the move itself. So a scene's moves, presses and releases say where the pointer is (screen pixels, the
  * same in every window), heard first, and an enter or an exit is compared with that as it is heard (`judge`), the
  * word kept only while it is heard. */
private[render] object FxPointerMoves {
  private val watched = java.util.Collections.newSetFromMap(new java.util.WeakHashMap[Scene, java.lang.Boolean]())

  /** `scene`'s moves, presses and releases heard, once. */
  def watch(scene: Scene): Unit = if (scene != null && watched.add(scene)) {
    val placed: javafx.event.EventHandler[MouseEvent] = (e: MouseEvent) => {
      everyui.event.Pointer.at(e.getScreenX, e.getScreenY, own = true)
      everyui.event.Pointer.told(true)
    }
    List(MouseEvent.MOUSE_MOVED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)
      .foreach(t => scene.addEventFilter(t, placed))
  }

  /** `heard`, an enter or an exit as `e` says it, with `Pointer.moved` saying whether the pointer moved, and only then. */
  def judge(e: MouseEvent)(heard: => Unit): Unit = {
    e.getTarget match {
      case n: javafx.scene.Node => watch(n.getScene)
      case _ => ()
    }
    everyui.event.Pointer.at(e.getScreenX, e.getScreenY, own = false)
    try heard finally everyui.event.Pointer.told(true)
  }
}
