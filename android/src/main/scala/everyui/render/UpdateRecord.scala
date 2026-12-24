package everyui.render

import everyui.update.UpdateWhen

/** The update on its way as the app's settings keep it (`SelfUpdateAccess`), so that a process begun for it alone goes on
  * with it: how far it is (`phase`), its size and hash, when it goes in and over which network it comes, whether the
  * person asked for it, and, once Android has been handed it, the session it went in by (0 where none is under way) and
  * the version that handed it over, which a newer one finds itself updated from. Where its file comes from is kept
  * sealed, apart (`UpdateOrigin`). */
private[render] case class UpdateRecord(phase: String, size: Long, sha256: String, when: UpdateWhen,
                                        unmetered: Boolean, asked: Boolean = false, session: Int = 0,
                                        fromCode: Long = 0L, fromName: String = "") {
  /** As it is kept: a field a line, the name last. */
  def written: String = List(phase, size.toString, sha256, UpdateRecord.word(when), if (unmetered) "1" else "0",
    if (asked) "1" else "0", session.toString, fromCode.toString, fromName.replace("\n", " ")).mkString("\n")

  /** Whether it is the same file as `other`, whatever is to be done with it. */
  def sameFile(size: Long, sha256: String): Boolean = this.size == size && this.sha256 == sha256

  /** Whether the app, now at `code`, is what this put in. */
  def installed(code: Long): Boolean = fromCode > 0L && code > fromCode
}

private[render] object UpdateRecord {
  /** To be fetched, and checked. */
  val fetching: String = "fetching"
  /** Checked, waiting to be installed. */
  val staged: String = "staged"
  /** Checked, and Android asks the person first: it waits for the app in front. */
  val person: String = "person"
  /** Handed to Android. */
  val installing: String = "installing"

  private def word(when: UpdateWhen): String = when match {
    case UpdateWhen.WhenUnused => "unused"
    case UpdateWhen.WhenAsked => "asked"
    case UpdateWhen.RightAway => "now"
  }

  /** One as `written` kept it, or None. */
  def read(text: String): Option[UpdateRecord] = {
    // (the name may be empty, and an empty one at the end is no part of a split)
    val parts = (text + "\n.").split('\n')
    if (parts.length != 10) None
    else for {
      size <- parts(1).toLongOption
      when <- UpdateWhen.values.find(w => word(w) == parts(3))
      session <- parts(6).toIntOption
      from <- parts(7).toLongOption
    } yield UpdateRecord(parts(0), size, parts(2), when, parts(4) == "1", parts(5) == "1", session, from, parts(8))
  }
}
