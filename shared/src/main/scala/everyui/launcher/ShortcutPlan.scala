package everyui.launcher

/** What `LauncherShortcuts.set` does to the launcher's list, by Android's ids (`ShortcutBudget.plan`): the app's
  * shortcuts to show, in order; the app's shown before and no longer; and the conversations' that make room. */
private[everyui] case class ShortcutPlan(shown: Vector[String], gone: Vector[String], evicted: Vector[String])
