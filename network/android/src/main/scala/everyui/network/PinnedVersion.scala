package everyui.network

import everyui.network.OriginRefusal.RefusedChanged
import okhttp3.{HttpUrl, Interceptor, Response}
import scala.util.matching.Regex

/** The one version of the file at `film` (a video that is no playlist, on the pinned origin at `address`) that a source is
  * made of, shared by its every open and seek, so bytes of two are never joined. Its first answer says which: its strong
  * ETag and how long the file is. Each request after goes with that ETag as `If-Match`, and a part is taken only from a
  * 206 of the same ETag and length that begins where it was asked to, or a 200 of the same ETag, the whole of it. Anything else that has bytes to give, or a 412, is
  * the end of the source, and none of it is handed on (`RefusedChanged`).
  *
  * It is `If-Match` rather than `If-Range` as another version is of no use here: with it the server says so in a 412 with
  * nothing after it, where to `If-Range` it sends the whole new file (RFC 9110, 13.1.1 and 13.1.5), and it goes with a
  * request for the whole file too. Both compare strongly, so a weak ETag is no use to either.
  *
  * A file whose first answer has no strong ETag cannot be told from another version of it. It is asked for as ever, but
  * for a `scoped` source (`MediaSupport.reaches`), which asks for it no second time. */
private[network] class PinnedVersion(film: HttpUrl, address: String, scoped: Boolean) extends Interceptor {
  // "" until an answer says one, and -1 while no answer has said how long the file is
  private var tag: String = ""
  private var total: Long = -1L
  // answered with no strong ETag
  private var untold: Boolean = false
  private var over: Boolean = false

  override def intercept(chain: Interceptor.Chain): Response = {
    val asked = chain.request()
    if (asked.url() != film) chain.proceed(asked)
    else {
      val (held, no) = synchronized((tag, over || (scoped && untold)))
      if (no) throw changed
      val answer = chain.proceed(if (held.isEmpty) asked else asked.newBuilder().header("If-Match", held).build())
      if (!takes(Option(asked.header("Range")), answer)) {
        answer.close()
        throw changed
      }
      answer
    }
  }

  private def changed: PinnedFailure = new PinnedFailure(RefusedChanged, address)

  private def takes(range: Option[String], answer: Response): Boolean = synchronized {
    val status = answer.code()
    val good =
      if (over) false
      else if (status == 412) tag.isEmpty
      // a part from the very end, of which there is nothing: the same file while it is as long as it was
      else if (status == 416) tag.isEmpty || PinnedVersion.length(answer).contains(total)
      // no bytes of the file: a failure as any other
      else if (status < 200 || status > 299) true
      else same(range, answer, status)
    if (!good) over = true
    good
  }

  private def same(range: Option[String], answer: Response, status: Int): Boolean = {
    val said = PinnedVersion.strong(answer)
    val first = tag.isEmpty
    if (said.isEmpty && first) {
      untold = true
      !scoped || status != 206 || range.exists(r => PinnedVersion.part(r, answer).nonEmpty)
    }
    else {
      val good = (first || said == tag) && (range match {
        case Some(r) if status == 206 => PinnedVersion.part(r, answer).exists(long)
        // the whole file for a part of it, where the server gives no parts: the same version, for the player to skip through
        case Some(_) => status == 200 && whole(answer)
        case None => status == 200 && whole(answer)
      })
      if (good) tag = said
      good
    }
  }

  // (one sent in chunks does not say how long it is)
  private def whole(answer: Response): Boolean = {
    val length = answer.body().contentLength()
    length < 0L || long(length)
  }

  // whether a file `length` long (-1 where the server does not know) is as long as it was, or the first to say
  private def long(length: Long): Boolean =
    if (total < 0L) {
      total = length
      true
    }
    else length == total
}

private[network] object PinnedVersion {
  private val Strong: Regex = "\"[!#-~]+\"".r
  private val Asked: Regex = "bytes=(\\d{1,18})-(\\d{0,18})".r
  private val Part: Regex = "(?i:bytes) (\\d{1,18})-(\\d{1,18})/(\\d{1,18}|\\*)".r
  private val Unmet: Regex = "(?i:bytes) \\*/(\\d{1,18})".r

  private def one(answer: Response, name: String): String = {
    val all = answer.headers(name)
    if (all.size() == 1) all.get(0).trim else ""
  }

  /** The answer's strong ETag, "" where it has none that can be sent back. */
  def strong(answer: Response): String = one(answer, "ETag") match {
    case tag @ Strong() => tag
    case _ => ""
  }

  /** How long the file is, where the answer is a 206's and holds what `range` asked for: from where it asked, and no
    * further than it asked. -1 where the server does not know. */
  def part(range: String, answer: Response): Option[Long] = (range, one(answer, "Content-Range")) match {
    case (Asked(from, to), Part(first, last, all)) =>
      val total = if (all == "*") -1L else all.toLong
      if (first.toLong == from.toLong && last.toLong >= first.toLong && (to.isEmpty || last.toLong <= to.toLong) &&
        (total < 0L || last.toLong < total)) Some(total)
      else None
    case _ => None
  }

  /** How long a 416 says the file is. */
  def length(answer: Response): Option[Long] = one(answer, "Content-Range") match {
    case Unmet(all) => Some(all.toLong)
    case _ => None
  }
}
