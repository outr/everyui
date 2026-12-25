package everyui.widget

import everyui.async.Task

/** A choice of one among some that a kind offers in its configure screen, beside what it draws from: its text size,
  * how far ahead a calendar looks. `key` names it in `WidgetRequest.settings`; `label` heads its options in the
  * configure screen, with `note` under them where it has one; `default` is the option's key a widget has where none
  * was chosen (placed with its configure screen passed by, kept before the kind offered the setting, or set to an
  * option no longer offered).
  *
  * Options that are the person's own data (their workspaces, their lists) are asked for as the configure screen opens
  * (`ask`, in place of `options`: `WidgetSetting.asked`, 0.1.119). A widget is drawn without asking for them, so what
  * was chosen is handed over as it was kept, whether or not it is still offered. */
case class WidgetSetting(key: String,
                         label: String,
                         options: Vector[WidgetSettingOption],
                         default: String,
                         note: String = "",
                         ask: Option[() => Task[Vector[WidgetSettingOption]]] = None) {
  /** The option keyed `chosen` where it is still offered, and the default otherwise; where the options are asked for
    * (`ask`), `chosen` as it is, and the default where there is none. */
  def resolve(chosen: Option[String]): String =
    chosen.filter(c => ask.nonEmpty || options.exists(_.key == c)).getOrElse(default)
}

object WidgetSetting {
  /** A setting whose options are asked for as the configure screen opens, as a kind's choices are
    * (`WidgetKind.choices`). `default` is what a widget has where none was chosen: the key of one always offered, or
    * "" for none (0.1.119). */
  def asked(key: String, label: String, options: () => Task[Vector[WidgetSettingOption]], default: String = "",
            note: String = ""): WidgetSetting =
    WidgetSetting(key, label, Vector.empty, default, note, Some(options))
}
