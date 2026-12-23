package everyui.chat

import scala.concurrent.duration.FiniteDuration

/** How a transcript's entries run together: consecutive messages by the same author are one group, with the avatar and
  * name on the first alone, and a separator goes in wherever the day changes between one dated entry and the next.
  * Which entries lead a group is a transcript's rule (`Transcript.grouping`), EveryUI's own (`standard`) by default. */
object Grouping {
  /** Whether `entry`, coming after `previous`, starts a group of its own by author and direction alone: anything but a
    * message by the same author (by id: two people can share a name) straight after one of theirs. A message sent
    * elsewhere or come from elsewhere (`ChatEntry.Message.direction`) is a group of its own, never joined to its
    * author's messages either side. */
  def leads(previous: Option[ChatEntry], entry: ChatEntry): Boolean = (previous, entry) match {
    case (Some(p: ChatEntry.Message), m: ChatEntry.Message) =>
      p.author.id != m.author.id || p.directionNow.nonEmpty || m.directionNow.nonEmpty
    case _ => true
  }

  /** `leads`, and a message more than `gap` after the one straight before it (`apart`) leads again, with its name,
    * face and time: the gap is between neighbours, never from the group's first message. None never parts them by
    * time. */
  def leads(previous: Option[ChatEntry], entry: ChatEntry, gap: Option[FiniteDuration]): Boolean =
    leads(previous, entry) || apart(previous, entry, gap)

  /** Whether `entry` came more than `gap` after `previous`: both with a time (`ChatEntry.time`), and a gap given. */
  def apart(previous: Option[ChatEntry], entry: ChatEntry, gap: Option[FiniteDuration]): Boolean =
    (previous.flatMap(_.time), entry.time, gap) match {
      case (Some(before), Some(at), Some(g)) => at - before > g.toMillis
      case _ => false
    }

  /** EveryUI's rule with `gap`: by author and direction, and parted by time (`leads(previous, entry, gap)`). */
  def byAuthorAndGap(gap: Option[FiniteDuration]): (Option[ChatEntry], ChatEntry) => Boolean =
    (previous, entry) => leads(previous, entry, gap)

  /** EveryUI's own rule, every transcript's by default (`Transcript.defaults.grouping`): `byAuthorAndGap` with the gap
    * of the transcript asking (`Transcript.groupGap`), or asked outside one, every transcript's
    * (`Transcript.defaults.groupGap`). */
  val standard: (Option[ChatEntry], ChatEntry) => Boolean =
    (previous, entry) => leads(previous, entry, Transcript.defaults.groupGap())

  /** `entries` with a separator before the first entry of each day: `dayOf` says which day an entry falls on (none for
    * one with no time, which takes no separator and changes no day), and `separator` makes the one for a day, which is
    * asked for again each time (keep them, so a day's separator stays the same entry). `after` is the day of what
    * comes before them, where they go on from entries shown already (none takes a separator for that day). */
  def withDays(entries: Vector[ChatEntry], dayOf: ChatEntry => Option[String],
               separator: String => ChatEntry, after: Option[String] = None): Vector[ChatEntry] = {
    var out = Vector.empty[ChatEntry]
    var last: Option[String] = after
    entries.foreach { e =>
      val day = dayOf(e)
      if (day.nonEmpty && last != day) out = out :+ separator(day.get)
      if (day.nonEmpty) last = day
      out = out :+ e
    }
    out
  }

  /** The key a day's separator is known by: never an entry's own id, which the app makes. */
  def dayKey(day: String): String = "\u0000day:" + day

  /** Whether `entry` is a day's separator (`withDays`) rather than one of the app's. */
  def isDay(entry: ChatEntry): Boolean = entry.id.startsWith("\u0000day:")

  /** The key the transcript's row for somebody at work (`Transcript.working`) is known by: never an entry's own id. */
  def workKey(id: String): String = "\u0000work:" + id

  /** Whether `entry` is the transcript's row for somebody at work (`workKey`) rather than one of the app's. */
  def isWork(entry: ChatEntry): Boolean = entry.id.startsWith("\u0000work:")
}
