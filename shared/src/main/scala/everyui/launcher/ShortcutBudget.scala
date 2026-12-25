package everyui.launcher

import everyui.push.PushConversation

/** How the launcher's one list of shortcuts, of so many at most, is shared between the app's own
  * (`LauncherShortcuts`) and the conversations' that Android 11 and later file a notice under (`PushConversation`):
  * the app's come first, and leave a few places for conversations, which make room for them down to those few and never
  * take one of theirs. What else is there (the manifest's own, any the app made itself) is never touched.
  *
  * Lists of `(id, rank)` are Android's: its ids, and its order of them, 0 the first. */
private[everyui] object ShortcutBudget {
  /** Before the app's id in Android's. */
  val prefix: String = "everyui.shortcut:"
  /** The most places left for conversations. */
  val most: Int = 5

  private val conversation = PushConversation.shortcutId("")

  /** Android's id of the app's shortcut `id`, and the app's of Android's where it is one of these. */
  def named(id: String): String = prefix + id
  def own(id: String): Option[String] = if (id.startsWith(prefix)) Some(id.substring(prefix.length)) else None

  /** Those that can be shown: with an id and a label, the first of each id. */
  def usable(shortcuts: Vector[LauncherShortcut]): Vector[LauncherShortcut] =
    shortcuts.foldLeft(Vector.empty[LauncherShortcut]) { (kept, s) =>
      if (s.id.isEmpty || s.label.trim.isEmpty || kept.exists(_.id == s.id)) kept else kept :+ s
    }

  /** The places the app's shortcuts and the conversations' have between them, of `limit` with `manifest` in the
    * manifest and `have` set at run time. */
  def free(limit: Int, manifest: Int, have: Vector[(String, Int)]): Int =
    math.max(0, limit - manifest - have.count((id, _) => own(id).isEmpty && !id.startsWith(conversation)))

  /** The most of the app's shortcuts shown in `free` places: all of them where Android has no conversations' shortcuts,
    * else less a third, `most` at most, and one at least where there are two. */
  def app(free: Int, conversations: Boolean): Int =
    if (!conversations || free < 2) free else free - math.min(most, math.max(1, free / 3))

  /** The places conversations have in `free`, the app's shortcuts being where they are. */
  def conversations(free: Int, have: Vector[(String, Int)]): Int = free - apps(have)

  /** How many of `have` are the app's. */
  def apps(have: Vector[(String, Int)]): Int = have.count((id, _) => own(id).nonEmpty)

  /** The change that shows `asked` (Android's ids, in order) where `have` is: as many as fit, the app's others gone,
    * and the conversations heard from longest ago gone where there is no room for them after. */
  def plan(asked: Vector[String], have: Vector[(String, Int)], free: Int, conversations: Boolean): ShortcutPlan = {
    val shown = asked.take(app(free, conversations))
    ShortcutPlan(shown, have.map(_._1).filter(id => own(id).nonEmpty && !shown.contains(id)),
      talks(have).drop(free - shown.length))
  }

  /** The conversations' ranks that put them behind the app's shortcuts, each in its order; none where they are there
    * already. A shortcut added goes before the one that had its rank, so the two come out mixed. */
  def behind(have: Vector[(String, Int)]): Vector[(String, Int)] = {
    val last = have.filter((id, _) => own(id).nonEmpty).map(_._2)
    val first = have.filter((id, _) => id.startsWith(conversation)).map(_._2)
    if (last.isEmpty || first.isEmpty || first.min > last.max) Vector.empty
    // past every rank there is, which Android then closes up
    else talks(have).zipWithIndex.map((id, i) => (id, have.map(_._2).max + 1 + i))
  }

  // the conversations' ids, the one heard from last first
  private def talks(have: Vector[(String, Int)]): Vector[String] =
    have.filter((id, _) => id.startsWith(conversation)).sortBy(_._2).map(_._1)
}
