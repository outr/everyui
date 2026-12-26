package everyui.network

import everyui.network.OriginRefusal.{RefusedRedirect, RefusedStatus}

/** A request to a pinned origin (`Network.origins`) refused, by the server or before it was sent: `refusal` says why. An
  * IOException, as OkHttp and Media3 carry one from the thread it was thrown on. It names the origin at `address`, never
  * the rest of the address nor a header's value. */
class PinnedFailure(val refusal: OriginRefusal, val address: String, more: String = "")
  extends java.io.IOException(address + ": " + OriginRefusal.words(refusal) + more)

object PinnedFailure {
  /** The one `t` is or was caused by. */
  def in(t: Throwable): Option[PinnedFailure] =
    Iterator.iterate(t)(_.getCause).takeWhile(_ != null).take(12).collectFirst { case f: PinnedFailure => f }

  /** What a video or a picture makes of an answer it cannot use, of `status`. */
  def of(status: Int, address: String): PinnedFailure =
    if (status >= 300 && status < 400) new PinnedFailure(RefusedRedirect, address)
    else new PinnedFailure(RefusedStatus(status), address)
}
