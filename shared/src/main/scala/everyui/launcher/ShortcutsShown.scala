package everyui.launcher

/** What the launcher has after `LauncherShortcuts.set`: the ids of the app's shortcuts there now, in order (what was
  * there before, where the change was not made: `outcome`), and those asked for that are not among them, past the limit
  * or with no id or label. */
case class ShortcutsShown(ids: Vector[String], left: Vector[String], outcome: ShortcutOutcome)
