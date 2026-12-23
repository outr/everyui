package everyui.render

import org.scalajs.dom
import org.scalajs.dom.html

/** Whether an `img` draws the picture it was asked for last, told to `heard` as the page says it has loaded (true,
  * false) or failed (false, and whether the one before it is drawn): the page draws nothing of a picture that failed,
  * the one before it gone with its address, so that one's address is put back, from the page's own store of pictures,
  * and `changed` told. Made for a node something listens to (`RenderNode.hearImage`). */
private[render] final class ImageWatch(img: html.Image, heard: (Boolean, Boolean) => Unit, changed: () => Unit) {
  // the address asked for last, whether the page has answered for it, and the last one that loaded
  private var asked = source
  private var answered = true
  private var good = if (loaded) asked else ""

  private def source: String = Option(img.getAttribute("src")).getOrElse("")
  private def loaded: Boolean = img.complete && img.naturalWidth > 0

  private val onLoad: scala.scalajs.js.Function1[dom.Event, Unit] = _ => if (asked.nonEmpty && source == asked) {
    answered = true
    good = asked
    heard(true, false)
  }
  private val onError: scala.scalajs.js.Function1[dom.Event, Unit] = _ => if (asked.nonEmpty && source == asked) {
    answered = true
    val back = good.nonEmpty && good != asked
    if (back) {
      img.setAttribute("src", good)
      changed()
    } else good = ""
    heard(false, back)
  }
  img.addEventListener("load", onLoad)
  img.addEventListener("error", onError)

  /** `uri` asked for, before the element is given it: "" for none. */
  def ask(uri: String): Unit = {
    asked = uri
    answered = uri.isEmpty
    if (uri.isEmpty) good = ""
  }

  /** Whether the picture asked for is still on its way, and nothing drawn meanwhile. */
  def coming: Boolean = !answered && good.isEmpty && !loaded

  /** Nobody told any more. */
  def stop(): Unit = {
    img.removeEventListener("load", onLoad)
    img.removeEventListener("error", onError)
  }
}
