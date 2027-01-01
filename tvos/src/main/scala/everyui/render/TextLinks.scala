package everyui.render

import everyui.component.Link
import everyui.menu.Menu
import everyui.text.TextLink
import everyui.tvos.uiOnLinkHeld

/** A link in words held by a finger on an iPhone or an iPad, where the app has no menu of its own there: the menu of what
  * a link offers (`Link.menuActions`: Copy link address, and what the app adds), as a browser's hold on a link has one.
  * A menu the app puts up over its words (a list's, a chat's) is handed the link instead (`ListPoint.link`). */
object TextLinks {
  private var heard = false

  /** Links held answered, once the first words with one are drawn. */
  def hear(): Unit = if (!heard) {
    heard = true
    uiOnLinkHeld((href: String, words: String, title: String, x: Double, y: Double) => held(href, words, title, x, y))
  }

  // whether a link has anything to offer: one of the app's own has no address to copy
  private def held(href: String, words: String, title: String, x: Double, y: Double): Boolean = {
    val items = Link.menuOver(Some(TextLink(href, words, title)), Nil)
    if (items.nonEmpty) Menu.at(x, y, items)
    items.nonEmpty
  }
}
