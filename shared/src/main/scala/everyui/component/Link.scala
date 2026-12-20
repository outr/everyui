package everyui.component

import everyui.app.screen.ScreenManager
import everyui.render.{Nodes, Platform}
import everyui.component.types.Prop

/** Something to follow to `href`, holding whatever it shows in `children`: a path this app has a screen for is shown
  * in place, anything else is gone to (in a new tab with `newTab`). On the web it is a real `<a>`, so a middle click,
  * a modifier key, "copy link" and a new tab keep working as the browser has them; everywhere, a click, a tap or Enter
  * follows it. */
class Link(target: String = "", newTab: Boolean = false) extends Container(Nodes.link()) {
  override def kind: String = "Link(" + href() + ")"

  lazy val href: Prop[String] = own(new Prop[String](target, h => {
    node.setHref(h, newTab)
    sayWhere(h)
  }))
  // what the app says of where it goes (`Link.describe`), last given as its tooltip and description: an app's own
  // tooltip or description, set apart from it, is left as it is
  private var said = ""
  // a Prop writes only what changes, and the first address is where the link was made to go: without it here a
  // link made with its address had none on the page, and a crawler, a middle click or "copy link" had nowhere to go
  node.setHref(href(), newTab)
  sayWhere(href())

  private def sayWhere(h: String): Unit = {
    val words = Link.description(h).getOrElse("")
    if (words.nonEmpty || said.nonEmpty) {
      if (tooltip() == said) tooltip @= words
      if (accessibleDescription() == said) accessibleDescription @= words
      said = words
    }
  }

  focusable @= true
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    Link.follow(href(), newTab)
  }
}

object Link {
  // the app's answers to links of schemes of its own, by scheme (in lower case)
  private var handlers: Map[String, String => Boolean] = Map.empty

  /** Links of `scheme` (`"voidcraft-share"` for `voidcraft-share:<id>`) answered by the app: a link followed anywhere
    * (`follow`: a `Link`, a link in Markdown, a chat message, a table or a `RichText`) is handed to `handler` first,
    * and nothing else opens it where it answers true; where it answers false, the link is followed as it would have
    * been (a scheme no platform opens, then, goes nowhere). Such a link is drawn as a link and followed by a click, a
    * tap or Enter on every platform, the web too, though the browser would not open it; it is never offered as an
    * address to copy or open in a new tab. A scheme the platforms open (`https`) can be answered too, the handler
    * answering false for what it leaves to them. Handing over another handler for the same scheme replaces it;
    * the function returned takes it away.
    *
    * {{{
    *   Link.handle("voidcraft-share") { href => viewer.open(href.stripPrefix("voidcraft-share:")); true }
    *   // a message's "[README.html](voidcraft-share:f81c)" now opens the viewer
    * }}} */
  def handle(scheme: String)(handler: String => Boolean): () => Unit = {
    val key = scheme.toLowerCase.stripSuffix(":")
    handlers = handlers.updated(key, handler)
    () => if (handlers.get(key).exists(_ eq handler)) handlers = handlers - key
  }

  // what the app says of links of schemes it describes, by scheme (in lower case)
  private var describers: Map[String, String => Option[String]] = Map.empty

  /** What a link of `scheme` (`"file"` for `file:<path>`) says as the pointer rests on it and to a screen reader, as
    * `describer` words it for the link's `href` (`href => Some("Open " + href.stripPrefix("file:"))`), None for
    * nothing: words for a link the app answers itself (`handle`), which otherwise shows nothing on a hover. A run's
    * own `TextRun.title` (a Markdown link's `"title"`) comes first; it is asked as the runs are drawn, so it is given
    * before the words it describes are shown. On the web a run is drawn with the words as its `title` and its
    * `aria-description` (a description, not the link's name, which stays its words), and a `Link` with them as its
    * title and its description; on the desktop and Android they are the platform's own tooltip over the run or the
    * `Link`; a Markdown paragraph holding such links shows them in a `Tooltip` as the keys bring the focus to it, where
    * the focus shows tips (`Tooltip.onFocus`), and as the detail of each in its menu of links. A link of a scheme the
    * platforms open (`https`) is drawn as it was unless a describer is given for its scheme. Handing over another
    * describer for the same scheme replaces it; the function returned takes it away.
    *
    * {{{
    *   Link.describe("file")(href => Some("Open " + href.stripPrefix("file:") + " in a tab"))
    * }}} */
  def describe(scheme: String)(describer: String => Option[String]): () => Unit = {
    val key = scheme.toLowerCase.stripSuffix(":")
    describers = describers.updated(key, describer)
    () => if (describers.get(key).exists(_ eq describer)) describers = describers - key
  }

  /** What the app says of `href` (`describe`), where it describes its scheme and has words for it. */
  def description(href: String): Option[String] =
    if (describers.isEmpty) None
    else schemeOf(href).flatMap(describers.get).flatMap(_(href)).map(_.trim).filter(_.nonEmpty)

  /** `run` with what it says on a hover (`TextRun.title`): its own, or the app's for its link (`description`). */
  def titled(run: everyui.text.TextRun): everyui.text.TextRun =
    if (run.href.isEmpty || run.title.nonEmpty) run
    else description(run.href).fold(run)(words => run.copy(title = words))

  /** The scheme `href` starts with, in lower case (`"https"`, `"voidcraft-share"`), where it has one: none for a path. */
  def schemeOf(href: String): Option[String] = {
    val colon = href.indexOf(':')
    val valid = colon > 0 && href.charAt(0).isLetter && href.substring(0, colon).forall(c =>
      c.isLetterOrDigit || c == '+' || c == '-' || c == '.')
    if (valid) Some(href.substring(0, colon).toLowerCase) else None
  }

  /** Whether the app answers `href` (`handle`): a link of one of its own schemes. */
  def answers(href: String): Boolean = schemeOf(href).exists(handlers.contains)

  /** Whether `href` is the app's own rather than an address: a link of a scheme it answers that no platform opens, or
    * one the app is pressed for (`RichText.action`, a mention). Drawn and followed as a link, never offered as an
    * address. */
  def appOwn(href: String): Boolean = RichText.acts(href) || (answers(href) && !NavigationUrl.safe(href))

  /** Hand `href` to the app where it answers its scheme (`handle`); otherwise show its screen if this app has one, or
    * go there. */
  def follow(href: String, newTab: Boolean = false): Unit =
    if (schemeOf(href).flatMap(handlers.get).exists(_(href))) ()
    else if (!NavigationUrl.safe(href)) ()
    else if (newTab) Platform.openUrl(href)
    else if (!ScreenManager.navigate(href)) Platform.navigate(href)

  // ---- the link under the pointer, and a context menu over it ----

  /** On the web, whether a right click on a link of an address (an `https` one, a path) opens the app's context menu
    * where it puts one up (a transcript's, a list's), as a link of the app's own does, rather than the browser's (Open
    * in new tab, Copy link address): off, the default, the browser's. On, the app's menu is handed the link
    * (`ListPoint.link`) and leads with its entries (`menuActions`: Copy link address), and Shift with the right click
    * still gives the browser's own. Read as the menu is asked for. Elsewhere every link has the app's menu already. */
  val appMenu: reactify.Var[Boolean] = reactify.Var(false)

  /** What a context menu over a link offers, ahead of the menu's own entries (`menuOver`): providers, in order, each
    * handed the link under the pointer (`TextLink`) and giving none or more actions. EveryUI's own is "menu.link.copy"
    * (`copyAddress`: Copy link address, the `href` put on the clipboard), for an address, not a link of the app's own
    * (`appOwn`: a mention, a scheme it answers that no platform opens). An app adds its own for the links it answers
    * (Copy path for `file:`, Show their card for a mention), puts one in its place by the same id to say what a link
    * copies, or takes it away (`remove("menu.link.copy")`), as one that builds its link entries itself does.
    * {{{
    *   Link.menuActions.add(ActionProvider("menu.link.file", l =>
    *     if (!l.href.startsWith("file:")) Nil
    *     else List(Action.now("copyPath", "Copy path")(() => Clipboard.copy(l.href.stripPrefix("file:"))))))
    * }}} */
  val menuActions: everyui.seam.Actions[everyui.text.TextLink] =
    new everyui.seam.Actions[everyui.text.TextLink](List(copyProvider))

  /** EveryUI's own entry for a link (`menuActions`' "menu.link.copy"): Copy link address, where there is a clipboard and
    * the link is an address, not the app's own (`appOwn`); nothing otherwise. */
  def copyAddress(link: everyui.text.TextLink): List[everyui.seam.Action] =
    if (!everyui.clipboard.Clipboard.copies || appOwn(link.href)) Nil
    else List(everyui.seam.Action.worded("menu.link.copyAddress", everyui.i18n.Words("link.copyAddress"))(() =>
      everyui.clipboard.Clipboard.copy(link.href)))
  private lazy val copyProvider: everyui.seam.ActionProvider[everyui.text.TextLink] =
    everyui.seam.ActionProvider("menu.link.copy", copyAddress)

  /** A context menu's entries with those for `link` ahead of them (`menuActions`), a rule between: `items` as they are
    * where the pointer is on no link, or nothing is offered for it. */
  def menuOver(link: Option[everyui.text.TextLink], items: List[everyui.menu.MenuItem]): List[everyui.menu.MenuItem] =
    link match {
      case None => items
      case Some(l) =>
        val own = menuActions.menu(l)
        if (own.isEmpty) items
        else if (items.isEmpty) own
        else (own :+ everyui.menu.MenuItem.separator) ++ items
    }

  /** The link whose letters are under `x`, `y`, in the root's coordinates (a pointer's place), among the words `c`
    * draws: in a `RichText` it holds (`RichText.linkAt`), its paragraphs, a Markdown view's, a message's. None where
    * the pointer is on no link, or the platform has none (a Roku, an Apple TV). */
  def under(c: Component, x: Double, y: Double): Option[everyui.text.TextLink] =
    if (c.takenApart || !c.shownNow) None
    else c match {
      case t: RichText =>
        val left = t.absoluteLeft
        val top = t.absoluteTop
        if (x < left || y < top || x >= left + t.size.width.get || y >= top + t.size.height.get) None
        else t.linkAt(x - left, y - top)
      case k: Container =>
        // (the last drawn over the others first)
        val held = k.children.get
        var found: Option[everyui.text.TextLink] = None
        var i = held.length - 1
        while (found.isEmpty && i >= 0) {
          found = under(held(i), x, y)
          i -= 1
        }
        found
      case _ => None
    }

  /** A link around `content`. */
  def apply(href: String, newTab: Boolean = false)(content: Component*): Link = {
    val link = new Link(href, newTab)
    link.children ++= content
    link.size.width := content.map(c => c.position.left() + c.size.width()).foldLeft(0.0)(math.max)
    link.size.height := content.map(c => c.position.top() + c.size.height()).foldLeft(0.0)(math.max)
    link
  }
}
