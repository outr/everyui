package everyui.event

import everyui.component.{Component, Container}

/** A pointer or a finger dragged across `target`: `place` hears where it is, relative to the target's box, from the
  * press until it lets go, wherever it goes meanwhile, and `end` hears that it let go. While it drags, a sheet over the
  * whole screen catches it, since a platform tells only what is under the pointer that it moved. `take` says whether a
  * press there is the drag's (not while the target is disabled, say); one it takes puts the focus on the target, where
  * a click would (`Focus.clickFocuses`).
  *
  * {{{
  * new PointerDrag(bar, (x, _) => value @= x / bar.size.width(), () => save(value()))
  * }}} */
class PointerDrag(target: Component, place: (Double, Double) => Unit, end: () => Unit = () => (),
                  take: (Double, Double) => Boolean = (_, _) => true) {
  private var grabbed: Boolean = false
  // put up for each drag and kept between them (held aside), and taken apart with the target, as it follows the
  // screen's size
  private val catcher: Container = Component.heldAside(new Container)
  // (over the window `target` is in, and put up in it)
  catcher.size.width := target.window.root.size.width()
  catcher.size.height := target.window.root.size.height()
  private var over: Container = null
  target.onDispose(() => {
    if (grabbed) over.children -= catcher
    catcher.dispose()
  })
  target.touchDrags @= true

  target.event.pointer.down.attach(e => press(e))
  target.event.pointer.move.attach(e => drag(e))
  catcher.event.pointer.move.attach(e => drag(e))
  target.event.pointer.up.attach(e => release(e))
  catcher.event.pointer.up.attach(e => release(e))

  /** Whether it is being dragged. */
  def dragging: Boolean = grabbed

  private def press(e: PointerEvent): Unit =
    if (e.button == PointerEvent.PrimaryButton && !grabbed && take(e.x - target.absoluteLeft, e.y - target.absoluteTop)) {
      e.consume()
      everyui.focus.Focus.dragging()
      if (target.focusable() && everyui.focus.Focus.clickFocuses(target) && !target.focused()) target.focus()
      grabbed = true
      over = target.window.root
      over.children += catcher
      at(e)
    }

  private def drag(e: PointerEvent): Unit = if (grabbed) {
    e.consume()
    at(e)
  }

  private def release(e: PointerEvent): Unit = if (grabbed) {
    e.consume()
    at(e)
    grabbed = false
    over.children -= catcher
    end()
  }

  private def at(e: PointerEvent): Unit = place(e.x - target.absoluteLeft, e.y - target.absoluteTop)
}
