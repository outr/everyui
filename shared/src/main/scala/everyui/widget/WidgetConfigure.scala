package everyui.widget

import everyui.component.{Button, ButtonStyle, Checkbox, Column, Component, Row, ScrollContainer, TextView}
import everyui.i18n.Words
import everyui.picker.{Segment, SegmentChip}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** A widget's configure screen, shown as it is placed and as it is set again: its kind's choices by group with a box
  * each (several mail accounts, calendars across accounts, any mix), or a radio button where the kind takes one
  * (`WidgetKind.single`), their pictures beside them where they have any, each of its settings as a row of chips of which
  * one is lit (`WidgetKind.settings`), "Counts only" where the kind offers it, and Cancel and Done. `done` hears the
  * setup chosen, or None for Cancel. */
object WidgetConfigure {
  /** The choices by group, the groups in the order they first come and each one's choices in theirs. */
  def grouped(choices: Vector[WidgetChoice]): Vector[(String, Vector[WidgetChoice])] =
    choices.map(_.group).distinct.map(g => g -> choices.filter(_.group == g))

  /** What is chosen as the screen opens: what the widget was set to, or the kind's defaults among what is offered where
    * nothing was chosen (`WidgetSetup.resolved`), as the widget draws them. */
  def initial(kind: WidgetKind, offered: Vector[WidgetChoice], setup: Option[WidgetSetup]): WidgetSetup =
    WidgetSetup.resolved(kind, offered, setup)

  def show(kind: WidgetKind, setup: Option[WidgetSetup], done: Option[WidgetSetup] => Unit): Unit = {
    ui.backgroundColor := Theme.background()
    val width = math.max(200.0, math.min(ui.size.width() - Theme.density().of(32.0), 520.0))
    val scroll = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    ui.children += scroll
    kind.choices().map { offered =>
      Platform.later(() => scroll.content.children += page(kind, offered, initial(kind, offered, setup), width, done))
    }.start()
  }

  private def page(kind: WidgetKind, offered: Vector[WidgetChoice], chosen: WidgetSetup, width: Double,
                   done: Option[WidgetSetup] => Unit): Component = {
    val ticked = reactify.Var(chosen.choices)
    // a kind with one choice, or with pictures beside them, has rows of its own; the rest boxes as they were
    val rows = kind.single || offered.exists(_.picture.nonEmpty)
    def choice(c: WidgetChoice): Component =
      if (rows) new WidgetChoiceRow(c, kind.single, ticked().contains(c.key),
        () => ticked @= WidgetSetup.pressed(kind, ticked(), c.key), width)
      else {
        val box = new Checkbox(c.label, initial = ticked().contains(c.key), width = width)
        box.checked.attach(on => ticked @= (if (on) ticked() + c.key else ticked() - c.key))
        box
      }
    val counts = new Checkbox(Words("widget.countsOnly"), initial = chosen.countsOnly,
      Some(Words("widget.countsOnlyNote")), width = width)
    // each setting's option, as the widget has it now (`WidgetSetup.settled`)
    val picked = kind.settings.map(s => s -> reactify.Var(chosen.settings.getOrElse(s.key, s.default)))
    val settings: Vector[Component] = picked.flatMap { (s, v) =>
      val chips = Row(Theme.density().of(8.0))(s.options.map(o => new SegmentChip(Segment(o.key, o.label), v))*)
      val note: Vector[Component] = if (s.note.isEmpty) Vector.empty
        else Vector(TextView.wrapped(s.note, width, Theme.typeScale().size(Theme.typeScale().small, 13.0),
          Theme.muted()))
      Vector(TextView(s.label, Theme.typeScale().size(Theme.typeScale().body, 15.0), Theme.muted()), chips) ++ note
    }
    val groups: Vector[Component] = grouped(offered).flatMap { (group, choices) =>
      val heading: Vector[Component] = if (group.isEmpty) Vector.empty
        else Vector(TextView(group, Theme.typeScale().size(Theme.typeScale().body, 15.0), Theme.muted()))
      heading ++ choices.map(choice)
    }
    val finish = () => done(Some(WidgetSetup(kind.key, offered.map(_.key).filter(ticked().contains).toSet,
      kind.privacy && counts.checked(), picked.map((s, v) => s.key -> v()).toMap)))
    val buttons = Row(Theme.density().of(12.0), middle = true)(
      new Button(Words.cancel, () => done(None), style = ButtonStyle.Text),
      new Button(Words.done, finish, style = ButtonStyle.Filled))
    val parts: Vector[Component] = Vector(TextView(kind.name, Theme.typeScale().size(Theme.typeScale().title, 22.0)),
      TextView.wrapped(kind.description, width, Theme.typeScale().size(Theme.typeScale().body, 14.0), Theme.muted())) ++
      groups ++ settings ++ (if (kind.privacy) Vector(counts) else Vector.empty) :+ buttons
    val column = Column(Theme.density().of(12.0), padding = Theme.density().of(16.0))(parts*)
    // (the counts-only box, made for every kind and shown for a private one alone, taken apart with the rest)
    column.ownView(counts)
    column
  }
}
