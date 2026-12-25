package everyui.widget

import everyui.async.Task
import everyui.component.{Component, Container, TextView}
import everyui.layout.FlowLayout
import everyui.picker.{Segment, SegmentChip}
import everyui.theme.Theme
import reactify.*

/** One of a kind's settings in its configure screen: its label, its options with one chosen, and its note. A few options
  * are chips, on as many lines as they need; past `WidgetSettingPart.chips` of them, or with pictures, or with one too
  * long for the width, they are rows with a radio button each, as the choices of a kind of a single choice are. `saved`
  * is the option's key kept for the widget, where one was. */
private[widget] class WidgetSettingPart(setting: WidgetSetting, saved: Option[String], width: Double,
                                        changed: () => Unit) {
  private val picked: Var[String] = Var(setting.resolve(saved))
  private val label: Component =
    TextView(setting.label, Theme.typeScale().size(Theme.typeScale().body, 15.0), Theme.muted())
  private val note: Vector[Component] = if (setting.note.isEmpty) Vector.empty
    else Vector(TextView.wrapped(setting.note, width, Theme.typeScale().size(Theme.typeScale().small, 13.0),
      Theme.muted()))

  val offer: WidgetOffer[Vector[WidgetSettingOption]] = new WidgetOffer[Vector[WidgetSettingOption]](
    "setting " + setting.key, setting.ask.getOrElse(() => Task.pure(setting.options)), width, o => shown(o), changed)

  /** Its options asked for, or shown at once where the kind has them already. */
  def load(): Unit = if (setting.ask.isEmpty) offer.answered(setting.options) else offer.load()

  def components: Vector[Component] = (label +: offer.now.components) ++ note

  /** The option to keep for the widget, by the setting's key: the one lit. Where the options are asked for, one kept
    * before stays as it was until another is chosen, offered now or not, and nothing is kept where nothing was ever
    * chosen and none is lit (the options not come yet, the default none of them). */
  def kept: Option[(String, String)] =
    if (setting.ask.isEmpty || saved.nonEmpty || offer.answer.exists(_.exists(_.key == picked())))
      Some(setting.key -> picked())
    else None

  private def shown(options: Vector[WidgetSettingOption]): WidgetPart =
    if (options.isEmpty) WidgetPart(Vector.empty)
    else if (options.size > WidgetSettingPart.chips || options.exists(_.picture.nonEmpty)) rows(options)
    else {
      val chips = options.map(o => new SegmentChip(Segment(o.key, o.label), picked))
      if (chips.exists(_.size.width() > width)) {
        chips.foreach(_.dispose())
        rows(options)
      }
      else {
        val gap = Theme.density().of(8.0)
        val flow = new Container
        flow.size.width @= width
        flow.layout @= Some(FlowLayout(gap, gap))
        flow.children ++= chips
        WidgetPart(Vector(flow), startOf(options, chips))
      }
    }

  private def rows(options: Vector[WidgetSettingOption]): WidgetPart = {
    val made = options.map(o => new WidgetChoiceRow(WidgetChoice(o.key, o.label, picture = o.picture), true,
      picked() == o.key, () => picked @= o.key, width))
    WidgetPart(made, startOf(options, made))
  }

  private def startOf(options: Vector[WidgetSettingOption], made: Vector[Component]): Option[Component] =
    made.lift(math.max(0, options.indexWhere(_.key == picked())))
}

private[widget] object WidgetSettingPart {
  /** The most options shown as chips. */
  val chips: Int = 6
}
