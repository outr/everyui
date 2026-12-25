package everyui.widget

/** What a placed widget was set to in its configure screen, kept for it by its id until it is removed: its kind, the
  * choices it draws from (one at most for a kind of a single choice, `WidgetKind.single`), whether it shows counts
  * alone, and the option chosen for each of its kind's settings (`WidgetKind.settings`), by the setting's key. A setup
  * kept before settings were offered has none. */
case class WidgetSetup(kind: String, choices: Set[String], countsOnly: Boolean,
                       settings: Map[String, String] = Map.empty)

object WidgetSetup {
  /** What a widget of `kind` draws from and its configure screen opens on: what it was set to, or the kind's defaults
    * among `offered` where nothing was chosen, its "counts only" kept, and each of the kind's settings as `settled`
    * has it. Nothing chosen is a widget never set (placed with its configure screen passed by) or kept with no
    * choices, as one placed while the app had none to offer (signed out) was before; a widget draws from something,
    * so neither is taken for a choice of none. A kind of a single choice has one of them (`held`). */
  def resolved(kind: WidgetKind, offered: Vector[WidgetChoice], saved: Option[WidgetSetup]): WidgetSetup = {
    def defaults: Set[String] = one(kind, kind.defaults(offered), offered)
    val set = saved.filter(_.kind == kind.key) match {
      case Some(set) if set.choices.nonEmpty => held(kind, set)
      case Some(set) => set.copy(choices = defaults)
      case None => WidgetSetup(kind.key, defaults, countsOnly = false)
    }
    set.copy(settings = settled(kind, set.settings))
  }

  /** `setup` with no more choices than `kind` takes: the first by its key where a kind of a single choice has several
    * kept, as one that took many before has. */
  def held(kind: WidgetKind, setup: WidgetSetup): WidgetSetup =
    setup.copy(choices = one(kind, setup.choices, Vector.empty))

  /** `choices` once `key` is pressed in the configure screen of `kind`: chosen in place of the one before where the kind
    * takes one, and staying chosen where it is pressed again; otherwise added, or taken out where it was chosen. */
  def pressed(kind: WidgetKind, choices: Set[String], key: String): Set[String] =
    if (kind.single) Set(key) else if (choices.contains(key)) choices - key else choices + key

  // the first of them offered, or by its key
  private def one(kind: WidgetKind, choices: Set[String], offered: Vector[WidgetChoice]): Set[String] =
    if (!kind.single || choices.size <= 1) choices
    else Set(offered.map(_.key).find(choices.contains).getOrElse(choices.toList.sorted.head))

  /** What a widget of `kind` is handed as its settings (`WidgetRequest.settings`): one for each setting the kind
    * offers, the option `saved` where it was chosen and is still offered, and the setting's default otherwise (never
    * set, kept before the setting was offered, or its option since taken away). A saved key the kind no longer
    * offers is left out. A setting whose options are asked for (`WidgetSetting.asked`) has the one saved, offered or
    * not. */
  def settled(kind: WidgetKind, saved: Map[String, String]): Map[String, String] =
    kind.settings.map(s => s.key -> s.resolve(saved.get(s.key))).toMap

  /** The options `saved` of the settings `kind` offers, as they were kept (`WidgetRequest.chosen`): none for a setting
    * never chosen, and one no longer offered as it was (0.1.119). */
  def chosen(kind: WidgetKind, saved: Map[String, String]): Map[String, String] =
    kind.settings.flatMap(s => saved.get(s.key).map(o => s.key -> o)).toMap
}
