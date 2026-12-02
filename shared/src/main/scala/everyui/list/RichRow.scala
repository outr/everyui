package everyui.list

import everyui.Color
import everyui.chat.{Avatar, Participant}
import everyui.component.{Button, ButtonStyle, Component, Container, IconButton, MaterialIconView, ProgressBar,
  TextView}
import everyui.component.types.{FontWeight, SemanticRange, Semantics, WhiteSpace}
import everyui.easing.Easing
import everyui.font.MaterialIcon
import everyui.markdown.{MarkdownStyle, MarkdownView}
import everyui.render.Platform
import everyui.seam.Policy
import everyui.task.{PartialAnimate, TaskInstance, sequential, synchronous}
import everyui.theme.{FocusLook, Theme}
import reactify.*
import scala.concurrent.duration.*

/** A row of a `RichList`, handed line after line as it scrolls: a section's header (a chevron, its icon, its title, its
  * count, and a ⋮ for its menu where it has one, shown as an item's is, and always where there is no pointer), set in
  * under its group's where it is in one; a group's header, the same in bold and the text's colour;
  * or an item as its `RichLook` says, with its avatar or icon, its title and detail, and at its end the time, the count
  * and the mark. A ⋮ at its end opens the item's menu, shown while the pointer is over the row, the cursor is on it in
  * a list with the focus, or (on a touch screen) it is the item chosen; it takes the time's place while it shows.
  *
  * In `RichStyle.Blocks` a group's header is a caption, and a section's lines are drawn on its block: each row draws its
  * own part of the panel, square, with its corners rounded where it is the block's first or last line (a rounded panel
  * reaching past the row, cut to it), so the block costs every row the same few nodes as it scrolls; the last also
  * leaves the gap under the block. The cursor, the pointer and the item chosen are lit inside the block.
  *
  * A section's action (`RichSection.action`) is a small button in its header, and an open section that holds nothing
  * shows its `empty` words on a line of their own, muted, which is never lit.
  *
  * An item expanded (`RichList.expansion`) shows its whole text under its title's line, from where the title starts to
  * the row's end, wrapped (as Markdown unless the expansion says not), and its actions as buttons under it, the words of
  * the first in line with the text's, wrapping onto another line where they do not fit; the row is as tall as all of
  * it, lit and ringed whole, and its text fades in as it opens (at once where Quality says glides jump).
  *
  * A live item (`RichLook.live`) is tinted faintly in the accent where nothing else lights it, and has a thin accent bar
  * at the row's start edge whatever lights it, made the first time a row shows one (in a block, in the margin beside it).
  *
  * While the list's items can be dragged (`RichList.dragsItems`) an item's row has a grip at its start, in room of its
  * own before its avatar or icon, so nothing shifts as it shows: with the pointer over the row or the cursor on it, and
  * on every row on a touch screen. */
class RichRow[T](owner: RichList[T]) extends ListRow[RichLine[T]] {
  // its sizes, its list's (`RichRow.defaults.look`), read as it is made
  private val sizes: RichRowLook = owner.rowSizes
  private val header: Val[Boolean] = own(Val(item().exists(_.header)))
  /** Whether it is the line an empty section shows in place of its items. */
  private val emptyLine: Val[Boolean] = own(Val(item().exists(_.empty)))
  private val look: Val[Option[RichLook]] = own(Val(item().flatMap(_.item).map(owner.lookOf)))
  private val tall: Val[Boolean] = own(Val(look().exists(_.detail.nonEmpty)))
  private val unread: Val[Boolean] = own(Val(look().exists(_.unread)))
  /** Whether its item is live somewhere else in the app (`RichLook.live`): open in a tab, playing, connected. */
  private[list] val live: Val[Boolean] = own(Val(look().exists(_.live)))
  /** Whether it shows the item the app has chosen (`RichList.selected`). */
  val chosen: Val[Boolean] = own(Val(item().flatMap(_.item).exists(t => owner.selected().contains(owner.keyOf(t)))))
  /** The group this row heads, where it is a group's header. */
  private val group: Val[Option[RichGroup]] = own(Val(item().filter(_.item.isEmpty).flatMap(_.groupHead)))
  /** The header's section, where this row is a section's header. */
  private val section: Val[Option[RichSection[T]]] = own(Val(item().filter(l => l.header && l.groupHead.isEmpty)
    .map(_.section)))
  /** Whether the list draws its sections as blocks (`RichStyle.Blocks`). */
  private val blocks: Val[Boolean] = own(Val(owner.style() == RichStyle.Blocks))
  // how far a section's header in a group is set in under the group's (never in a block)
  private val nest: Val[Double] = own(Val(if (section().nonEmpty && item().exists(_.nested) && !blocks()) sizes.nest
    else 0.0))
  // where the pieces start from either edge: inside the block's padding in a block
  private val side: Val[Double] = own(Val(if (blocks()) sizes.blockMargin + sizes.blockPad else sizes.inset))
  // how tall the row's own line is, and the room a block leaves above and below it (its padding, and the gap after it)
  // how tall an item's words are, with the room round them: a title or a detail that wraps (words wrap by default) makes
  // its row taller, the list measuring each row
  private val wordsTall: Var[Double] = own(Var(0.0))
  // the row's own line; and its height, which is a section's header's line and its subtitle under it where that wraps
  // under the title (`RichSection.subtitle`)
  private val line: Val[Double] = own(Val(
    if (header()) {
      if (!blocks()) sizes.headerHeight else if (group().nonEmpty) sizes.captionHeight else sizes.blockHeader
    }
    else if (emptyLine()) sizes.emptyHeight
    else math.max(if (tall()) sizes.tallHeight else sizes.shortHeight, wordsTall())))
  private val subtitleUnder: Var[Double] = own(Var(0.0))
  private val base: Val[Double] = own(Val(line() + subtitleUnder()))
  private val above: Val[Double] = own(Val(if (blocks() && !header() && item().exists(_.blockStart)) sizes.blockPad
    else 0.0))
  private val below: Val[Double] = own(Val(if (blocks() && item().exists(_.blockEnd))
    (if (header()) 0.0 else sizes.blockPad) + sizes.blockGap else 0.0))
  // where a piece `h` tall sits, in the middle of the row's line
  private def middle(h: Double): Double = above() + (line() - h) / 2.0
  private val headerHasMenu: Val[Boolean] = own(Val(group() match {
    case Some(g) => owner.groupMenu()(g).nonEmpty
    case None => section().exists(s => owner.sectionMenu()(s).nonEmpty)
  }))
  private val sectionMenuShows: Val[Boolean] = own(Val(headerHasMenu() &&
    (hovered() || (current() && cursorShown()) || !Platform.pointerSupport())))
  private val menuShows: Val[Boolean] = own(Val(!header() && item().flatMap(_.item).exists(t => owner.menu()(t).nonEmpty) &&
    (hovered() || (current() && cursorShown()) || (chosen() && Platform.touchSupport() && !Platform.pointerSupport()))))
  // the room a grip takes at an item's start while its list drags them (`RichList.dragsItems`), shown or not, so the
  // row never shifts as it comes and goes
  private val gripRoom: Val[Double] = own(Val(if (item().exists(_.item.nonEmpty) && owner.dragsItems()) sizes.gripRoom
    else 0.0))
  // where an item's avatar or icon starts, from the start edge: past its grip's room
  private val itemStart: Val[Double] = own(Val(side() + gripRoom()))
  private val lead: Val[Double] = own(Val(if (tall()) sizes.tallLead else sizes.shortLead))
  private val hasLead: Val[Boolean] = own(Val(look().exists(l => l.who.nonEmpty || l.icon.nonEmpty)))
  /** Where the title starts, from the start edge. */
  private val textStart: Val[Double] = own(Val(itemStart() + (if (hasLead()) lead() + sizes.leadGap else 0.0)))
  // the end edge the trailing pieces line up against, clear of the list's scroll thumb
  private val end: Val[Double] = own(Val(size.width() - side()))
  // a block's ▾ or ▸, at a header's end: a section's always, a group's caption only while it is closed
  private val toggles: Val[Boolean] = own(Val(blocks() && header() && (section().nonEmpty ||
    item().exists(l => l.groupHead.nonEmpty && !l.open))))
  private val toggleRoom: Val[Double] = own(Val(if (toggles()) sizes.toggleSize + sizes.toggleGap else 0.0))
  // the section's action (or the item's), where it has one, and whether the cursor is on it rather than on the row
  private val actionOf: Val[Option[RichAction]] = own(Val(section().flatMap(_.action).orElse(look().flatMap(_.action))))
  private val onAction: Val[Boolean] = own(Val(current() && active() && owner.atAction() && actionOf().nonEmpty))
  /** Whether the item expands (`RichList.expansion`), whether it shows expanded or not. */
  private val expands: Val[Boolean] = own(Val(item().flatMap(_.item).exists(t => owner.expansion()(t).nonEmpty)))
  /** What the item shows expanded, where it is. */
  private[list] val expansionOf: Val[Option[RichExpansion]] = own(Val(item().filter(_.expanded).flatMap(_.item)
    .flatMap(t => owner.expansion()(t))))
  // how much taller the row is for its expansion (0 until a row first shows one, and folded)
  private val extra: Var[Double] = own(Var(0.0))
  // whether the cursor is on one of the expansion's buttons rather than the row
  private val onButtons: Val[Boolean] = own(Val(current() && active() && owner.atButton() >= 0 && expansionOf().nonEmpty))

  // ---- a header ----
  private val chevron = new MaterialIconView(owner.opened, sizes.chevron) {
    icon := (if (item().exists(_.open)) owner.opened
      else if (everyui.i18n.Direction.rtl()) owner.closedBackward else owner.closedOnward)
    color := (if (group().nonEmpty) Theme.text() else Theme.muted())
    visible := header() && !blocks()
    position.left := ListRow.along(sizes.listInset + nest(), sizes.chevron, RichRow.this.size.width())
    position.top := middle(sizes.chevron)
  }
  // a group's header a level above a section's: bold, in the text's colour, where a section's is muted (in a block, a
  // section's title is in the text's colour, the block itself setting it apart)
  private[list] val heading: RowLabel = new RowLabel(group().map(_.title).orElse(section().map(_.title)).getOrElse(""),
    Decoration(icon = if (group().nonEmpty) group().flatMap(_.icon) else section().flatMap(_.icon),
      weight = if (group().nonEmpty) FontWeight.Bold else FontWeight.SemiBold,
      color = Some(if (group().nonEmpty || blocks()) Theme.text() else Theme.muted()),
      badge = if (blocks() || !section().forall(_.showCount)) ""
        else item().filter(_.header).map(_.count.toString).getOrElse("")),
    // short of the ⋮ where any header has a menu, and of the action where any section has one, so the counts keep one
    // line as the ⋮ comes and goes (in a block, short of its count, which a long title never hides, and its action)
    if (blocks()) countStart() - (if (section().exists(_.action.nonEmpty)) sizes.headerMore else 0.0) - side()
    else RichRow.this.size.width() - sizes.listInset - sizes.chevronRoom - sizes.inset + sizes.headingGrace - nest() -
      (if (owner.headersHaveMenus()) sizes.headerMore - sizes.moreOverlap else 0.0) -
      (if (owner.headersHaveActions()) sizes.headerMore else 0.0), line(), sizes.headingPoints)
  heading.position.left := ListRow.along(if (blocks()) side() else sizes.listInset + sizes.chevronRoom + nest(),
    heading.size.width(), size.width())
  heading.position.top := above()
  heading.visible := header() && !(blocks() && group().nonEmpty)
  // a header is a line tall: its title cut short is read whole in its tip
  tip := (if (header()) heading.cut() else None)
  // an item's own tip (`RichLook.tip`): the row's while it holds that item, made only as it opens; given to the row only
  // once an item has one, so a list without any is as it was (a row handed another item drops the one showing)
  private var viewed = false
  private def viewFor(l: Option[RichLook]): Unit = {
    val view = l.flatMap(_.tip)
    if (view.nonEmpty || viewed) {
      viewed = true
      tipView @= view
    }
  }
  viewFor(look())
  look.attach(viewFor)
  /** The header's ⋮, opening its section's (or group's) menu: a little smaller than an item's, to fit the header. */
  val sectionMore: IconButton = new IconButton(owner.moreGlyph, RichList.moreLabel, () => openSectionMore()) {
    size.width @= sizes.headerMore
    size.height @= sizes.headerMore
    radius @= sizes.headerMore / 2.0
    icon.position.left @= (sizes.headerMore - sizes.glyph) / 2.0
    icon.position.top @= (sizes.headerMore - sizes.glyph) / 2.0
    visible := sectionMenuShows()
  }
  sectionMore.focusable @= false

  // ---- an item ----
  private val nobody = Participant("", "")
  private def face(diameter: Double, wanted: => Boolean): Avatar = new Avatar(look().flatMap(_.who).getOrElse(nobody), diameter) {
    visible := wanted && look().exists(_.who.nonEmpty)
    busy := wanted && look().exists(_.busy)
    busyDetail := look().map(_.busyDetail).getOrElse("")
    // its status's dot ringed in what the row is drawn on: the theme's ground, under its block and whatever lights it
    statusGround := RichRow.over(RichRow.over(Theme.background(), if (blocks()) RichRow.blockTint() else Color.Clear),
      lit())
    position.left := ListRow.along(itemStart(), diameter, RichRow.this.size.width())
    position.top := middle(diameter)
  }
  val tallFace: Avatar = face(sizes.tallLead, tall())
  private val shortFace: Avatar = face(sizes.shortLead, !tall())
  private val glyph = new MaterialIconView(MaterialIcon.Empty, sizes.glyph) {
    icon := look().flatMap(l => if (l.who.isEmpty) l.icon else None).getOrElse(MaterialIcon.Empty)
    color := look().flatMap(_.iconColor).getOrElse(Theme.muted())
    visible := look().exists(l => l.who.isEmpty && l.icon.nonEmpty)
    position.left := ListRow.along(itemStart() + (lead() - sizes.glyph) / 2.0, sizes.glyph, RichRow.this.size.width())
    position.top := middle(sizes.glyph)
  }

  val time: TextView = new TextView {
    content := look().flatMap(_.time).map(t => owner.timeText(t, owner.now())).getOrElse("")
    font.size @= sizes.timePoints
    font.weight := (if (unread()) FontWeight.SemiBold else FontWeight.Normal)
    color := (if (unread()) Theme.accentText() else Theme.muted())
    visible := look().exists(_.time.nonEmpty) && !menuShows()
  }
  val mark: MaterialIconView = new MaterialIconView(MaterialIcon.Empty, sizes.markSide) {
    icon := look().flatMap(_.mark).getOrElse(MaterialIcon.Empty)
    color := Theme.muted()
    visible := look().exists(_.mark.nonEmpty) && !menuShows()
  }
  val countText: TextView = new TextView {
    content := RichList.countText(look().map(_.count).getOrElse(0))
    font.size @= sizes.countPoints
    font.weight @= FontWeight.SemiBold
    color := Theme.onAccent()
  }
  private val badge: Container = new Container {
    size.height @= sizes.badgeSide
    size.width := math.max(sizes.badgeSide, countText.size.width() + sizes.badgePad)
    radius @= sizes.badgeSide / 2.0
    backgroundColor := (if (unread()) Theme.accent() else Theme.muted())
    visible := look().exists(_.count > 0) && !menuShows()
    children += countText
  }
  countText.position.center := badge.size.width() / 2.0
  countText.position.middle := sizes.badgeSide / 2.0
  val more: IconButton = new IconButton(owner.moreGlyph, RichList.moreLabel, () => openMore()) {
    visible := menuShows()
  }
  more.focusable @= false

  // how wide the trailing pieces are: on the title's line, and (in a tall row) on the detail's
  private def span(c: Component, gap: Double): Double = if (c.visible()) c.size.width() + gap else 0.0
  private val firstTrail: Val[Double] = own(Val(
    if (menuShows()) more.size.width()
    else span(time, 0.0) + span(mark, sizes.markGap) + (if (tall()) 0.0 else span(badge, sizes.badgeGap))))
  private val secondTrail: Val[Double] = own(Val(if (menuShows()) more.size.width() else span(badge, 0.0)))
  // in a row with an action, the room its trailing pieces take whichever show (the ⋮ or the time, the mark and the badge),
  // so the action and the title keep their places as the ⋮ comes and goes
  private val itemAction: Val[Boolean] = own(Val(!header() && look().exists(_.action.nonEmpty)))
  private val restTrail: Val[Double] = own(Val(if (!itemAction()) 0.0 else math.max(
    (if (look().exists(_.time.nonEmpty)) time.size.width() else 0.0) +
      (if (look().exists(_.mark.nonEmpty)) mark.size.width() + sizes.markGap else 0.0) +
      (if (!tall() && look().exists(_.count > 0)) badge.size.width() + sizes.badgeGap else 0.0),
    // (the ⋮'s glyph, its box reaching 6 past the end and 5 round the glyph)
    if (item().flatMap(_.item).exists(t => owner.menu()(t).nonEmpty)) more.size.width() - sizes.moreSlack else 0.0)))

  val title: TextView = new TextView {
    content := look().map(_.title).getOrElse("")
    font.size @= sizes.titlePoints
    font.weight := (if (unread()) FontWeight.Bold else FontWeight.Normal)
    color := Theme.text()
    // (short of the action, where the row has one, whether it shows or not)
    maxWidth := math.max(20.0, end() - textStart() -
      (if (itemAction()) restTrail() + sizes.headerMore else firstTrail()) -
      sizes.wordsEnd)
    visible := !header() && !editing()
  }
  val detail: TextView = new TextView {
    content := look().flatMap(_.detail).getOrElse("")
    font.size @= sizes.detailPoints
    color := (if (unread()) Theme.text() else Theme.muted())
    maxWidth := math.max(20.0, end() - textStart() - secondTrail() - sizes.wordsEnd)
    visible := tall()
  }

  // an item's meter (`RichLook.meter`), and how tall its line is once it is made (the first time a row shows one)
  private val meterOf: Val[Option[RichMeter]] = own(Val(if (header() || emptyLine()) None else look().flatMap(_.meter)))
  private val meterTall: Var[Double] = own(Var(0.0))
  private val meterRoom: Val[Double] = own(Val(if (meterOf().nonEmpty) meterTall() + sizes.meterGap else 0.0))

  wordsTall := (if (header() || emptyLine()) 0.0
    else if (tall()) title.size.height() + detail.size.height() + sizes.lineGap + meterRoom() + sizes.wordsPad
    else title.size.height() + meterRoom() + sizes.wordsPad)

  // the title's line in the middle of a short row, the two lines together in the middle of a tall one
  // (and with its meter's line under them)
  private val titleTop: Val[Double] = own(Val(above() + (base() - title.size.height() -
    (if (tall()) detail.size.height() + sizes.lineGap else 0.0) - meterRoom()) / 2.0))
  private def from(start: => Double, c: Component): Unit =
    c.position.left := ListRow.along(start, c.size.width(), RichRow.this.size.width())
  from(textStart(), title)
  title.position.top := titleTop()
  from(textStart(), detail)
  detail.position.top := titleTop() + title.size.height() + sizes.lineGap
  private val lineMiddle: Val[Double] = own(Val(titleTop() + title.size.height() / 2.0))
  private val detailMiddle: Val[Double] = own(Val(detail.position.top() + detail.size.height() / 2.0))
  // at the end: in a tall row the time (and the mark before it) on the title's line and the badge under them; in a
  // short one the mark, the time and the badge in a line
  from(end() - badge.size.width(), badge)
  badge.position.top := (if (tall()) detailMiddle() else lineMiddle()) - sizes.badgeSide / 2.0
  from(end() - (if (tall()) 0.0 else span(badge, sizes.badgeGap)) - time.size.width(), time)
  time.position.top := lineMiddle() - time.size.height() / 2.0
  from(end() - (if (tall()) 0.0 else span(badge, sizes.badgeGap)) - span(time, sizes.markGap) - sizes.markSide,
    mark)
  mark.position.top := lineMiddle() - sizes.markSide / 2.0
  from(end() - more.size.width() + sizes.moreReach, more)
  more.position.top := middle(more.size.height())
  // (in a block, before the ▾ or ▸ at the header's end)
  from(end() - toggleRoom() - sectionMore.size.width() + sizes.moreReach, sectionMore)
  sectionMore.position.top := (if (blocks() && group().nonEmpty) captionMiddle() - sectionMore.size.height() / 2.0
    else middle(sectionMore.size.height()))

  size.height := base() + above() + below() + extra()
  // (in a block the row draws none of it: its block's panel and the light in it do)
  backgroundColor := (if (blocks()) Color.Clear else lit())
  borderWidth := (if (!blocks() && current() && cursorShown() && !onAction() && !onButtons()) 1.0 else 0.0)
  // (an item that expands says whether it is)
  semantics := item().map(l => Semantics("option", selected = Some(selected()), label = l.item match {
    case Some(t) => RichList.said(owner.lookOf(t), owner.now(), owner.timeText,
      (if (tall()) tallFace else shortFace).status())
    case None if l.empty => l.section.empty.getOrElse("")
    case None => l.groupHead.map(_.title).getOrElse((l.section.title :: l.section.subtitle.toList).mkString(", ")) +
      (if (l.groupHead.isEmpty && !l.section.showCount) "" else ", " + l.count.toString)
  }, expanded = if (expands()) Some(l.expanded) else None)).getOrElse(Semantics.Plain)
  children ++= List(chevron, heading, sectionMore, tallFace, shortFace, glyph, title, detail, mark, time, badge, more)

  // what the row is lit with: a drop into it, the item chosen, the cursor, the pointer over it, its item live elsewhere
  // (a live item's bar stays whatever lights it, so the item chosen and live shows both)
  private def lit(): Color =
    if (emptyLine()) Color.Clear
    else if (drop().contains(DropPosition.Into)) Theme.accent().withAlpha(0.45)
    else if (chosen()) Theme.accent().withAlpha(if (active()) 0.26 else 0.18)
    else if (current() && cursorShown()) FocusLook.fillOf(Theme.control())
    else if (hovered()) Theme.control().withAlpha(0.6)
    else if (live()) RichRow.liveTint()
    else Color.Clear

  // ---- a block (RichStyle.Blocks): made the first time the list draws them, so a tree's rows have none of it ----
  private lazy val inBlock: Val[Boolean] = own(Val(blocks() && item().exists(_.groupHead.isEmpty)))
  // the block's part behind this row: down to the gap under the block
  private lazy val part: Val[Double] = own(Val(size.height() -
    (if (item().exists(_.blockEnd)) sizes.blockGap else 0.0)))
  private[list] lazy val panel: Container = new Container {
    // past the part's top and bottom by a corner where the block goes on, so only the block's own corners are round
    size.width := math.max(0.0, RichRow.this.size.width() - 2.0 * sizes.blockMargin)
    position.top := (if (item().exists(_.blockStart)) 0.0 else -sizes.blockCorner)
    size.height := part() + (if (item().exists(_.blockStart)) 0.0 else sizes.blockCorner) +
      (if (item().exists(_.blockEnd)) 0.0 else sizes.blockCorner)
    radius @= sizes.blockCorner
    backgroundColor := RichRow.blockTint()
  }
  private[list] lazy val holder: Container = new Container {
    position.left @= sizes.blockMargin
    size.width := panel.size.width()
    size.height := part()
    visible := inBlock()
    children += panel
  }
  // the cursor, the pointer and the item chosen, inside the block's padding
  private[list] lazy val light: Container = new Container {
    position.left @= sizes.blockMargin + sizes.blockPad / 2.0
    position.top := above() + sizes.lightInset
    size.width := math.max(0.0, RichRow.this.size.width() - 2.0 * sizes.blockMargin - sizes.blockPad)
    size.height := math.max(0.0, base() + extra() - sizes.lightInset * 2.0)
    radius @= math.max(0.0, sizes.blockCorner - sizes.blockPad / 2.0)
    backgroundColor := (if (blocks()) lit() else Color.Clear)
    borderWidth := (if (blocks() && current() && cursorShown() && !onAction() && !onButtons()) 1.0 else 0.0)
    borderColor := FocusLook.ringOf(Theme.accent())
    visible := blocks()
  }
  // a group's title over its blocks: small, muted, in capitals, a little spaced
  private[list] lazy val caption: TextView = new TextView {
    content := group().map(_.title.toUpperCase).getOrElse("")
    font.size @= sizes.captionPoints
    font.weight @= FontWeight.SemiBold
    font.letterSpacing @= 0.8
    color := Theme.muted()
    maxWidth := math.max(20.0, RichRow.this.size.width() - side() - side() - toggleRoom() -
      (if (headerHasMenu()) sizes.headerMore else 0.0))
    visible := blocks() && group().nonEmpty
    position.left := ListRow.along(side(), size.width(), RichRow.this.size.width())
    position.top := above() + base() - sizes.captionBelow - size.height()
  }
  private lazy val captionMiddle: Val[Double] = own(Val(caption.position.top() + caption.size.height() / 2.0))
  private[list] lazy val toggle: MaterialIconView = new MaterialIconView(owner.opened, sizes.toggleSize) {
    icon := (if (item().exists(_.open)) owner.opened
      else if (everyui.i18n.Direction.rtl()) owner.closedBackward else owner.closedOnward)
    color := Theme.muted()
    visible := toggles()
    position.left := ListRow.along(RichRow.this.size.width() - side() - sizes.toggleSize, sizes.toggleSize,
      RichRow.this.size.width())
    position.top := (if (group().nonEmpty) captionMiddle() - sizes.toggleSize / 2.0 else middle(sizes.toggleSize))
  }
  // a section's count at its bar's end, before its ⋮ (in one line down the list where any header has one) and its ▾
  private[list] lazy val count: TextView = new TextView {
    content := item().filter(_.header).map(_.count.toString).getOrElse("")
    font.size @= sizes.blockCountPoints
    color := Theme.muted()
    visible := blocks() && section().exists(_.showCount)
    position.top := middle(size.height())
  }
  private lazy val countStart: Val[Double] = {
    val start = own(Val(end() - toggleRoom() -
      (if (owner.headersHaveMenus()) sizes.headerMore - sizes.moreOverlap else 0.0) -
      count.size.width()))
    count.position.left := ListRow.along(start(), count.size.width(), RichRow.this.size.width())
    start
  }
  private var blockMade = false
  private def makeBlock(): Unit = if (!blockMade) {
    blockMade = true
    holder.size.width.attach(_ => holder.clipTo(holder.size.width(), holder.size.height()))
    holder.size.height.attach(_ => holder.clipTo(holder.size.width(), holder.size.height()))
    holder.clipTo(holder.size.width(), holder.size.height())
    children @= Vector[Component](holder, light) ++ children() ++ Vector[Component](caption, count, toggle)
  }
  blocks.attach(b => if (b) makeBlock())
  if (blocks()) makeBlock()

  // ---- a section's action and an empty section's line: made the first time a row shows one, so others have none ----
  /** The section's action (`RichSection.action`) in its header: before its count in a block, at the header's end in a
    * tree (short of the ⋮ where any header has one); or the item's (`RichLook.action`) before its time, its mark and its
    * badge, or its ⋮. Lit and ringed as the ⋮ is, and while the cursor is on it. */
  private[list] lazy val actionButton: IconButton = new IconButton(MaterialIcon.Empty, "", () => actionOf().foreach(_.run())) {
    size.width @= sizes.headerMore
    size.height @= sizes.headerMore
    radius @= sizes.headerMore / 2.0
    icon.position.left @= (sizes.headerMore - sizes.glyph) / 2.0
    icon.position.top @= (sizes.headerMore - sizes.glyph) / 2.0
    icon.icon := actionOf().map(_.icon).getOrElse(MaterialIcon.Empty)
    tooltip := actionOf().map(_.label).getOrElse("")
    semantics := Semantics.button(actionOf().map(_.label).getOrElse(""))
    visible := actionShows()
    backgroundColor := (if (focusShown() || onAction()) FocusLook.fillOf(Theme.controlLit())
      else if (event.pointer.over()) Theme.controlLit() else Color.Clear)
    icon.color := (if (focusShown()) FocusLook.inkOf(Theme.text())
      else if (event.pointer.over() || onAction()) Theme.text() else tint())
    borderWidth := (if (onAction()) 1.0 else 0.0)
    borderColor := FocusLook.ringOf(Theme.accent())
  }
  /** The words an open section that holds nothing shows in place of its items (`RichSection.empty`), muted. */
  private[list] lazy val emptyText: TextView = new TextView {
    content := item().filter(_.empty).flatMap(_.section.empty).getOrElse("")
    font.size @= sizes.emptyPoints
    color := Theme.muted()
    maxWidth := math.max(20.0, end() - side())
    visible := emptyLine()
    position.left := ListRow.along(side(), size.width(), RichRow.this.size.width())
    position.top := middle(size.height())
  }
  // a section's always; an item's while the pointer or the cursor is on its row, it is the one chosen on a touch screen, or
  // always where its look or the action says
  private val actionShows: Val[Boolean] = own(Val(actionOf().nonEmpty && (header() || look().exists(_.actionShown) ||
    actionOf().exists(_.shown) ||
    hovered() || (current() && cursorShown()) || (chosen() && Platform.touchSupport() && !Platform.pointerSupport()))))
  private var actionMade = false
  private def makeAction(): Unit = if (!actionMade) {
    actionMade = true
    actionButton.focusable @= false
    // (a header's glyph 6 short of the count in a block; in a tree, its glyph's end at the end, or the ⋮'s gap before
    // it; an item's glyph 6 short of its trailing pieces on the title's line, or at the end without any)
    from(if (!header()) end() - restTrail() - (if (restTrail() > 0.0) sizes.actionGap else 0.0) - sizes.headerMore +
      sizes.actionInset
      else if (blocks()) countStart() - sizes.headerMore - sizes.actionInset
      else end() - (if (owner.headersHaveMenus()) sizes.headerMore - sizes.moreOverlap else 0.0) - sizes.headerMore +
        sizes.actionInset,
      actionButton)
    actionButton.position.top := (if (header()) middle(sizes.headerMore) else lineMiddle() - sizes.headerMore / 2.0)
    children += actionButton
  }
  actionOf.attach(a => if (a.nonEmpty) makeAction())
  if (actionOf().nonEmpty) makeAction()
  /** Whether `along` (from the row's start edge) is on its action (its section's, or its item's), which a click there is for alone. */
  def onActionAt(along: Double): Boolean = actionMade && actionButton.visible() && {
    val b = actionButton
    val start = if (everyui.i18n.Direction.rtl()) size.width() - b.position.left() - b.size.width() else b.position.left()
    along >= start && along <= start + b.size.width()
  }
  private var emptyMade = false
  private def makeEmpty(): Unit = if (!emptyMade) {
    emptyMade = true
    children += emptyText
  }
  emptyLine.attach(e => if (e) makeEmpty())
  if (emptyLine()) makeEmpty()

  // ---- an item's meter (RichLook.meter): made the first time a row shows one, so others have none ----
  /** The meter's words at its end, muted, never cut: wrapped within the row's words where they are wider. */
  private[list] lazy val meterWords: TextView = new TextView {
    content := meterOf().map(_.words).getOrElse("")
    font.size @= sizes.meterPoints
    color := Theme.muted()
    maxWidth := math.max(20.0, end() - textStart())
    visible := meterOf().exists(_.words.nonEmpty)
  }
  // whether its words leave the bar too little room beside them, and so go on a line under it
  private lazy val meterStacked: Val[Boolean] = own(Val(meterWords.visible() &&
    meterWords.size.width() + sizes.meterWordsGap + RichRow.meterLeast > end() - textStart()))
  /** The meter's bar (EveryUI's own `ProgressBar`), in the room its words leave, its colour turning as it fills
    * (`RichMeter.tone`); a progress bar to a screen reader, its value its words. */
  private[list] lazy val meterBar: ProgressBar = new ProgressBar(RichRow.meterLeast, sizes.meterThick) {
    fraction := meterOf().map(_.filled).getOrElse(0.0)
    fill := meterOf().map(_.tone).getOrElse(Theme.accent())
    size.width := math.max(RichRow.meterLeast, end() - textStart() -
      (if (meterWords.visible() && !meterStacked()) meterWords.size.width() + sizes.meterWordsGap else 0.0))
    visible := meterOf().nonEmpty
    semantics := {
      val percent = math.round(meterOf().map(_.filled).getOrElse(0.0) * 100.0).toDouble
      Semantics("progressbar", range = Some(SemanticRange(percent, 0.0, 100.0, meterOf().map(_.said).getOrElse(""))))
    }
  }
  private var meterMade = false
  private def makeMeter(): Unit = if (!meterMade) {
    meterMade = true
    meterTall := (if (meterStacked()) sizes.meterThick + sizes.meterGap + meterWords.size.height()
      else math.max(sizes.meterThick, if (meterWords.visible()) meterWords.size.height() else 0.0))
    // under the title (and the detail), the bar and its words in the middle of their line, or the words under the bar
    val top = own(Val(titleTop() + title.size.height() + (if (tall()) detail.size.height() + sizes.lineGap else 0.0) +
      sizes.meterGap))
    from(textStart(), meterBar)
    meterBar.position.top := top() + (if (meterStacked()) 0.0 else (meterTall() - sizes.meterThick) / 2.0)
    from(if (meterStacked()) textStart() else end() - meterWords.size.width(), meterWords)
    meterWords.position.top := (if (meterStacked()) top() + sizes.meterThick + sizes.meterGap
      else top() + (meterTall() - meterWords.size.height()) / 2.0)
    children ++= List(meterBar, meterWords)
  }
  meterOf.attach(m => if (m.nonEmpty) makeMeter())
  if (meterOf().nonEmpty) makeMeter()

  // ---- a section's subtitle (RichSection.subtitle): made the first time a header shows one ----
  private val subtitleOf: Val[Option[String]] = own(Val(section().flatMap(_.subtitle).filter(_.nonEmpty)))
  // where the header's words start, from the start edge
  private val headingStart: Val[Double] = own(Val(if (blocks()) side()
    else sizes.listInset + sizes.chevronRoom + nest()))
  // the subtitle on one line, measured out of sight and taking no room: whether it fits beside the title
  private lazy val subtitleLine: TextView = new TextView {
    content := subtitleOf().getOrElse("")
    font.size @= sizes.subtitlePoints
  }
  private lazy val measuring: Container = new Container {
    size.width @= 0.0
    size.height @= 0.0
    visible @= false
    children += subtitleLine
  }
  // the room between the title's words and the header's count (its badge, in a tree)
  private lazy val besideRoom: Val[Double] = own(Val(heading.size.width() - heading.textStart -
    heading.label.size.width() - sizes.labelPad - (if (heading.badgeShown() > 0.0) heading.badgeShown() + sizes.labelPad
    else 0.0)))
  private lazy val beside: Val[Boolean] = own(Val(subtitleLine.size.width() <= besideRoom()))
  /** The section's subtitle, muted: on the title's line after it where it fits there, else under it, wrapped within the
    * header's words, never cut short; the header as tall as it needs. */
  private[list] lazy val subtitleText: TextView = new TextView {
    content := subtitleOf().getOrElse("")
    font.size @= sizes.subtitlePoints
    color := Theme.muted()
    maxWidth := math.max(20.0, if (beside()) besideRoom() else heading.size.width() - heading.textStart)
    visible := header() && subtitleOf().nonEmpty
  }
  private var subtitleMade = false
  private def makeSubtitle(): Unit = if (!subtitleMade) {
    subtitleMade = true
    from(headingStart() + heading.textStart + (if (beside()) heading.label.size.width() + sizes.subtitleGap else 0.0),
      subtitleText)
    subtitleText.position.top := (if (beside()) middle(subtitleText.size.height())
      else above() + line() - sizes.subtitleLift)
    subtitleUnder := (if (subtitleText.visible() && !beside())
      subtitleText.size.height() - sizes.subtitleLift + sizes.subtitleBelow else 0.0)
    children ++= List(measuring, subtitleText)
  }
  subtitleOf.attach(s => if (s.nonEmpty) makeSubtitle())
  if (subtitleOf().nonEmpty) makeSubtitle()

  // ---- a live item (RichLook.live): its bar made the first time a row shows one, so others have none ----
  /** The thin accent bar at a live item's start edge, as tall as its line less `liveInset` at each end, `liveFrom` in from
    * the row's edge: clear of the cursor's ring in a tree, and in a block in the margin beside it, clear of an avatar's
    * busy ring, which reaches into the block's padding. */
  private[list] lazy val liveBar: Container = new Container {
    size.width @= RichRow.liveWidth
    size.height := math.max(0.0, base() + extra() - 2.0 * sizes.liveInset)
    radius @= RichRow.liveWidth / 2.0
    backgroundColor := RichRow.liveEdge()
    visible := live()
    position.left := ListRow.along(sizes.liveFrom, RichRow.liveWidth, RichRow.this.size.width())
    position.top := above() + sizes.liveInset
  }
  private var liveMade = false
  private def makeLive(): Unit = if (!liveMade) {
    liveMade = true
    children += liveBar
  }
  live.attach(l => if (l) makeLive())
  if (live()) makeLive()

  // ---- an item that can be dragged (RichList.dragsItems): its grip made the first time a row shows one ----
  /** The grip at the start of an item's row while its list drags them: muted, in its own room before the avatar, shown
    * while the pointer is over the row or the cursor is on it, and on every row where there is no pointer. The whole
    * row drags, the grip only says so. */
  private[list] lazy val grip: MaterialIconView = new MaterialIconView(MaterialIcon.DragIndicator, sizes.gripSize) {
    color := Theme.muted()
    visible := gripRoom() > 0.0 && (hovered() || (current() && cursorShown()) ||
      (Platform.touchSupport() && !Platform.pointerSupport()))
    position.left := ListRow.along(side() - sizes.gripBefore, sizes.gripSize, RichRow.this.size.width())
    position.top := middle(sizes.gripSize)
  }
  private var gripMade = false
  private def makeGrip(): Unit = if (!gripMade) {
    gripMade = true
    children += grip
  }
  gripRoom.attach(g => if (g > 0.0) makeGrip())
  if (gripRoom() > 0.0) makeGrip()

  // ---- an expanded item (RichList.expansion): made the first time a row shows one, so others have none ----
  /** How tall the row's own line is, with the room above it in a block: the expansion goes under it. */
  private[list] def headHeight: Double = above() + base()
  // the text's width, from where the title starts to the row's end
  private lazy val bodyWidth: Val[Double] = own(Val(math.max(40.0, end() - textStart())))
  /** The expansion's text as Markdown. */
  private[list] lazy val markdown: MarkdownView = new MarkdownView(style = RichRow.textStyle) {
    content := expansionOf().filter(_.markdown).map(_.text).getOrElse("")
    size.width := bodyWidth()
    visible := expansionOf().exists(_.markdown)
  }
  /** The expansion's text as it is, where it is not Markdown. */
  private[list] lazy val plain: TextView = new TextView {
    content := expansionOf().filter(!_.markdown).map(_.text).getOrElse("")
    font.size @= RichRow.textStyle.points
    color := Theme.text()
    whiteSpace @= WhiteSpace.Normal
    wrapAnywhere @= true
    size.width := bodyWidth()
    visible := expansionOf().exists(!_.markdown)
  }
  private lazy val textHeight: Val[Double] = own(Val(
    if (expansionOf().exists(_.markdown)) markdown.size.height() else if (expansionOf().nonEmpty) plain.size.height() else 0.0))
  /** The expansion's actions as buttons, in order. */
  private[list] val buttons: Var[Vector[Button]] = own(Var(Vector.empty))
  // what the buttons were made for: each action's glyph, words and danger (they run whatever the expansion has now)
  private var shapesMade: List[(MaterialIcon, String, Boolean)] = Nil
  // the buttons' places from the start of their line, and how far down: as many in a line as fit, the next under them
  private lazy val flow: Val[Vector[(Double, Double)]] = own(Val {
    val room = bodyWidth() + sizes.buttonLead
    var x = 0.0
    var y = 0.0
    buttons().map { b =>
      if (x > 0.0 && x + b.size.width() > room) {
        x = 0.0
        y += b.size.height() + sizes.buttonRowGap
      }
      val at = (x, y)
      x += b.size.width() + sizes.buttonGap
      at
    }
  })
  // (the places read with the buttons they are for: one changes before the other has followed it)
  private lazy val barHeight: Val[Double] = own(Val {
    val bs = buttons()
    val at = flow()
    if (bs.isEmpty || at.size != bs.size) 0.0 else at(at.size - 1)._2 + bs(bs.size - 1).size.height()
  })
  private lazy val bodyTop: Val[Double] = own(Val(above() + base() - sizes.bodyLift))
  private lazy val barTop: Val[Double] = own(Val(bodyTop() + textHeight() +
    (if (textHeight() > 0.0) sizes.textGap else 0.0)))
  private lazy val body: Container = new Container {
    visible := expansionOf().nonEmpty
    children ++= List(markdown, plain)
  }
  private var bodyMade = false
  private var fading: Option[TaskInstance] = None
  private def makeBody(): Unit = if (!bodyMade) {
    bodyMade = true
    from(textStart(), markdown)
    markdown.position.top := bodyTop()
    from(textStart(), plain)
    plain.position.top := bodyTop()
    extra := (if (expansionOf().isEmpty) 0.0 else barTop() + barHeight() + sizes.bodyBelow - above() - base())
    children += body
    expansionOf.attach(e => showBody(e))
    showBody(expansionOf())
  }
  private def showBody(e: Option[RichExpansion]): Unit = {
    val actions = e.map(_.actions).getOrElse(Nil)
    val shapes = actions.map(a => (a.icon, a.label, a.danger))
    if (shapes != shapesMade) {
      shapesMade = shapes
      val old = buttons()
      body.children @= Vector[Component](markdown, plain)
      old.foreach(_.dispose())
      buttons @= actions.indices.toVector.map(i => button(i, actions(i)))
      body.children @= Vector[Component](markdown, plain) ++ buttons()
    }
    fading.foreach(_.cancel())
    fading = None
    body.opacity @= 1.0
    // the item just expanded fades in; one scrolled into view expanded is simply there
    val key = item().flatMap(_.item).map(owner.keyOf)
    if (e.nonEmpty && key.nonEmpty && owner.opening == key) {
      owner.opening = None
      if (everyui.perf.Quality.glides) {
        body.opacity @= 0.0
        val in = PartialAnimate(() => 0.0, (t: Double) => body.opacity @= t, () => 1.0).in(RichRow.fade.millis)
          .easing(Easing.cubicOut)
        val run = sequential(in, synchronous(body.opacity @= 1.0)).start()
        // (where the app runs no frame loop nothing would step it: shown at once)
        if (!everyui.task.Frames.running) {
          run.cancel()
          body.opacity @= 1.0
        }
        else fading = Some(run)
        // shown whole by then whatever happens, the loop held up or not
        if (fading.nonEmpty) Platform.after(RichRow.fade.toDouble / 1000.0 + 0.4, () => if (fading.exists(_ eq run)) {
          run.cancel()
          fading = None
          body.opacity @= 1.0
        })
      }
    }
  }
  // the expansion's action `i`: its words after its glyph, in the danger colour where it is dangerous, lit and ringed
  // while the cursor is on it as the row's action is
  private def button(i: Int, a: RichAction): Button = {
    val b = new Button(a.label, () => runButton(i), ButtonStyle.Text, Some(a.icon), sizes.buttonPoints)
    b.danger @= a.danger
    b.focusable @= false
    val on: Val[Boolean] = b.own(Val(current() && active() && owner.atButton() == i))
    b.backgroundColor := (if (on()) FocusLook.fillOf(Theme.controlLit())
      else if (b.event.pointer.over()) Theme.controlLit() else Color.Clear)
    b.borderWidth := (if (on()) 1.5 else 0.0)
    b.borderColor := FocusLook.ringOf(Theme.accent())
    b.position.left := ListRow.along(
      textStart() - sizes.buttonLead + flow().drop(i).headOption.map(_._1).getOrElse(0.0),
      b.size.width(), RichRow.this.size.width())
    b.position.top := barTop() + flow().drop(i).headOption.map(_._2).getOrElse(0.0)
    b
  }
  /** The expansion's action `i` run, where it has one. */
  private[list] def runButton(i: Int): Unit = {
    val a = expansionOf().map(_.actions).getOrElse(Nil).drop(i).headOption
    a.foreach(_.run())
  }
  expansionOf.attach(e => if (e.nonEmpty) makeBody())
  if (expansionOf().nonEmpty) makeBody()

  override def editStart: Double = textStart() - sizes.editBefore

  private def openSectionMore(): Unit = item().filter(_.header).foreach { l =>
    owner.list.current @= Some(l.key)
    l.groupHead match {
      case Some(g) => owner.openGroupMenu(g, Some(sectionMore), 0.0, 0.0)
      case None => owner.openSectionMenu(l.section, Some(sectionMore), 0.0, 0.0)
    }
  }

  private def openMore(): Unit = item().foreach { l =>
    l.item.foreach { t =>
      owner.list.current @= Some(l.key)
      owner.openMenu(t, Some(more), 0.0, 0.0)
    }
  }

  override def kind: String = "RichRow"
}

object RichRow {
  object defaults {
    /** The sizes every `RichList`'s rows are drawn at (`RichRowLook`): EveryUI's own under the app's tokens, followed
      * as they change, until the app gives its own. */
    val look: Policy[RichRowLook] = new Policy(RichRowLook.fromTokens)
  }

  val inset: Double = 12.0
  /** A meter's bar: how thick, how short it may be beside its words, the gap before them, and the gap above its line
    * (and between the bar and its words where they go under it). */
  val meterThick: Double = 6.0
  val meterLeast: Double = 24.0
  val meterWordsGap: Double = 8.0
  val meterGap: Double = 4.0
  /** A section's subtitle: its size, its gap after the title beside it, how far up into the header's line it starts
    * under the title, and the room under it there. */
  val subtitlePoints: Double = 12.0
  val subtitleGap: Double = 8.0
  val subtitleLift: Double = 6.0
  val subtitleBelow: Double = 6.0
  /** The room above and below an item's words, which a row that grows for them keeps. */
  val wordsPad: Double = 22.0
  val headerHeight: Double = 30.0
  /** How far a section's header in a group is set in under the group's: its chevron under the group's title. */
  val nest: Double = 22.0
  /** How big a header's ⋮ is. */
  val headerMore: Double = 28.0
  val shortHeight: Double = 44.0
  val tallHeight: Double = 60.0
  /** How tall the line an empty section shows (`RichSection.empty`) is. */
  val emptyHeight: Double = 36.0
  /** How big the avatar is in a row with a second line, and in one without. */
  val tallLead: Double = 38.0
  val shortLead: Double = 28.0

  /** In `RichStyle.Blocks`: how far a block is from the list's sides, and its padding inside. */
  val blockMargin: Double = 8.0
  val blockPad: Double = 6.0
  /** How round a block's corners are, and the gap between one block and the next. */
  val blockRadius: Double = 10.0
  val blockGap: Double = 8.0
  /** How tall a block's header bar is, and a group's caption, whose words sit `captionBelow` over the block after it. */
  val blockHeader: Double = 36.0
  val captionHeight: Double = 30.0
  val captionBelow: Double = 6.0
  /** How big the ▾ or ▸ at a block's header's end is. */
  val toggleSize: Double = 16.0

  /** How an expanded item's text is set (`RichExpansion`): a little smaller than the title, as a sidebar's are. */
  lazy val textStyle: MarkdownStyle = MarkdownStyle(points = 13.0, codePoints = 12.0, headings = List(1.3, 1.18, 1.08, 1.0,
    1.0, 0.92), spacing = 8.0, indent = 18.0, imageHeight = 240.0)
  /** How big an expanded item's buttons' words are, and how far a button's edge is before its words. */
  val buttonPoints: Double = 12.5
  val buttonLead: Double = buttonPoints * 1.1
  /** The room under an expanded item's buttons (or its text, without any). */
  val bodyBelow: Double = 8.0
  /** How long an item's text takes to fade in as it expands, in milliseconds. */
  val fade: Long = 160L

  /** A block's tint: the theme's `list.block`, else the text's colour, faintly, so it shows on any ground. */
  def blockTint(): Color = Theme.extra("list.block", Theme.text().withAlpha(0.05))

  /** `colour` drawn over `ground`, as it shows: `ground` where it is clear, itself where it is solid. */
  def over(ground: Color, colour: Color): Color = ground.blend(colour.withAlpha(ground.alpha), colour.alpha)

  /** How far a live item's bar is from the row's start edge, in a tree and in blocks alike. */
  val liveFrom: Double = 2.0
  /** How wide a live item's bar is (`RichLook.live`), and how far short of its line's top and bottom it stops. */
  val liveWidth: Double = 3.0
  val liveInset: Double = 9.0
  /** A live item's tint: the theme's `list.live`, else the accent, faintly, well under the item chosen's. */
  def liveTint(): Color = Theme.extra("list.live", Theme.accent().withAlpha(0.08))
  /** A live item's bar: the theme's `list.liveBar`, else the accent. */
  def liveEdge(): Color = Theme.extra("list.liveBar", Theme.accent())

  /** How big an item's grip is (`RichList.dragsItems`), how far before where the row's pieces start it begins (clear of
    * a live item's bar), and the room it takes before them. */
  val gripSize: Double = 16.0
  val gripBefore: Double = 4.0
  val gripRoom: Double = 14.0
}
