package everyui.picker

import everyui.async.Task
import everyui.component.*
import everyui.component.types.{Autofill, WhiteSpace}
import everyui.event.{Key, KeyEvent}
import everyui.focus.{FirstArrow, Focus}
import everyui.font.MaterialIcon
import everyui.i18n.{Direction, Words}
import everyui.keymap.{Chord, Command}
import everyui.kit.{Mirror, SearchField}
import everyui.layout.{FlowLayout, HorizontalLayout}
import everyui.list.{ListRow, VirtualList}
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys, Policy}
import everyui.theme.{Lighting, Theme}
import everyui.{Color, Shadow, ui}
import reactify.*

/** A field over a list of what matches it, for going to one of very many things by typing part of its name: a file, a
  * symbol, a command. Each change to the words asks `query` for the matches, once the typing pauses for `debounce`
  * seconds; an answer to words since changed is dropped, so a slow one never replaces a newer one. The list makes only
  * the rows that show (`everyui.list.VirtualList`), so tens of thousands of matches cost what a screenful does.
  *
  * It opens with the focus in the field, to be typed into at once, where a fine pointer or a remote is at hand; on a
  * phone, or where a finger opened it, it opens on the list, which a screen reader lands in and Back closes, and the
  * keyboard comes up only once the field is tapped, as a native switcher's does (`Focus.typesFirst`; `open`'s
  * `focusField` says otherwise).
  *
  * Up and Down (and the page keys) move through the matches from the field, Enter or a click chooses one, which closes
  * the picker and is heard on `chosen`; Enter pressed before the words typed are answered chooses the first match for
  * them once they are, and with none leaves the picker open. Escape, Back or a click outside closes it with nothing
  * chosen. Where a pointer is used, the row under the cursor (the first match, or the one in use) is drawn lit only once the keys move the
  * focus or the cursor (`lit`): one a click or a tap put up shows nothing lit, and Enter chooses that row lit or not,
  * so it counts as current, and the first arrow moves on from it and lights the row it comes to, as a quick open does
  * (a menu's first arrow, by contrast, only lights the entry the focus is on); typing lights nothing. One put up by a
  * key (a shortcut, Enter on a button) is lit at once, and so is every one on a television. A mouse shades the row it
  * rests on; a finger leaves none lit. Rows are `row`'s: by default the item's `labelOf` with what the query matched lit (`Match.spans`), and `detailOf` after it.
  *
  * Given `segments`, a row of chips over the list narrows the matches to one group (`groupOf`), on top of the query:
  * a model picker's providers, say, each with an icon before its words if it likes (`SegmentIcon`). The first segment
  * is chosen to begin with, and `Segment.all` shows every match.
  * A click or a tap chooses a chip, the focus going back to the field where there is a keyboard; from the field, Tab
  * and Shift+Tab go round the segments, and on a remote the chips sit between the field and the list, Left and Right
  * along them and OK choosing. Given `groupsOf`, a match is in each group it names, not the one `groupOf` does: a
  * "Recent" chip whose matches are each in their own group's chip too.
  *
  * Given `subtitleOf`, each row has a muted second line under its words where there are any (a description under a
  * name), and the rows are two lines tall.
  *
  * Given `toggles`, options the query reads (Match case, a regular expression, whole words: `PickerToggle`) are toggle
  * buttons at the field's end, and given `extraField`, a second, smaller field under it (a file mask: `PickerField`),
  * each shown only for its segments. Turning an option over, or typing in the second field (once the typing pauses),
  * asks the query again, and so does choosing a chip that shows or hides one, since the options in force have
  * changed. An option's chord (Alt+C, or Cmd+Option+C on a Mac, for Match case) turns it over from anywhere in the
  * picker, and its tooltip says so; on a remote the options are Right of the field (Left, right to left) and the
  * second field is below it, before the chips.
  *
  * Given a `heading`, its words are a muted line under the field (and the second field), over the chips and the list
  * they speak of: what is in effect among the choices ("Current: Auto"), say, where the button that opened the picker
  * shows only an icon. It wraps to the picker's width and follows its value; with no words it is not drawn and takes
  * no room. It is a label, never focused and no row of the list, and the field, which has the focus, says it after
  * its name.
  *
  * Given `inUse`, the matches it holds for the one in use (the model a conversation runs on, the topic shown) are drawn
  * apart from the rest, in an accent ring on a faint accent ground, their words in the accent (`ListRow.inUse`), and
  * the cursor starts on the first of them while no words narrow the list. Rows of the app's own (`row`) get the ring
  * and the ground, and read `inUse` for their words.
  *
  * {{{
  *   FilterPicker.show[File](q => index.search(q), _.path, _.name, _.folder, placeholder = "Go to file") { f =>
  *     open(f)
  *   }
  *
  *   new FilterPicker[Model](q => models.find(q), _.id, _.name, _.provider,
  *     segments = List(Segment.all("All"), Segment("local", "Local", Some(SegmentIcon(MaterialIcon.Computer))),
  *       Segment("acme", "Acme", Some(SegmentIcon.Url("/providers/acme.svg")))),
  *     groupOf = _.providerKey, heading = Some(Val("Current: " + current().name))).open()
  *
  *   lazy val find: FilterPicker[Hit] = new FilterPicker[Hit](q => search(q, find.segment(), matchCase(), mask()),
  *     _.id, _.name, _.where, segments = List(Segment.all("All"), Segment("files", "Files")), groupOf = _.kind,
  *     toggles = List(PickerToggle.matchCase(matchCase, Set("files"))),
  *     extraField = Some(PickerField.fileMask(mask, Set("files"))))
  * }}} */
class FilterPicker[T](query: String => Task[Vector[T]], keyOf: T => String, labelOf: T => String,
                      detailOf: T => String = (_: T) => "", placeholder: String = Words.search,
                      width: Double = FilterPicker.width, debounce: Double = FilterPicker.debounce,
                      row: Option[Var[String] => ListRow[T]] = None, segments: List[Segment] = Nil,
                      groupOf: T => String = (_: T) => "", toggles: List[PickerToggle] = Nil,
                      extraField: Option[PickerField] = None, heading: Option[Val[String]] = None,
                      inUse: T => Boolean = (_: T) => false, groupsOf: Option[T => Set[String]] = None,
                      subtitleOf: Option[T => String] = None) extends Container {
  /** A match chosen. */
  val chosen: Channel[T] = Channel[T]
  /** The words in the field. */
  val words: Var[String] = own(Var(""))
  /** The words the matches showing are for. */
  val answered: Var[Option[String]] = own(Var(None))
  /** The matches for the words, as `query` last answered. */
  val matches: Var[Vector[T]] = own(Var(Vector.empty))
  /** The key of the segment chosen: the first segment's to begin with, "" (every match) without segments. */
  val segment: Var[String] = own(Var(segments.headOption.map(_.key).getOrElse("")))
  /** The matches the list shows: those in the chosen segment. */
  val shown: Var[Vector[T]] = own(Var(Vector.empty))

  // as wide as asked, within the screen; as wide as a sheet is, as it goes up as one (`widen`)
  private var across = math.min(width, ui.size.width() - 32.0)
  // its room (`Theme.density`): round the field and under the list, the heading's and the chips' inset, the gap
  // before the options and between the chips, the gap under the chips, and the list's inset; read as it is made
  private val pickerPad = Theme.density().of(8.0)
  private val sidePad = Theme.density().of(12.0)
  private val optionGap = Theme.density().of(6.0)
  private val chipsGap = Theme.density().of(10.0)
  private val listInset = Theme.density().of(4.0)
  // an option's button's side, as the button draws it (`Theme.density`)
  private val optionSide = Theme.density().of(ToggleButton.side)
  private var asked = 0
  // which asking the matches showing answer, which one Enter waits for (0 for none), and the one still to begin once the
  // typing pauses
  private var settled = 0
  private var entered = 0
  private var pausing: Option[() => Unit] = None
  private val keyboard = Platform.keyboardSupport()
  // whether an arrow in the field has moved the cursor, lighting its row (the field keeps the arrows, so they bring no
  // focus into sight: `Focus.visible`)
  /** When the row under the cursor is drawn lit, and whether a mouse shades the row it rests on (`Lighting`): as the
    * app says (`Theme.lighting`) until it is given its own. */
  val lighting: Policy[Lighting] = own(Policy.follow(Theme.lighting))
  /** What the first arrow in the field does while the cursor's row is unlit (`FirstArrow`): as the app says
    * (`FilterPicker.defaults.firstArrow`: `MovesOn`, as a quick open does), until it is given its own. */
  val firstArrow: Policy[FirstArrow] = own(Policy.follow(FilterPicker.defaults.firstArrow))
  private val arrowed: Var[Boolean] = own(Var(false))
  /** How it goes up (`OverlayForm`): as the app says (`FilterPicker.defaults.presentation`: in the middle, a fifth of
    * the way down), until it is given its own. */
  val presentation: Policy[OverlayAsk => OverlayForm] = own(Policy.follow(FilterPicker.defaults.presentation))
  // whether a finger asked for it, known as it is made (`OverlayAsk.finger`)
  private val byTouch: Boolean = OverlayAsk.finger
  /** Whether the row under the cursor, what Enter chooses, is drawn lit, as its `lighting` says: by
    * default once the keys have moved the focus or the cursor (`Focus.visible`, or an arrow in the field), and always
    * where a remote moves the focus. Typing in the field lights nothing. */
  val lit: Val[Boolean] = own(Val(lighting().lit(true, Platform.remoteNavigation() || Focus.visible() || arrowed())))

  val field: TextInput = new TextInput(placeholder, false, across - pickerPad * 2.0) {
    // the matches move under the words while they are typed (the picker's keys); on a remote the arrows go down into
    // the list instead
    override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(e)
    override def keysListed: List[Command] =
      FilterPicker.this.keys.listed(new FilterPicker.KeyCtx(FilterPicker.this, KeyEvent(Key.Other, "")))
  }
  // words to find with, never a sign-in's: kept out of autofill and the password managers
  field.autofill @= Some(Autofill.Off)
  /** The options' toggle buttons, at the field's end: those for the segment chosen. Empty without `toggles`, and then
    * never placed, but taken apart with the picker all the same. */
  val toggleBar: Container = ownView(new Container {
    layout @= Some(HorizontalLayout(Theme.density().of(4.0), middle = true))
    children ++= toggles.map(button)
  })
  /** The second field, under the field, where there is one: shown for its segments. */
  val extraInput: Option[SearchField] = extraField.map { f =>
    new SearchField(f.placeholder, across - pickerPad * 2.0, MaterialIcon.FilterList) {
      literal @= true
      autofill @= Some(Autofill.Off)
      value @= f.text()
      tooltip @= f.placeholder + FilterPicker.said(f.chord)
      visible := f.shows(segment())
    }
  }
  /** The segments' chips, between the field and the list, wrapping to more rows where they are many; empty without
    * segments. */
  val chips: Container = new Container {
    layout @= Some(FlowLayout(optionGap, optionGap))
    size.width @= across - sidePad * 2.0
    children ++= segments.map(s => new SegmentChip(s, segment))
  }
  // a chip clicked or tapped where there is a keyboard gives the focus back to the field, where the arrows and Enter
  // move through the matches and choose (left on the chip, they reached the list no more); one chosen with Enter, by
  // the keys, keeps it, and on a remote the chips are a stop of their own, left by the arrows
  // (once the field has been typed in: opened on the list, a phone's chip tapped leaves the keyboard down)
  private var typing = false
  field.focused.attach(f => if (f) typing = true)
  if (keyboard && !Platform.remoteNavigation())
    chips.children().foreach(c => c.event.click.attach(_ =>
      if (everyui.event.Pointer.recent && typing) Platform.later(() => field.focus())))
  /** The heading's line, under the field (and the second field), over the chips and the list: muted words wrapped to
    * the picker's width, drawn only while there are words. Never focused, and no row of the list. */
  val headingLine: Option[TextView] = heading.map { h =>
    new TextView {
      whiteSpace @= WhiteSpace.Normal
      size.width @= across - sidePad * 2.0
      font.size @= Theme.typeScale().size(Theme.typeScale().small, 13.0)
      color := Theme.muted()
      content := h()
      visible := h().nonEmpty
    }
  }
  val list: VirtualList[T] = new VirtualList[T](shown, keyOf, labelOf,
    rowHeight = if (subtitleOf.nonEmpty) Theme.density().of(HighlightRow.twoLines)
      else VirtualList.defaults.look().rowHeight)(() =>
    row.map(make => make(words)).getOrElse(new HighlightRow[T](labelOf,
      (t: T) => Match.spans(words(), labelOf(t)).getOrElse(Nil), detailOf,
      subtitle = subtitleOf.getOrElse((_: T) => ""))))
  private val empty = new TextView {
    content := Words.noResults
    font.size @= Theme.typeScale().size(Theme.typeScale().body, 14.0)
    color := Theme.muted()
    visible := answered().nonEmpty && shown().isEmpty
  }
  private val rows: Val[Double] = own(Val(math.max(1, math.min(FilterPicker.rowsShown, shown().size)).toDouble))
  // where the heading (or the chips, or the list) starts: under the field, and under the second field where it shows
  private val below: Val[Double] = own(Val(field.size.height() + pickerPad * 2.0 +
    extraInput.filter(_.visible()).map(_.size.height() + pickerPad).getOrElse(0.0)))
  // where the chips (or the list) start: under the heading where it has words
  private val under: Val[Double] = own(Val(below() +
    headingLine.filter(_.content().nonEmpty).map(_.size.height() + pickerPad).getOrElse(0.0)))
  // the options the query reads, those the segment chosen shows
  private def inForce: List[String] =
    toggles.filter(_.shows(segment())).map(_.key) ++ extraField.filter(_.shows(segment())).map(_.key)
  private var forced = inForce
  /** The options' chords, in force while it is up. */
  private lazy val commands: List[Command] =
    toggles.flatMap(t => t.chord.map(c => command(t.key, t.name, c, t.shows, () => t.on @= !t.on()))) ++
      extraField.flatMap(f => f.chord.map(c => command(f.key, f.placeholder, c, f.shows,
        () => extraInput.foreach(_.focus()))))

  field.value.attach(v => if (words() != v) words @= v)
  words.attach { w =>
    if (field.value() != w) field.value @= w
    ask(w)
  }
  /** This picker's keys (`FilterPicker.keys`), to rebind, unbind or add to here alone. */
  val keys: Keys[FilterPicker.KeyCtx] = FilterPicker.keys.derive()
  private def keysOn(e: KeyEvent): Option[() => Unit] = keys.find(e, new FilterPicker.KeyCtx(this, e))
  // (a press given straight to the field: through the focus layer, a command runs where `keysFor` finds it)
  field.event.key.down.attach(k => keysOn(k).orElse(passing(k)).foreach(f => f()))

  // the cursor moved `by` rows (where the keys move it: with a keyboard), the first move, where nothing is lit, moving
  // on from the cursor's row as the next do and lighting the row it comes to: the cursor's row is what Enter chooses
  // unlit, so it counts as current (as in a quick open; a menu's first arrow only lights its entry)
  private[picker] def keyMove(by: Int): Option[() => Unit] = if (!keyboard) None else Some(() => moveBy(by))
  // without a keyboard the field keeps no arrow, which goes on into the list, moving its cursor as it goes
  private def passing(k: KeyEvent): Option[() => Unit] =
    if (keyboard || !FilterPicker.moves(k.key)) None
    else Some(() => moveBy(if (k.key == Key.ArrowDown) 1 else if (k.key == Key.ArrowUp) -1
      else if (k.key == Key.PageDown) FilterPicker.rowsShown else -FilterPicker.rowsShown))
  private def moveBy(by: Int): Unit = {
    val at = math.max(0, list.current().map(list.indexOf).getOrElse(0))
    // (or, where its `firstArrow` says `Lights`, the first only lights the cursor's row, as a menu's does)
    val lights = !lit() && firstArrow() == FirstArrow.Lights
    arrowed @= true
    if (!lights) list.moveTo(math.max(0, math.min(list.count - 1, at + by)))
  }
  // the segment `by` along, where there are segments
  private[picker] def keySegment(by: Int): Option[() => Unit] = if (segments.size > 1) Some(() => step(by)) else None
  field.submitted.attach(_ => enter())
  list.activated.attach(choose)
  // one click chooses, with a mouse too: it is a choice to make and be done with, not a list to pick rows in (where a
  // click only puts the cursor on a row and a double click opens it)
  list.clickActivates @= Some(true)
  list.inUse @= inUse
  // the row the cursor is on lit only once the keys have moved it, or with a remote: a picker a click or a tap put up
  // shows nothing lit (but the one in use, in its ring), Enter choosing the cursor's row lit or not and the first arrow
  // moving on from it; one put up by a key (a shortcut, Enter on a button) has it lit at once
  list.selectionShown := lit()
  // a mouse shades the row it rests on, each of which a click chooses; a finger, which rests nowhere, leaves none lit
  list.hoverShades := !Platform.remoteNavigation() && lighting().hover
  matches.attach(_ => narrow())
  segment.attach(_ => narrow())
  // an option turned over, or the second field's words changed, ask again; the app's query reads them
  toggles.foreach(t => follow(t.on, (_: Boolean) => ask(words())))
  extraField.foreach { f =>
    extraInput.foreach { e =>
      e.value.attach(v => if (f.text() != v) f.text @= v)
      follow(f.text, (v: String) => if (e.value() != v) e.value @= v)
      // Enter there chooses, as in the field; where a remote's keyboard hands the words back with Enter, it does not
      if (Platform.nativeInput()) e.submitted.attach(_ => enter())
    }
    follow(f.text, (_: String) => ask(words()))
  }
  segment.attach { _ =>
    if (inForce != forced) {
      forced = inForce
      ask(words())
    }
    wire()
  }
  if (segments.isEmpty) {
    field.exitFocus(Key.ArrowDown, list)
    list.exitFocus(Key.ArrowUp, field)
  } else {
    // on a remote the chips are a stop of their own between the field and the list, landed on at the one chosen
    field.exitFocus(Key.ArrowDown, chips)
    chips.exitFocus(Key.ArrowUp, field)
    chips.exitFocus(Key.ArrowDown, list)
    list.exitFocus(Key.ArrowUp, chips)
    segment.attach(_ => chip.foreach(chips.entryFocus))
    chip.foreach(chips.entryFocus)
  }
  wire()

  field.position.left @= pickerPad
  field.position.top @= pickerPad
  if (toggles.nonEmpty) {
    // the field short of the options at its end: the field's start on the right and the options on its left, right
    // to left
    field.size.width := across - pickerPad * 2.0 -
      (if (toggleBar.size.width() > 0.0) toggleBar.size.width() + optionGap else 0.0)
    Mirror.place(field, () => across, () => pickerPad)
    Mirror.place(toggleBar, () => across, () => across - pickerPad - toggleBar.size.width())
    toggleBar.position.top := pickerPad + (field.size.height() - toggleBar.size.height()) / 2.0
  }
  extraInput.foreach { e =>
    e.position.left @= pickerPad
    e.position.top := field.size.height() + pickerPad * 2.0
  }
  headingLine.foreach { l =>
    l.position.left @= sidePad
    l.position.top := below()
  }
  // the field, which has the focus, says the heading after its name; the line itself is plain words
  heading.foreach(h => field.accessibleDescription := h())
  chips.position.left @= sidePad
  chips.position.top := under()
  list.position.left @= listInset
  list.position.top := under() + (if (segments.isEmpty) 0.0 else chips.size.height() + chipsGap)
  list.size.width @= across - listInset * 2.0
  list.size.height := rows() * list.rowHeight
  empty.position.left @= Theme.density().of(20.0)
  empty.position.top := list.position.top() + (list.rowHeight - empty.size.height()) / 2.0
  size.width @= across
  size.height := list.position.top() + list.size.height() + pickerPad
  backgroundColor := Theme.raised()
  borderWidth @= 1.0
  borderColor := Theme.border()
  radius @= Theme.shape().corner(Theme.shape().menu, 10.0)
  shadow @= Some(Theme.elevation().of(Shadow(0.0, 8.0, 32.0, Color.Black.withAlpha(0.5))))
  children ++= (field :: (if (toggles.isEmpty) Nil else List(toggleBar))) ++ extraInput.toList ++
    headingLine.toList ++ List(chips, list, empty)

  /** Put it up, a fifth of the way down the screen, with `initial` in the field: over a dialog it is opened from, which
    * is there again once it closes, and in place of another picker on top. The focus starts in the field with
    * `focusField`, else on the list, the field focused (and a phone's keyboard brought up) once it is tapped; by
    * default as the platform and the press that opened it say (`Focus.typesFirst`). Given an `anchor` (the button that
    * opened it), it drops from it where its presentation says `Drop` (`OverlayDrop`); without one a `Drop` is put up a
    * fifth of the way down, as ever. */
  def open(initial: String = "", focusField: Boolean = Focus.typesFirst, anchor: Option[Component] = None): Unit = {
    typing = focusField
    arrowed @= false
    position.left := (window.root.size.width() - size.width()) / 2.0
    position.top := math.max(16.0, window.root.size.height() * 0.12)
    val first = if (focusField) field else list
    if (Modal.top.exists(_.kind == kind)) Modal.show(this, first, () => entered = 0, dim = false, centre = false)
    else Modal.over(this, first, () => entered = 0, dim = false, centre = false)
    // or up as its presentation says (`OverlayForm`): a fifth of the way down by default, or dropped from its anchor
    val fits = anchor.forall(a => OverlayDrop.fits(a, size.height(), window.root, 0.0))
    val form = presentation()(OverlayAsk(OverlayForm.Centred, byTouch, fits, ui.size.width()))
    if (form == OverlayForm.Sheet) {
      widen()
      OverlaySheet.raise(this)
    }
    else if (form == OverlayForm.Full) OverlaySheet.cover(this)
    else if (form == OverlayForm.Drop) anchor.foreach(a => OverlayDrop.place(this, a))
    // the options' chords ahead of the screen's and the app's own while it is up: the picker's own keymap
    // (`Modal.keymap`), in its window
    if (commands.nonEmpty) Modal.keymap(this).foreach(k => commands.foreach(c => k.add(c)))
    if (words() == initial) ask(initial) else words @= initial
  }

  /** Up as a sheet: as wide as the screen, up to the widest a sheet is drawn (`OverlaySheet.widest`), as a menu's
    * sheet is, its parts with it. */
  private def widen(): Unit = {
    across = math.min(window.root.size.width(), OverlaySheet.widest())
    if (toggles.isEmpty) field.size.width @= across - pickerPad * 2.0
    else {
      field.size.width := across - pickerPad * 2.0 -
        (if (toggleBar.size.width() > 0.0) toggleBar.size.width() + optionGap else 0.0)
      Mirror.place(field, () => across, () => pickerPad)
      Mirror.place(toggleBar, () => across, () => across - pickerPad - toggleBar.size.width())
    }
    extraInput.foreach(_.size.width @= across - pickerPad * 2.0)
    chips.size.width @= across - sidePad * 2.0
    headingLine.foreach(_.size.width @= across - sidePad * 2.0)
    list.size.width @= across - listInset * 2.0
    size.width @= across
  }

  /** Take it down, with nothing chosen. */
  def close(): Unit = Modal.remove(this)

  /** Ask `query` for `w`, once the typing has paused, keeping the answer only while `w` are still the words. */
  private def ask(w: String): Unit = {
    asked += 1
    val mine = asked
    val run = () => if (mine == asked) {
      pausing = None
      query(w).map { found =>
        if (mine == asked) {
          settled = mine
          answered @= Some(w)
          matches @= found
          if (entered == mine) {
            entered = 0
            list.currentItem.foreach(choose)
          }
        }
      }.start()
    }
    if (debounce <= 0.0) run()
    else {
      pausing = Some(run)
      Platform.after(debounce, () => if (mine == asked && pausing.nonEmpty) run())
    }
  }

  /** Enter in the field: the match under the cursor chosen, of those for the words as they are. While the list still
    * shows what other words found, they are asked for at once and the first of the answer is chosen as it comes; with
    * none, the picker stays open. (Where the platform's own keyboard hands the words back, Enter there ends the typing.) */
  private def enter(): Unit =
    if (settled == asked || !Platform.nativeInput()) list.currentItem.foreach(choose)
    else {
      entered = asked
      pausing.foreach(run => run())
    }

  /** An option's toggle button, shown for its segments, its chord in its tooltip. */
  private def button(t: PickerToggle): ToggleButton =
    new ToggleButton(t.on, t.name, t.icon, if (t.icon == MaterialIcon.Empty) t.label else "") {
      tooltip @= t.name + FilterPicker.said(t.chord)
      visible := t.shows(segment())
      // a hidden one takes no room in the row
      size.width := (if (t.shows(segment())) optionSide else 0.0)
    }

  /** An option's chord, which runs `run` while the segment chosen `shows` the option. */
  private def command(key: String, name: String, chord: Chord, shows: String => Boolean, run: () => Unit): Command = {
    val c = new Command("picker." + key, name, List(chord), run)
    c.enabled := shows(segment())
    c
  }

  /** The arrows' ways between the field, the options, the second field, the chips and the list, as the segment chosen
    * shows them: Right of the field to the options (Left, right to left), and down from either to the second field,
    * then the chips, then the list. Without options or a second field, the ways are as they were. */
  private def wire(): Unit = if (toggles.nonEmpty || extraField.nonEmpty) {
    val bar = if (toggles.exists(_.shows(segment()))) Some(toggleBar) else None
    val extra: Option[Container] = extraInput.filter(_ => extraField.exists(_.shows(segment())))
    val next: Container = if (segments.isEmpty) list else chips
    val onward = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
    val back = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft
    field.dropExit(onward)
    bar.foreach { b =>
      field.exitFocus(onward, b)
      b.exitFocus(back, field)
      b.exitFocus(Key.ArrowUp, field)
      b.exitFocus(Key.ArrowDown, extra.getOrElse(next))
    }
    field.exitFocus(Key.ArrowDown, extra.getOrElse(next))
    extra.foreach { e =>
      e.exitFocus(Key.ArrowUp, field)
      e.exitFocus(Key.ArrowDown, next)
    }
    next.exitFocus(Key.ArrowUp, extra.getOrElse(field))
  }

  /** The chip of the segment chosen. */
  private def chip: Option[Component] = chips.children().find {
    case c: SegmentChip => c.segment.key == segment()
    case _ => false
  }

  /** The segment `by` along from the one chosen, round from the last to the first. */
  private def step(by: Int): Unit = {
    val at = math.max(0, segments.indexWhere(_.key == segment()))
    segment @= segments((at + by + segments.size) % segments.size).key
  }

  /** The matches in the chosen segment shown, the first of them under the cursor. */
  private def narrow(): Unit = {
    val key = segment()
    // (in every group it is in, where it is in several: `groupsOf`)
    shown @= (if (key.isEmpty) matches()
      else matches().filter(t => groupsOf.map(f => f(t).contains(key)).getOrElse(groupOf(t) == key)))
    // the cursor on the one in use while no words narrow them, else on the first
    if (shown().nonEmpty) list.moveTo(if (words().trim.nonEmpty) 0 else math.max(0, shown().indexWhere(inUse)))
  }

  private def choose(t: T): Unit = {
    close()
    chosen @= t
  }

  override def kind: String = "FilterPicker"
}

object FilterPicker {
  /** The app's values every picker follows until it is given its own. */
  object defaults {
    /** What the first arrow in a picker a click or a tap put up does (`FirstArrow`): `MovesOn` from the cursor's row,
      * lighting the one it comes to, by default (Matt's ruling of 2026-11-30, 7fab2019). */
    val firstArrow: Policy[FirstArrow] = new Policy[FirstArrow](FirstArrow.MovesOn)
    /** How a picker goes up (`OverlayForm`): `Centred`, in the middle a fifth of the way down the screen. */
    val presentation: Policy[OverlayAsk => OverlayForm] =
      new Policy[OverlayAsk => OverlayForm](_ => OverlayForm.Centred)
  }
  /** What a picker's key commands act on: the picker, and the press. */
  final class KeyCtx(val picker: FilterPicker[?], val event: KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)

  /** Every picker's keys (`everyui.seam.Keys`), in its field: with a keyboard, Up and Down move the cursor among the
    * matches ("picker.up", "picker.down") and the page keys a page of them ("picker.pageUp", "picker.pageDown"); with
    * segments, Tab and Shift+Tab go to the next and the one before ("picker.nextSegment", "picker.previousSegment").
    * The options' own chords are the picker's keymap while it is up (`Modal.keymap`). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("picker.down", "keys.down", "ArrowDown")(_.picker.keyMove(1)),
    command("picker.up", "keys.up", "ArrowUp")(_.picker.keyMove(-1)),
    command("picker.pageDown", "keys.pageDown", "PageDown")(_.picker.keyMove(rowsShown)),
    command("picker.pageUp", "keys.pageUp", "PageUp")(_.picker.keyMove(-rowsShown)),
    command("picker.nextSegment", "keys.nextSegment", "Tab")(_.picker.keySegment(1)),
    command("picker.previousSegment", "keys.previousSegment", "Shift+Tab")(_.picker.keySegment(-1)))

  val width: Double = 640.0
  /** How long the typing pauses before the query is asked, in seconds. */
  val debounce: Double = 0.12
  /** How many rows show before the list scrolls. */
  val rowsShown: Int = 12

  /** Whether `key` moves the cursor among the matches: the arrows up and down, and the page keys. */
  def moves(key: Key): Boolean =
    key == Key.ArrowUp || key == Key.ArrowDown || key == Key.PageUp || key == Key.PageDown

  /** What a tooltip says after an option's name: its chord, " (Alt+C)"; nothing without one. */
  def said(chord: Option[Chord]): String = chord.map(c => " (" + c.label + ")").getOrElse("")

  /** A picker put up at once, the focus in its field or not as `open` has it; `choose` hears what is chosen. */
  def show[T](query: String => Task[Vector[T]], keyOf: T => String, labelOf: T => String,
              detailOf: T => String = (_: T) => "", placeholder: String = Words.search, initial: String = "",
              inUse: T => Boolean = (_: T) => false, focusField: Boolean = Focus.typesFirst)
             (choose: T => Unit): FilterPicker[T] = {
    val picker = new FilterPicker[T](query, keyOf, labelOf, detailOf, placeholder, inUse = inUse)
    picker.chosen.attach(choose)
    picker.open(initial, focusField)
    picker
  }
}
