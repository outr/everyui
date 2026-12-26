package everyui.file

/** What `PhotoPlace.blank` made of a file: nothing in it says where it was taken, what did is gone, or it could not be
  * read, which is not a yes: a file that may still say where it was taken is not one to send. Its cases' names are their
  * own, since a Roku channel's type names are global. (0.1.123)
  *
  * {{{
  *   PhotoPlace.blank(bytes) match {
  *     case PlaceResult.NoPlace => send(bytes)
  *     case PlaceResult.PlaceRemoved(clean) => send(clean)
  *     case PlaceResult.PlaceUnread(why) => Toast.show("This file may say where it was taken")
  *   }
  * }}} */
sealed trait PlaceResult

object PlaceResult {
  /** Read through, and no place found: the bytes can go as they are. */
  case object NoPlace extends PlaceResult

  /** A place was found and blanked: `bytes` is a copy, as long as what was given, without it. */
  case class PlaceRemoved(bytes: Array[Byte]) extends PlaceResult

  /** Not a type that is read here, cut short, or not put together as its type is: `why`, in English, for a log. */
  case class PlaceUnread(why: String) extends PlaceResult
}
