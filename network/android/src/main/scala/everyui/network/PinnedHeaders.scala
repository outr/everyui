package everyui.network

import everyui.network.OriginRefusal.RefusedHeaders
import okhttp3.Request

/** The headers of a request to a pinned origin. They are looked at here before OkHttp is given them, whose own refusal of
  * one repeats its value in the exception. */
object PinnedHeaders {
  /** The first of `headers` that cannot be sent, by its name. */
  def unsendable(headers: List[(String, String)]): Option[String] = headers.find { (name, value) =>
    name == null || value == null || name.isEmpty || !name.forall(c => c > ' ' && c < '\u007f' && c != ':') ||
      !value.forall(c => c == '\t' || (c >= ' ' && c < '\u007f'))
  }.map(h => Option(h._1).getOrElse(""))

  /** Fails with the name of the first of `headers` that cannot be sent to `address`. */
  def check(headers: List[(String, String)], address: String): Unit = unsendable(headers).foreach(name =>
    throw new PinnedFailure(RefusedHeaders, address, " (" + name.filter(c => c > ' ' && c < '\u007f') + ")"))

  /** `asked` with those of `headers` it does not name itself, whatever their case, and EveryUI's User-Agent where
    * neither names one. */
  def dressed(asked: Request, headers: List[(String, String)]): Request = {
    val built = asked.newBuilder()
    headers.foreach((name, value) => if (asked.header(name) == null) built.addHeader(name, value))
    if (asked.header("User-Agent") == null && !headers.exists(_._1.equalsIgnoreCase("User-Agent")))
      built.header("User-Agent", UserAgent())
    built.build()
  }

  /** A request for `url`, on the pinned origin at `address`, with `headers` of its own. */
  def request(url: String, headers: List[(String, String)], address: String): Request.Builder = {
    check(headers, address)
    val built = new Request.Builder().url(url)
    headers.foreach((name, value) => built.addHeader(name, value))
    built
  }
}
