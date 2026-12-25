package everyui.map

import everyui.component.{Component, Container}
import everyui.focus.Focus
import everyui.{Color, FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent}

import java.io.File

/** What the map's specs share: a map with no glide, 512 by 384 at (10, 20) of the window, things placed on it in its own
  * pixels, and the pointer and the keys. */
trait MapSpecs extends FxSpec {
  protected def map(width: Double = 512.0, height: Double = 384.0): MapView = fx {
    val m = new MapView
    m.position.left @= 10.0
    m.position.top @= 20.0
    m.size.width @= width
    m.size.height @= height
    m.canvas.glide @= 0.0
    m.setView(LatLng(35.0, -97.0), 10.0)
    m
  }

  protected def onScreen[T](c: Component)(test: => T): T = {
    fx(ui.children += c)
    try test finally fx {
      ui.children -= c
      c.dispose()
      Focus.focused @= None
    }
  }

  /** The place `x`, `y` pixels from the top left of a 512 by 384 map at (35, -97) and zoom 10. */
  protected def at(x: Double, y: Double): LatLng = {
    val (wx, wy) = WebMercator.toWorld(LatLng(35.0, -97.0))
    val s = WebMercator.scaleOf(10.0)
    WebMercator.toLatLng(wx + (x - 256.0) / s, wy + (y - 192.0) / s)
  }

  /** The address of `t`'s picture: a file of its own, there to be drawn once the spec's loader has answered for it. */
  protected def picture(t: MapTile): String = {
    val file = new File("target/maptiles", t.id.replace("/", "-") + ".png")
    if (!file.exists()) {
      file.getParentFile.mkdirs()
      javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(256, 256, java.awt.image.BufferedImage.TYPE_INT_RGB),
        "png", file)
    }
    "file://" + file.getAbsolutePath
  }

  protected def box(w: Double, h: Double): Component = new Container {
    size.width @= w
    size.height @= h
    backgroundColor @= Color.Red
  }

  protected def marker(key: String, x: Double, y: Double, label: String = ""): MapMarker =
    MapMarker(key, at(x, y), () => box(20.0, 20.0), label = label)

  protected def press(name: String): Unit = {
    fx(Focus.key(name, pressed = true))
    fx(Focus.key(name, pressed = false))
  }

  protected def clickAt(m: MapView, x: Double, y: Double): Unit =
    List(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED).foreach { kind =>
      fx(javafx.event.Event.fireEvent(m.canvas.node.fx, new MouseEvent(kind, x + 10.0, y + 20.0, x + 10.0, y + 20.0,
        MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, false, false, true, null)))
    }
}
