package everyui.network

import everyui.network.OriginRefusal.{RefusedHeaders, RefusedOrigin}
import java.io.IOException
import okhttp3.{Interceptor, Request, Response}
import scala.util.control.NonFatal

/** What every request to a pinned origin goes through, on its own client: it is on that origin and no other, it carries
  * the origin's headers as they are now, and what answers without a pinned key is told apart from a server that cannot
  * be reached.
  *
  * With `refresh` (a call's, a picture's) a 401 has the origin's hook asked and is asked again once with what it answers;
  * the second answer stands, whatever it is. For `media` a 401 and a 403 are the end of its session, and a redirect goes
  * nowhere: each is a failure, so no player asks for it again. */
private[network] class PinnedGate(origin: PinnedOrigin, address: String, refresh: Option[OriginRefresh], media: Boolean)
  extends Interceptor {
  override def intercept(chain: Interceptor.Chain): Response = {
    val asked = chain.request()
    if (!PinnedClients.address(asked.url()).contains(address)) throw new PinnedFailure(RefusedOrigin, address)
    val mark = refresh.map(_.mark).getOrElse(0)
    val first = proceed(chain, dressed(asked, now()))
    val answer = refresh match {
      case Some(r) if first.code() == 401 => fresh(r, mark, chain, first) match {
        case Some(headers) =>
          first.close()
          proceed(chain, dressed(asked, headers))
        case None => first
      }
      case _ => first
    }
    val status = answer.code()
    if (media && (status == 401 || status == 403 || (status >= 300 && status < 400))) {
      answer.close()
      throw PinnedFailure.of(status, address)
    }
    answer
  }

  // no longer waited for than the request waits for the server
  private def fresh(r: OriginRefresh, mark: Int, chain: Interceptor.Chain,
                    first: Response): Option[List[(String, String)]] = {
    val most = chain.readTimeoutMillis()
    try r.after(mark, if (most > 0) most.toLong else Long.MaxValue)
    catch {
      case e: InterruptedException =>
        first.close()
        Thread.currentThread().interrupt()
        throw new java.io.InterruptedIOException("interrupted")
    }
  }

  // the origin's headers now. Of an exception of the app's only its kind is told: its words may hold what was read
  private def now(): List[(String, String)] = try origin.headers() catch {
    case NonFatal(t) =>
      throw new PinnedFailure(RefusedHeaders, address, " (not read: " + t.getClass.getSimpleName + ")")
  }

  private def dressed(asked: Request, headers: List[(String, String)]): Request = {
    PinnedHeaders.check(headers, address)
    PinnedHeaders.dressed(asked, headers)
  }

  private def proceed(chain: Interceptor.Chain, request: Request): Response = try chain.proceed(request) catch {
    case e: IOException => throw PinnedTrust.refused(e, origin.strict).map(why => new PinnedFailure(why, address)).getOrElse(e)
  }
}
