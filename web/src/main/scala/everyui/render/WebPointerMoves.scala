package everyui.render

import org.scalajs.dom

/** Whether the pointer's event the page is about to hear came of the pointer moving (`Pointer.moved`), looked at on the
  * window as it starts out, before anything on the page hears it. A browser says a still pointer came onto what slid
  * under it (Chrome after a scroll or a layout: `pointerover` and `pointerenter`, and on some versions a `pointermove`,
  * at the place it already was), so the keys revealing a card in a row under a TV's resting pointer handed the focus
  * to the next card to slide under it, and that one to the next (NaboTV's Home in LG's webOS TV 26 Simulator). The
  * pointer's own events (a move, a press, a release) say where it is; an over or an out is only compared with it, as a
  * move onto something says each once for all it comes onto and off. The mouse's where there are no pointer events. */
private[render] object WebPointerMoves {
  private var watching = false

  /** Listened for, once. */
  def watch(): Unit = if (!watching) {
    watching = true
    val options = WebFeatures.listening(capture = true, passive = true)
    def hear(kind: String, own: Boolean): Unit = WebFeatures.pointer(kind).foreach(name =>
      dom.window.addEventListener(name, (e: dom.MouseEvent) =>
        everyui.event.Pointer.at(e.clientX, e.clientY, own), options))
    hear("move", own = true)
    hear("down", own = true)
    hear("up", own = true)
    hear("over", own = false)
    hear("out", own = false)
  }
}
