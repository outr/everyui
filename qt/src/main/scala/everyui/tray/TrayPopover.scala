package everyui.tray

import everyui.component.Component
import everyui.qt.{Abi, Host, Ids}
import everyui.render.{Nodes, RenderNode}

/** What a left click on a tray icon opens beside it (`TrayIcon.popover`): the component in a window of its own with no
  * frame, over the theme's surface, kept on the screen the click was on and inside its free area, shut as it loses the
  * focus, with Escape, or with another click. */
class TrayPopover {
  private var frame: Option[RenderNode] = None
  private var held: Option[Component] = None
  private var heard = false
  // the click that opens it can come just as a focus lost shuts it (the panel took the focus): one within a moment of
  // shutting does not open it again at once
  private var shutAt = 0L

  def showing: Boolean = frame.nonEmpty

  def toggle(make: () => Component, x: Int, y: Int, plasma: Boolean = false): Unit =
    if (showing) close() else if (System.currentTimeMillis() - shutAt > 300L) show(make(), x, y)

  def open(make: () => Component, x: Int, y: Int, plasma: Boolean = false): Unit =
    if (!showing) show(make(), x, y)

  private def show(c: Component, x: Int, y: Int): Unit = {
    val box = Nodes.container()
    box.setBackgroundColor(everyui.theme.Theme.surface().toHex)
    c.position.left @= 0.0
    c.position.top @= 0.0
    box.append(c.node)
    // a window of its own: what moves in it runs
    Component.showsWindow(c)
    frame = Some(box)
    held = Some(c)
    if (!heard) {
      heard = true
      // Escape shuts it, before anything else hears the key
      Host.onKey((name, pressed) => showing && pressed && name == "Escape" && { close(); true })
    }
    Host.onNodeEvent(box.sg, Ids.Popup, (_, _, _) => close())
    def place(): Unit = frame.foreach { b =>
      val w = math.max(1.0, c.size.width())
      val h = math.max(1.0, c.size.height())
      b.setWidth(w)
      b.setHeight(h)
      val area = new Array[Int](4)
      Abi.eui_screen_area(x, y, area)
      val (ax, ay, aw, ah) = (area(0).toDouble, area(1).toDouble, area(2).toDouble, area(3).toDouble)
      val left = if (x > ax + aw / 2.0) x - w else x.toDouble
      val top = if (y > ay + ah / 2.0) y - h - 8.0 else y + 8.0
      Abi.eui_popup(b.sg, math.max(ax, math.min(ax + aw - w, left)).toInt, math.max(ay, math.min(ay + ah - h, top)).toInt,
        math.ceil(w).toInt, math.ceil(h).toInt, 1)
    }
    // the press's leave to come forward (Wayland), where the app took it for nothing else
    val leave = everyui.Window.offered()
    if (leave.nonEmpty) Abi.eui_activation_token(leave)
    c.size.width.attach(_ => place())
    c.size.height.attach(_ => place())
    place()
  }

  def close(): Unit = {
    frame.foreach { b =>
      frame = None
      shutAt = System.currentTimeMillis()
      Abi.eui_popup(b.sg, 0, 0, 0, 0, 0)
      held.foreach(_.dispose())
      b.dispose()
    }
    held = None
  }
}
