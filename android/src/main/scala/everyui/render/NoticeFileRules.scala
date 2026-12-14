package everyui.render

/** The plain rules of the files a notification's pictures are kept in (`NoticeFiles`), apart from Android's classes so
  * that they are checked on the JVM (NoticeImageSpec): where they are, what they are named, the address Android's
  * notification shade reads one at, and which are let go of.
  *
  * Each picture is a file of its own in the app's cache (`directory`), named as `name` makes it. A notification that
  * shows any names them in its extras (`extra`), so what Android still shows says which are in use however long ago the
  * app's process began. One is deleted as soon as nothing shown names it: the notification dismissed (its delete
  * intent), tapped, closed, or posted again without it (a plain notice replaced, a conversation's message gone past the
  * ten kept). The rest are swept as each push comes: one nothing names, past a minute old (a younger one may be on its
  * way to the shade), and, where what Android shows cannot be read, anything past a day. */
private[render] object NoticeFileRules {
  /** The directory under the app's cache the files are kept in. */
  val directory: String = "everyui-notices"

  /** The extra a notification names the files it shows in (a string array). */
  val extra: String = "everyui.push.pictures"

  /** How young a file nothing names may be and still be kept: one written for a notification about to be posted. */
  val grace: Long = 60L * 1000L

  /** How old a file may be before it is swept where what Android shows cannot be read. */
  val oldest: Long = 24L * 60L * 60L * 1000L

  /** The authority of EveryUI's provider of them in the app `pkg` (the manifest's, `NoticeFileProvider`). */
  def authority(pkg: String): String = pkg + ".everyui.notices"

  /** The address of the file `name` in the app `pkg`, which a conversation's message names (`Message.setData`). */
  def uri(pkg: String, name: String): String = "content://" + authority(pkg) + "/" + name

  /** The name of a file for a picture of `mimeType`, the `n`th made at `time`: a JPEG's ".jpg", anything else's ".png"
    * (the picture is written again as one or the other, at the size it is shown). */
  def name(time: Long, n: Int, mimeType: String): String =
    "p" + time.toString + "-" + n.toString + (if (mimeType == "image/jpeg") ".jpg" else ".png")

  /** Whether `name` is one of these files' names, and so one the provider hands out: a letter or digit first, then
    * letters, digits, '.', '-' and '_', ending ".jpg" or ".png"; never a path. */
  def valid(name: String): Boolean =
    name.nonEmpty && name.length <= 100 && Character.isLetterOrDigit(name.charAt(0)) &&
      name.forall(c => (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' ||
        c == '-' || c == '_') && !name.contains("..") && (name.endsWith(".jpg") || name.endsWith(".png"))

  /** The type of the file `name`. */
  def typeOf(name: String): String = if (name.endsWith(".jpg")) "image/jpeg" else "image/png"

  /** The files of `before` (those a notification named as it was replaced or taken away) that nothing in `kept` (what
    * is shown now) names. */
  def dropped(before: Set[String], kept: Set[String]): Set[String] = before.filter(f => !kept.contains(f))

  /** The files of `files` (each a name and when it was last written) to sweep at `now`: where `named` says what is
    * shown, those it does not name past `grace` old; where it cannot say (None), those past `oldest`. */
  def swept(files: List[(String, Long)], named: Option[Set[String]], now: Long): List[String] = named match {
    case Some(shown) => files.filter(f => !shown.contains(f._1) && now - f._2 > grace).map(_._1)
    case None => files.filter(f => now - f._2 > oldest).map(_._1)
  }
}
