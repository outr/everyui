package everyui.callpage

import everyui.kit.ScaleControl
import everyui.render.Platform
import everyui.theme.UiScale
import everyui.ui

/** `?case=scale` on the call page, for webcheck's ScaleClickCheck: a `ScaleControl` at (40, 40), focused, logging the
  * size chosen as it changes (`scale <factor>`) and `scale drawn <factor>`, the size the page is drawn at, once it is
  * up (`scale page ready`). */
object ScalePage {
  def run(): Unit = {
    val c = new ScaleControl("Size")
    c.position.left @= 40.0
    c.position.top @= 40.0
    ui.children += c
    UiScale.factor.attach(_ => Platform.log("scale " + UiScale.chosen()))
    c.focus()
    Platform.log("scale drawn " + UiScale())
    Platform.log("scale page ready")
  }
}
