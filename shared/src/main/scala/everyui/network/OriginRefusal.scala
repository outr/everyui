package everyui.network

/** Why something was not had from an origin held to a key (`Network.origins`), where trying again as it was would change
  * nothing: what a video says (`MediaDiagnostics.refusal`) and a picture (`PictureLoad.whyOf`). A server that cannot be
  * reached is none of these. Its cases' names are their own, since a Roku channel's type names are global. */
sealed trait OriginRefusal

object OriginRefusal {
  /** The server answered with this status: for a video a 401 or a 403, its session over. */
  case class RefusedStatus(status: Int) extends OriginRefusal
  /** What answered does not hold a pinned key: another server, or the same one with a new key. Nothing was
    * sent to it. */
  case object RefusedKey extends OriginRefusal
  /** What answered holds a pinned key, but the origin is strict (`PinnedOrigin.strict`) and `why` is wrong with its
    * certificate. Nothing was sent to it. */
  case class RefusedCertificate(why: LeafProblem) extends OriginRefusal
  /** The server sent the request elsewhere, which is not followed. */
  case object RefusedRedirect extends OriginRefusal
  /** A pinned video's playlist, or its captions, named another origin, which was not asked. */
  case object RefusedOrigin extends OriginRefusal
  /** The origin cannot be held to its key: this platform has no way to, or it is no longer among `Network.origins`. */
  case object RefusedUnpinned extends OriginRefusal
  /** A header to send is not one that can be sent, or the origin's headers could not be read. */
  case object RefusedHeaders extends OriginRefusal
  /** A video asked for a path of its origin that it may not have (`MediaSupport.reaches`), which was not asked for. */
  case object RefusedPath extends OriginRefusal
  /** A video's file is not the one it began as, or can no longer be told to be, and none of what came was played: another
    * ETag or length, or the whole file where a part of it was asked for. */
  case object RefusedChanged extends OriginRefusal

  /** `why` in words, for a log. */
  def words(why: OriginRefusal): String = why match {
    case RefusedStatus(status) => "answered with status " + status.toString
    case RefusedKey => "wrong key: what answered does not hold a pinned key"
    case RefusedCertificate(problem) => LeafProblem.words(problem)
    case RefusedRedirect => "a redirect, which is not followed"
    case RefusedOrigin => "another origin than the pinned one it belongs to, not asked"
    case RefusedUnpinned => "it cannot be pinned here"
    case RefusedHeaders => "a header that cannot be sent"
    case RefusedPath => "a path the video may not ask for, not asked"
    case RefusedChanged => "not the version of the file it began with, or not known to be"
  }
}
