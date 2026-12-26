package everyui.render

import everyui.update.{UpdateFailure, UpdateSource}
import java.io.{File, FileInputStream, FileOutputStream, IOException, InputStream}
import java.net.{HttpURLConnection, URL}

/** An update's file of `size` bytes fetched into `part`, going on from what is there of it, while `going` says so, and
  * `progress` told of the bytes so far. On a thread of the caller's, never the main one. Nothing of the address or its
  * headers is logged: a failure is said by its kind alone, as its message may hold them. */
private[render] class UpdateFetch(part: File, size: Long, going: () => Boolean, progress: Long => Unit) {
  private val timeout = 30000

  def run(source: UpdateSource): UpdateFetched =
    try {
      if (part.length > size) part.delete()
      if (part.length == size) UpdateFetched.Complete
      else if (part.getParentFile.getUsableSpace < SelfUpdateRules.room(size, part.length)) noRoom
      else source match {
        case UpdateSource.FromPath(path) => copied(new File(path))
        case UpdateSource.FromAddress(url, headers) => downloaded(url, SelfUpdateRules.sent(headers))
      }
    }
    catch {
      // no network, a connection lost, or the storage full meanwhile
      case t: IOException =>
        Platform.log("update: broken off at " + part.length.toString + " of " + size.toString + " bytes (" +
          t.getClass.getSimpleName + ")")
        if (part.getParentFile.getUsableSpace < size - part.length) noRoom else UpdateFetched.Interrupted
      // a header or an address that is none, or no leave to use the network
      case t: RuntimeException =>
        Platform.log("update: could not be asked for (" + t.getClass.getSimpleName + ")")
        UpdateFetched.Failed(UpdateFailure.DownloadRefused(0))
    }

  private def noRoom: UpdateFetched = UpdateFetched.Failed(UpdateFailure.InstallNoRoom)

  private def copied(file: File): UpdateFetched =
    if (!file.isFile || !file.canRead) UpdateFetched.Failed(UpdateFailure.FileUnreadable)
    else if (file.length != size) UpdateFetched.Failed(UpdateFailure.WrongSize)
    else {
      val in = new FileInputStream(file)
      try saved(in, append = false) finally in.close()
    }

  private def downloaded(url: String, headers: Map[String, String]): UpdateFetched = {
    LegacyTrust.install()
    var at = url
    var sent = headers
    var hops = 0
    var startedOver = false
    var ended: Option[UpdateFetched] = None
    while (ended.isEmpty) {
      if (!going()) ended = Some(UpdateFetched.Stopped)
      else {
        val have = part.length
        // (one on a pinned origin cannot be held to its key here: Network.origins)
        everyui.network.PinnedFetch.refuse(at)
        val connection = new URL(at).openConnection().asInstanceOf[HttpURLConnection]
        try {
          connection.setConnectTimeout(timeout)
          connection.setReadTimeout(timeout)
          // each address on the way is looked at (SelfUpdateRules.redirected), and nothing of it kept in the app's cache
          connection.setInstanceFollowRedirects(false)
          connection.setUseCaches(false)
          sent.foreach((k, v) => connection.setRequestProperty(k, v))
          // the bytes as they are: packed, they could not be gone on with
          connection.setRequestProperty("Accept-Encoding", "identity")
          if (have > 0L) connection.setRequestProperty("Range", "bytes=" + have.toString + "-")
          val status = connection.getResponseCode
          val location = Option(connection.getHeaderField("Location"))
          SelfUpdateRules.answered(status, Option(connection.getHeaderField("Content-Range")), location.nonEmpty, have,
            size) match {
            case UpdateAnswer.Whole => ended = Some(body(connection, 0L))
            case UpdateAnswer.Rest => ended = Some(body(connection, have))
            case UpdateAnswer.AllThere => ended = Some(UpdateFetched.Complete)
            case UpdateAnswer.StartOver =>
              part.delete()
              if (startedOver) ended = Some(UpdateFetched.Interrupted)
              startedOver = true
            case UpdateAnswer.Elsewhere =>
              hops += 1
              if (hops > 5) ended = Some(UpdateFetched.Failed(UpdateFailure.DownloadRefused(status)))
              else SelfUpdateRules.redirected(at, location.getOrElse(""), sent) match {
                case Some((next, headers)) =>
                  at = next
                  sent = headers
                case None => ended = Some(UpdateFetched.Failed(UpdateFailure.InsecureAddress))
              }
            case UpdateAnswer.Later =>
              Platform.log("update: the server answered " + status.toString + ", asked again later")
              ended = Some(UpdateFetched.Interrupted)
            case UpdateAnswer.Refused(s) => ended = Some(UpdateFetched.Failed(UpdateFailure.DownloadRefused(s)))
          }
        }
        finally connection.disconnect()
      }
    }
    ended.getOrElse(UpdateFetched.Interrupted)
  }

  // the answer's bytes, from `from` on: not begun where the server says they are not as many as they should be
  private def body(connection: HttpURLConnection, from: Long): UpdateFetched = {
    val length = Option(connection.getHeaderField("Content-Length")).flatMap(_.trim.toLongOption)
    if (length.exists(_ + from != size)) {
      part.delete()
      UpdateFetched.Failed(UpdateFailure.WrongSize)
    }
    else {
      val in = connection.getInputStream
      try saved(in, append = from > 0L) finally in.close()
    }
  }

  private def saved(in: InputStream, append: Boolean): UpdateFetched = {
    val out = new FileOutputStream(part, append)
    try {
      val buffer = new Array[Byte](64 * 1024)
      var received = if (append) part.length else 0L
      var stopped = false
      var n = in.read(buffer)
      while (n >= 0 && !stopped && received + n <= size) {
        out.write(buffer, 0, n)
        received += n
        progress(received)
        if (!going()) stopped = true else n = in.read(buffer)
      }
      if (stopped && received < size) UpdateFetched.Stopped
      else if (n >= 0 && !stopped || received != size) UpdateFetched.Failed(UpdateFailure.WrongSize)
      else {
        out.getFD.sync()
        UpdateFetched.Complete
      }
    }
    finally out.close()
  }
}
