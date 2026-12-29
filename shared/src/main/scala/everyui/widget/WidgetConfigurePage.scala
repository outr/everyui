package everyui.widget

import everyui.component.{Button, ButtonStyle, Checkbox, Column, Component, Container, Row, ScrollContainer, TextView}
import everyui.event.Key
import everyui.focus.Focus
import everyui.i18n.Words
import everyui.kit.SearchField
import everyui.render.Platform
import everyui.theme.Theme
import reactify.*

/** What a widget's configure screen holds (`WidgetConfigure`), `width` across in `scroll`: the kind's name and
  * description, its choices, its settings, "Counts only" and the buttons. It shows at once, with what it asks the app
  * for loading in its place (`WidgetOffer`), so it can be left whatever becomes of that; Done waits for the choices, as
  * a widget draws from them, but not for a setting's options.
  *
  * It opens at what is chosen: the choice, or where the kind offers none the first setting's option, brought to the
  * middle of the view where it is out of it, and the focus on it where the keys or a remote move the focus. Not once
  * the person has scrolled, nor once they have moved the focus to an option.
  *
  * Where the choices are many (`WidgetKind.searchFrom`) there is a `search` field for them, which the screen has over what
  * scrolls: it opens far down a long list, and with a keyboard up there is little room under the field. */
private[widget] class WidgetConfigurePage(kind: WidgetKind, setup: Option[WidgetSetup], width: Double,
                                          scroll: ScrollContainer, done: Option[WidgetSetup] => Unit) {
  // what the widget was set to, where it was as this kind
  private val saved: Option[WidgetSetup] = setup.filter(_.kind == kind.key)
  private val ticked: Var[Set[String]] = Var(Set.empty[String])
  private var opened = false
  /** The field that narrows the choices, once they have come and are many. */
  val search: Var[Option[SearchField]] = Var(None)

  private val heading: Vector[Component] = Vector(
    TextView(kind.name, Theme.typeScale().size(Theme.typeScale().title, 22.0)),
    TextView.wrapped(kind.description, width, Theme.typeScale().size(Theme.typeScale().body, 14.0), Theme.muted()))
  private val counts = new Checkbox(Words("widget.countsOnly"), initial = saved.exists(_.countsOnly),
    Some(Words("widget.countsOnlyNote")), width = width)
  private val finish = new Button(Words.done, () => done(Some(chosen)), style = ButtonStyle.Filled)
  private val buttons: Container = Row(Theme.density().of(12.0), middle = true)(
    new Button(Words.cancel, () => done(None), style = ButtonStyle.Text), finish)
  private val choices: WidgetOffer[Vector[WidgetChoice]] =
    new WidgetOffer[Vector[WidgetChoice]]("choices of " + kind.key, kind.choices, width, o => offered(o), () => lay())
  private val settings: Vector[WidgetSettingPart] =
    kind.settings.map(s => new WidgetSettingPart(s, saved.flatMap(_.settings.get(s.key)), width, () => lay()))

  val column: Container = Column(Theme.density().of(12.0), padding = Theme.density().of(16.0))()
  // (the counts-only box, made for every kind and shown for a private one alone, taken apart with the rest)
  column.ownView(counts)
  settings.foreach(_.load())
  choices.load()

  private def lay(): Unit = if (!column.takenApart) {
    finish.enabled @= choices.answer.nonEmpty
    column.children @= heading ++ choices.now.components ++ settings.flatMap(_.components) ++
      (if (kind.privacy) Vector(counts) else Vector.empty) :+ buttons
    open()
  }

  // the choices by group, what is chosen as the screen opens among them
  private def offered(all: Vector[WidgetChoice]): WidgetPart = {
    ticked @= WidgetConfigure.initial(kind, all, setup).choices
    // a kind with one choice, or with pictures beside them, has rows of its own; the rest boxes as they were
    val rows = kind.single || all.exists(_.picture.nonEmpty)
    val groups = WidgetConfigure.grouped(all).map((group, held) => (group, held.map(c => c -> choice(c, rows))))
    val made = groups.flatMap(_._2)
    val titled: Vector[(Option[Component], Vector[(WidgetChoice, Component)])] = groups.map((group, held) =>
      (if (group.isEmpty) None
        else Some(TextView(group, Theme.typeScale().size(Theme.typeScale().body, 15.0), Theme.muted())), held))
    val none = if (all.isEmpty || all.size < kind.searchFrom) None else Some(searching(titled))
    val parts = none.toVector ++ titled.flatMap((title, held) => title.toVector ++ held.map(_._2))
    WidgetPart(parts, made.find((c, _) => ticked().contains(c.key)).orElse(made.headOption).map(_._2))
  }

  // the field for them, and what stands in their place where it finds none
  private def searching(titled: Vector[(Option[Component], Vector[(WidgetChoice, Component)])]): Component = {
    // what was found from its top, wherever the list was
    val made = new WidgetChoiceSearch(titled, width, () => scroll.scrollTo(0.0))
    made.field.exitFocus(Key.ArrowDown, column)
    column.exitFocus(Key.ArrowUp, made.field)
    search @= Some(made.field)
    made.none
  }

  private def choice(c: WidgetChoice, rows: Boolean): Component =
    if (rows) new WidgetChoiceRow(c, kind.single, ticked().contains(c.key),
      () => ticked @= WidgetSetup.pressed(kind, ticked(), c.key), width)
    else {
      val box = new Checkbox(c.label, initial = ticked().contains(c.key), width = width)
      box.checked.attach(on => ticked @= (if (on) ticked() + c.key else ticked() - c.key))
      box
    }

  private def chosen: WidgetSetup = WidgetSetup(kind.key,
    choices.answer.getOrElse(Vector.empty).map(_.key).filter(ticked().contains).toSet,
    kind.privacy && counts.checked(), settings.flatMap(_.kept).toMap)

  // at the first part that offers anything, once those before it have answered
  private def open(): Unit = if (!opened) {
    val offers: Vector[WidgetOffer[?]] = choices +: settings.map(_.offer)
    offers.find(o => o.answer.isEmpty || o.now.start.nonEmpty).flatMap(_.now.start).foreach { start =>
      opened = true
      // a turn later, once it is laid out
      Platform.later(() => if (!column.takenApart) openAt(start))
    }
  }

  private def openAt(start: Component): Unit = {
    val view = scroll.size.height()
    val height = start.size.height()
    val top = start.absoluteTop - scroll.content.absoluteTop
    if (scroll.offset() == 0.0 && top + height > view) scroll.scrollTo(top - (view - height) / 2.0)
    // from nothing, or from the buttons, which were all there was to focus as it loaded
    val unmoved = Focus.focused().forall(f => Focus.within(f, buttons) || !Focus.within(f, column))
    if (Focus.restores && unmoved) start.focus()
  }
}
