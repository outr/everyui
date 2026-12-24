package everyui.update

/** The app was just updated by itself (`SelfUpdate.updated`): the version it was and the one it is now, by code and name;
  * whether the person had asked for it (`SelfUpdate.install`, `UpdateWhen.RightAway`), and so expects the app back; and
  * whether EveryUI could bring it back to the front (`returned`: before Android 10, or where the person lets the app
  * show over others). Where they asked and it is not back, the app says so in a notice whose tap opens it. */
case class UpdatedFrom(fromCode: Long, fromName: String, toCode: Long, toName: String, asked: Boolean,
                       returned: Boolean) {
  /** As kept in the app's settings: the names last, each on a line. */
  def written: String = List(fromCode.toString, toCode.toString, if (asked) "1" else "0", if (returned) "1" else "0",
    UpdatedFrom.line(fromName), UpdatedFrom.line(toName)).mkString("\n")
}

object UpdatedFrom {
  private def line(text: String): String = text.replace("\n", " ")

  /** One as `written` kept it, or None. */
  def read(text: String): Option[UpdatedFrom] = {
    // (a name may be empty, and an empty one at the end is no part of a split)
    val parts = (text + "\n.").split('\n')
    if (parts.length != 7) None
    else try Some(UpdatedFrom(parts(0).toLong, parts(4), parts(1).toLong, parts(5), parts(2) == "1", parts(3) == "1"))
    catch { case _: NumberFormatException => None }
  }
}
