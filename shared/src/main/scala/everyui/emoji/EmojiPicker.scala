package everyui.emoji

import everyui.component.{Component, Container, Modal, ScrollContainer, TextView}
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.i18n.{Direction, Words}
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}
import everyui.kit.SearchField
import everyui.list.ListRow
import everyui.render.Platform
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A grid of emoji to choose from: a field over it searching their names and words (`Emoji.search`), a tab for each
  * category and one for those this device used last (kept between runs), one for each group of the app's own emoji
  * (`CustomEmoji`, drawn as their pictures and chosen as their `:name:`), and a skin tone for those that take one, kept
  * too. A click or a tap on one, or Enter on the one the arrows light, chooses it (`chosen`). Under the grid, the name
  * of the one lit or under the pointer (`:tada:`). Only one category, or what the search finds, is made at a time.
  *
  * {{{
  *   EmojiPicker.open(button, emoji => composer.insert(emoji))     // under a button, closed once one is chosen
  *   val picker = new EmojiPicker                                  // or in a panel of the app's
  *   picker.chosen.attach(emoji => field.insert(emoji))
  * }}} */
class EmojiPicker(columns: Int = EmojiPicker.columns) extends Container {
  /** An emoji chosen, in the skin tone set where it takes one. */
  val chosen: Channel[String] = Channel[String]
  /** The skin tone (0 for none, 1, the lightest, to 5), kept on this device. */
  val tone: Var[Int] = own(Var(EmojiPicker.savedTone()))
  /** What the search field holds. */
  val query: Var[String] = own(Var(""))
  /** The category shown, by its index in `Emoji.categories`; -1 for those used last. */
  val category: Var[Int] = own(Var(if (EmojiPicker.recent().nonEmpty) -1 else 0))

  // its cells, room and gaps (`Theme.density`), its corners (`Theme.shape`) and its words (`Theme.typeScale`), read as
  // it is made
  private val cell = Theme.density().of(EmojiPicker.cell)
  private val across = columns * cell
  private val pad = Theme.density().of(8.0)
  private val gap = Theme.density().of(4.0)
  private val space = Theme.density().of(6.0)
  private val nameLine = Theme.density().of(16.0)
  private val cellCorner = Theme.shape().of(6.0)
  private val points = Theme.typeScale().size(Theme.typeScale().title, EmojiPicker.points)
  private val field = new SearchField(EmojiWords.search, across - cell - gap)
  // what shows: what the search finds, else the category's, else those used last
  private val shown: Val[Vector[EmojiEntry]] = own(Val {
    val q = query().trim
    if (q.nonEmpty) Emoji.search(q, 200)
    else if (category() < 0) EmojiPicker.recent().flatMap(e => Emoji.entry(e).toVector)
    else if (category() >= Emoji.categories.size)
      CustomEmoji.all().map(Emoji.custom).filter(_.category == category())
    else Emoji.all.filter(_.category == category())
  })
  // the one the arrows light, by its place among those showing, and the one under the pointer
  private val lit: Var[Int] = own(Var(0))
  private val pointed: Var[Option[EmojiEntry]] = own(Var(None))

  private val toneButton = new Container {
    private val glyph = new TextView {
      content := Emoji.withTone("✋", tone())
      font.size @= Theme.typeScale().size(Theme.typeScale().title, 18.0)
    }
    size.width @= cell
    size.height @= SearchField.defaults.look().height
    radius @= Theme.shape().corner(Theme.shape().button, 6.0)
    focusable @= true
    tooltip @= EmojiWords.skinTone
    semantics @= Semantics.button(EmojiWords.skinTone)
    backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit())
      else if (event.pointer.over()) Theme.controlLit() else Theme.control())
    glyph.position.center := size.center()
    glyph.position.middle := size.middle()
    children += glyph
    event.click.attach { e =>
      e.consume()
      tone @= (tone() + 1) % 6
    }
  }
  // a tab for those used last, one for each category, led by an emoji of its own, and one for each group of the app's
  // own emoji (`CustomEmoji`), led by its first
  private val groups: Vector[String] = CustomEmoji.groups
  private val tabFaces: Vector[(Int, String)] = Vector(-1 -> "🕘") ++
    Vector("😀", "👋", "🐶", "🍎", "✈️", "⚽", "💡",
      "❤️", "🏳️").zipWithIndex.map { case (face, i) => i -> face } ++
    groups.map(g => Emoji.customCategory(g) -> CustomEmoji.all().find(_.group == g).map(_.code).getOrElse(""))
  private val tabs: Vector[Container] = tabFaces.map { case (c, face) =>
    val name = if (c < 0) EmojiWords.recent
      else if (c >= Emoji.categories.size) EmojiWords.group(groups(c - Emoji.categories.size))
      else EmojiWords.category(c)
    new Container {
      private val glyph = CustomEmoji.of(face).map(e => new CustomEmojiView(e, Theme.density().of(18.0)))
        .getOrElse(new TextView {
          content @= face
          font.size @= Theme.typeScale().size(Theme.typeScale().body, 16.0)
        })
      size.width @= across / tabFaces.size
      size.height @= cell * 0.9
      radius @= cellCorner
      focusable @= false
      tooltip @= name
      semantics @= Semantics.button(name)
      backgroundColor := (if (query().trim.isEmpty && category() == c) Theme.controlLit()
        else if (event.pointer.over()) Theme.control() else everyui.Color.Clear)
      glyph.position.center := size.center()
      glyph.position.middle := size.middle()
      children += glyph
      event.click.attach { e =>
        e.consume()
        query @= ""
        category @= c
      }
    }
  }
  private val tabRow = new Container {
    size.width @= across
    size.height @= cell * 0.9
  }
  tabs.zipWithIndex.foreach { case (t, i) =>
    t.position.left := ListRow.along(i * (across / tabFaces.size), t.size.width(), across)
    tabRow.children += t
  }
  // (room for the page's scrollbar beside the last column)
  private val grid = new ScrollContainer {
    size.width @= across + EmojiPicker.gutter
    size.height @= cell * EmojiPicker.rows
  }
  // the cells, which take the focus from the field (Down) and keep the arrows and Enter while they have it
  private val cells: Container = new Container {
    size.width @= across
    focusable @= true

    override def keysFor(e: KeyEvent): Option[() => Unit] = EmojiPicker.this.keys.find(e, EmojiPicker.this)
    override def keysListed: List[everyui.keymap.Command] = EmojiPicker.this.keys.listed(EmojiPicker.this)
  }
  grid.content.children += cells
  private val name = new TextView {
    content := pointed().orElse(shown().lift(lit())).flatMap(_.shortcodes.headOption).map(n => ":" + n + ":")
      .getOrElse(if (shown().isEmpty) EmojiWords.none else "")
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 12.0)
    color := Theme.muted()
    textOverflow @= everyui.component.types.TextOverflow.Ellipsis
    maxWidth @= across
  }

  size.width @= across + EmojiPicker.gutter + pad * 2.0
  field.position.left @= pad
  field.position.top @= pad
  toneButton.position.left := ListRow.along(pad + across - cell, cell, size.width())
  toneButton.position.top @= pad
  tabRow.position.left @= pad
  tabRow.position.top @= pad + SearchField.defaults.look().height + space
  grid.position.left @= pad
  grid.position.top := tabRow.position.top() + tabRow.size.height() + gap
  name.position.left @= pad
  name.position.top := grid.position.top() + grid.size.height() + space
  size.height := name.position.top() + nameLine + pad
  backgroundColor := Theme.raised()
  radius @= Theme.shape().corner(Theme.shape().card, 12.0)
  borderWidth @= 1.0
  borderColor := Theme.border()
  children ++= List(field, toneButton, tabRow, grid, name)

  field.value.attach(v => if (query() != v) query @= v)
  query.attach(q => if (field.value() != q) field.value @= q)
  field.submitted.attach(_ => shown().lift(lit()).foreach(choose))
  shown.attach(_ => draw())
  tone.attach { t =>
    EmojiPicker.keepTone(t)
    draw()
  }
  draw()

  /** The emoji shown made again as cells, a row of `columns` at a time, the first lit. */
  private def draw(): Unit = {
    val all = shown()
    lit @= 0
    pointed @= None
    grid.scrollTo(0.0)
    cells.children.replaceMaking(all.indices.toVector.map(i => made(all(i), i)))
    cells.size.height @= math.ceil(all.size.toDouble / columns) * cell
  }

  private def made(e: EmojiEntry, i: Int): Container = new Container {
    // one of the app's own as its picture, as large as the others are drawn
    private val glyph = Emoji.customOf(e).map(c => new CustomEmojiView(c, points * 1.2))
      .getOrElse(new TextView {
        content @= Emoji.withTone(e.emoji, tone())
        font.size @= points
      })
    size.width @= cell
    size.height @= cell
    radius @= cellCorner
    position.left := ListRow.along((i % columns) * cell, cell, across)
    position.top @= (i / columns) * cell
    semantics @= Semantics.button(e.shortcodes.headOption.getOrElse(e.emoji))
    // lit where the arrows are, while the grid has the focus and it is drawn (not on a phone opened on the grid)
    backgroundColor := (if (lit() == i && cells.focusShown()) FocusLook.fillOf(Theme.controlLit())
      else if (event.pointer.over()) Theme.control() else everyui.Color.Clear)
    glyph.position.center := size.center()
    glyph.position.middle := size.middle()
    children += glyph
    event.pointer.enter.attach(_ => pointed @= Some(e))
    event.pointer.leave.attach(_ => if (pointed().contains(e)) pointed @= None)
    event.click.attach { ev =>
      ev.consume()
      choose(e)
    }
  }

  /** `e` chosen: kept as used last, and heard (`chosen`) in the skin tone set. */
  def choose(e: EmojiEntry): Unit = {
    val emoji = Emoji.withTone(e.emoji, tone())
    EmojiPicker.used(e.emoji)
    chosen @= emoji
  }

  /** Its keys (`EmojiPicker.keys`), the grid's while it has the focus, to rebind, unbind or add to here alone. */
  lazy val keys: Keys[EmojiPicker] = EmojiPicker.keys.derive()

  // the light moved `by` cells through the grid, kept in sight
  private[emoji] def step(by: Int): Unit = {
    val n = shown().size
    val next = lit() + by
    if (n > 0) {
      lit @= math.max(0, math.min(n - 1, next))
      val top = (lit() / columns) * cell
      if (top < grid.offset()) grid.scrollTo(top)
      else if (top + cell > grid.offset() + grid.size.height()) grid.scrollTo(top + cell - grid.size.height())
    }
  }
  // the one the light is on chosen; Up from the first row back to the field, else a row up
  private[emoji] def chooseLit(): Unit = shown().lift(lit()).foreach(choose)
  private[emoji] def up(): Unit = if (lit() < columns) field.focus() else step(-columns)
  private[emoji] def perRow: Int = columns
  field.exitFocus(Key.ArrowDown, cells)
  // (a press given straight to the grid: through the focus layer, a command runs where `keysFor` finds it)
  cells.event.key.down.attach(k => cells.keysFor(k).foreach(f => f()))

  override def focus(): Unit = field.focus()

  override def kind: String = "EmojiPicker"
}

object EmojiPicker {
  private def command(id: String, word: String, chord: String)(run: EmojiPicker => Unit): KeyCommand[EmojiPicker] =
    new KeyCommand[EmojiPicker](id, () => Words(word), List(Chord.parse(chord)), p => Some(() => run(p)))

  /** Every emoji picker's keys while its grid has the focus (`everyui.seam.Keys`): the arrows move the light, Down and
    * Up a row ("emoji.down", "emoji.up": Up from the first row back to the field), the arrow the words run towards to the
    * next and the other back ("emoji.next", "emoji.previous"), and Enter chooses the one lit ("emoji.choose"). */
  val keys: Keys[EmojiPicker] = Keys[EmojiPicker](
    command("emoji.down", "keys.down", "ArrowDown")(p => p.step(p.perRow)),
    command("emoji.up", "keys.up", "ArrowUp")(p => p.up()),
    command("emoji.next", "keys.next", "Onward")(p => p.step(1)),
    command("emoji.previous", "keys.previous", "Backward")(p => p.step(-1)),
    command("emoji.choose", "keys.choose", "Enter")(p => p.chooseLit()))

  /** How many emoji a row holds, how big a cell is, how big an emoji in it is, and how many rows show. */
  val columns: Int = 8
  val cell: Double = 38.0
  val points: Double = 24.0
  val rows: Int = 6
  /** The room kept beside the grid for a scrollbar. */
  val gutter: Double = 12.0
  /** How many emoji the device keeps as used last. */
  val recentCount: Int = 24

  private val recentKey = "everyui.emoji.recent"
  private val toneKey = "everyui.emoji.tone"
  private val kept: Var[Vector[String]] = Var(Platform.setting(recentKey).split(" ").toVector.filter(_.nonEmpty))

  /** The emoji this device used last, the latest first. */
  def recent(): Vector[String] = kept()

  /** `emoji` used: first among those used last, kept on this device. */
  def used(emoji: String): Unit = {
    kept @= (emoji +: kept().filterNot(_ == emoji)).take(recentCount)
    Platform.saveSetting(recentKey, kept().mkString(" "))
  }

  private[emoji] def savedTone(): Int = Platform.setting(toneKey).toIntOption.filter(t => t >= 0 && t <= 5).getOrElse(0)
  private[emoji] def keepTone(t: Int): Unit = Platform.saveSetting(toneKey, t.toString)

  /** A picker under `anchor` (over it where below has no room): closed once an emoji is chosen, which `picked`
    * hears, or as Escape, a click elsewhere or Back closes it. The focus starts in its search with `focusField`, else
    * on the grid, the search focused (and a phone's keyboard brought up) once it is tapped; by default as the
    * platform and the press that opened it say (`Focus.typesFirst`: on a phone, the grid). */
  def open(anchor: Component, picked: String => Unit, focusField: Boolean = Focus.typesFirst): EmojiPicker = {
    val picker = new EmojiPicker
    // its margin from the window's edges and its gap from the anchor (`Theme.density`), read as it opens
    val margin = Theme.density().of(8.0)
    val gap = Theme.density().of(4.0)
    val left = anchor.absoluteLeft
    val top = anchor.absoluteTop
    picker.position.left := math.max(margin, math.min(
      if (Direction.rtl()) left + anchor.size.width() - picker.size.width() else left,
      picker.window.root.size.width() - picker.size.width() - margin))
    picker.position.top := {
      val under = top + anchor.size.height() + gap
      if (under + picker.size.height() <= picker.window.root.size.height() - margin) under
      else math.max(margin, top - picker.size.height() - gap)
    }
    picker.chosen.attach { emoji =>
      Modal.remove(picker)
      picked(emoji)
    }
    Modal.over(picker, if (focusField) picker.field else picker.cells, dim = false, centre = false)
    picker
  }
}
