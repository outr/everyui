package everyui.callpage

import everyui.component.ImageView
import everyui.event.PointerEvent
import everyui.list.Pointers
import everyui.render.Platform
import everyui.ui

/** `?case=picture` on the call page, for webcheck's PictureDragCheck: an `ImageView` of 300 by 200 at (40, 40), a drag
  * begun on it followed as an app's own pan is (`Pointers.track`): `picture at <x>` each move, `picture let go` at its
  * end. `picture page ready` once the picture is loaded. */
object PicturePage {
  def run(): Unit = {
    val picture = new ImageView
    picture.sizedByPicture @= false
    picture.position.left @= 40.0
    picture.position.top @= 40.0
    picture.size.width @= 300.0
    picture.size.height @= 200.0
    picture.event.pointer.down.attach { e =>
      if (e.button == PointerEvent.PrimaryButton)
        Pointers.track(m => Platform.log("picture at " + m.x.round), _ => Platform.log("picture let go"))
    }
    picture.image.attach(i => if (i.width > 0) Platform.log("picture page ready"))
    ui.children += picture
    picture.load("images/logo.png")
  }
}
