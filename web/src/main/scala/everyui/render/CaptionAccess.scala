package everyui.render

import everyui.text.{CaptionMode, CaptionPreference}

/** The device's caption setting (`everyui.text.Captions`). A browser tells a page nothing of it, so there is none,
  * and no change of it is ever heard; a TV's own runtime may (`AppHost.captions`: Vizio's). */
object CaptionAccess {
  def supported(): Boolean = AppHosts.current.exists(_.followsCaptions)

  // the viewer's to change, in the device's own settings
  def writable(): Boolean = false

  def setDevice(mode: CaptionMode): Boolean = false

  def device(): Option[CaptionPreference] = AppHosts.current.flatMap(_.captions)

  def listen(changed: () => Unit): () => Unit = AppHosts.current.fold(() => ())(_.hearCaptions(changed))
}
