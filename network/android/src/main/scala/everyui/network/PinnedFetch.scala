package everyui.network

import everyui.network.OriginRefusal.RefusedUnpinned
import okhttp3.Response

/** A file fetched from a pinned origin, for what reads one on a thread of its own: a picture, a PDF, a download, a part of
  * a video's file. Off the main thread. */
object PinnedFetch {
  /** The answer for `url`, whatever its status, to be closed once read; None where it is on no pinned origin, and is the
    * caller's to fetch as ever. With `media` by a video's rules: a 401, a 403 and a redirect are failures, asked once. */
  def open(url: String, headers: List[(String, String)] = Nil, media: Boolean = false,
           clients: => PinnedClients = PinnedClients.app): Option[Response] = clients.at(url).map { client =>
    (if (media) client.ranges else client.files).newCall(PinnedHeaders.request(url, headers, client.address).build())
      .execute()
  }

  /** The same where it is a success; any other status is a `PinnedFailure` that says it. */
  def good(url: String, headers: List[(String, String)] = Nil,
           clients: => PinnedClients = PinnedClients.app): Option[Response] =
    open(url, headers, clients = clients).map { response =>
      if (!response.isSuccessful) {
        val address = PinnedClients.address(response.request().url()).getOrElse("")
        response.close()
        throw PinnedFailure.of(response.code(), address)
      }
      response
    }

  /** Fails where `url` is on a pinned origin, for what fetches with no way to hold one to its key (a notification's
    * picture, a widget's, an update). */
  def refuse(url: String): Unit =
    PinnedOrigins.app.address(url).foreach(a => throw new PinnedFailure(RefusedUnpinned, a))
}
