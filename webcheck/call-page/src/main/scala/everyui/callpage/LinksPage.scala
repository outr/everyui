package everyui.callpage

import everyui.chat.{ChatEntry, Participant, Transcript}
import everyui.component.Link
import everyui.list.ListPoint
import everyui.render.Platform
import everyui.theme.UiScale
import everyui.ui

/** `?case=links` on the call page, for webcheck's LinkMenuCheck: a transcript of one message holding a link of an
  * address, with `&own=1` asking for the app's menu over links (`Link.appMenu`). Logs where the link's letters are, in
  * the page's pixels (`links at <x> <y>`), once it is drawn, then `links page ready`; and for each context menu the
  * transcript is asked for, the link it was handed (`links menu <href>`, `links menu none`) and its entries
  * (`links items <label>,<label>`). */
object LinksPage {
  val href: String = "https://docs.example.com/guide"

  def run(): Unit = {
    Link.appMenu @= Platform.launchArg("own") == "1"
    val m = ChatEntry.message("m1", Participant("u-ada", "Ada"), self = false,
      "Read [the docs](" + href + ") before the release, please.")
    val t = new Transcript(reactify.Var(Vector[ChatEntry](m)))
    t.size.width @= 700.0
    t.size.height @= 400.0
    t.menuAt @= ((p: ListPoint[ChatEntry]) => {
      val items = t.menuOf(p)
      Platform.log("links menu " + p.link.map(_.href).getOrElse("none"))
      Platform.log("links items " + items.filterNot(_.separator).map(_.label).mkString(","))
      items
    })
    ui.children += t
    find(t, 20)
  }

  // the link's place found as a menu finds it (`Link.under`), once the message is drawn: tried again a moment later
  // until it is, `left` more times
  private def find(t: Transcript, left: Int): Unit = Platform.after(0.25, () => {
    val at = for {
      y <- (0 until t.size.height().toInt by 3).iterator
      x <- (0 until t.size.width().toInt by 3).iterator
      if Link.under(t, t.absoluteLeft + x, t.absoluteTop + y).exists(_.href == href)
    } yield (t.absoluteLeft + x + 2.0, t.absoluteTop + y + 2.0)
    if (at.hasNext) {
      val (x, y) = at.next()
      Platform.log("links at " + (x * UiScale()) + " " + (y * UiScale()))
      Platform.log("links page ready")
    }
    else if (left > 0) find(t, left - 1)
    else Platform.log("links page ready")
  })
}
