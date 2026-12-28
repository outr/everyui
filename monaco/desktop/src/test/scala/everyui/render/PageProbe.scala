package everyui.render

import everyui.component.EmbedSite
import javafx.scene.layout.Pane

/** A web guest of `site`'s page on its own, for a spec to look into (MonacoPageSpec). */
class PageProbe(site: EmbedSite) {
  private val guest = new FxWebGuest(new Pane(), "probe", site)

  /** Whether its page is taken as loaded. */
  def loaded: Boolean = guest.inPage("1").nonEmpty
  /** What `typeof` says of `name` in the page. */
  def typeOf(name: String): String = guest.inPage("typeof " + name).map(_.toString).getOrElse("")
  def release(): Unit = guest.release()
}
