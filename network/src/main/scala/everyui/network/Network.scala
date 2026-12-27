package everyui.network

import fabric.*
import fabric.io.{JsonFormatter, JsonParser}
import fabric.rw.*
import rapid.Task
import spice.http.WebSocket
import spice.http.durable.{DurableSocketClient, DurableSocketConfig, InMemoryEventLog}

/** EveryUI's network module: HTTP and DurableSocket on every backend, with Spice as the core.
  *
  * Spice already has the protocol — `spice.http.WebSocket`, `DurableSocketClient` (sequenced, replayed events,
  * RPC, reconnect with backoff), the same code a Spice server runs — so this module supplies only the piece that
  * differs per platform, behind one object with a fixed name (`NetworkBackend`, one per backend source root, the
  * way `everyui.render.Platform` works):
  *
  *   - web, desktop, Android: Spice's own client (`spice-client` JS / JVM / OkHttp), as published
  *   - Roku, tvOS: the platform's socket and HTTP stack behind the same trait (`network/native`), with Spice's
  *     durable client compiled through the emitter — rapid's Task, fabric's Json and scribe as runtime shims
  *
  * Optional: nothing in `shared/` depends on it. The example app's `DurableDemo` is its check on every backend.
  */
object Network {
  /** Where this app's server is (`"https://example.com"`), which a relative URL is resolved against; "" is the
    * platform's own: the page's origin on the web, and none elsewhere, where an app talking to its server by relative
    * URLs sets it first (`Network.origin = Platform.origin()`, which reads the setting "everyui.origin"). A relative
    * URL with no origin to go on throws as it is asked for. */
  var origin: String = ""

  /** `url` as it is requested: one with a scheme as it is; `//host/path` in the origin's scheme; `/path` on the
    * origin; and any other path under the origin's root (`api/x` is `<origin>/api/x`: never under the page's own
    * path). A relative URL with no origin to go on throws. */
  def resolve(url: String): String = if (url.indexOf("://") >= 0) url else {
    val named = if (origin.nonEmpty) origin else NetworkBackend.origin()
    val base = if (named.endsWith("/")) named.substring(0, named.length - 1) else named
    if (base.isEmpty)
      throw new IllegalArgumentException("A relative URL (" + url + ") with no origin to go on: set Network.origin")
    if (url.startsWith("//")) base.substring(0, math.max(0, base.indexOf(":"))) + ":" + url
    else if (url.startsWith("/")) base + url
    else base + "/" + url
  }

  /** The servers the app holds to a key ([[PinnedOrigin]]): what is asked of one, by `http`, `webSocket`, a picture or a
    * video, goes only to a server holding one of its keys, with its headers, and follows no redirect; no other server's
    * trust is changed. `@=` sets them, for the next request on, and refuses an address that is not https.
    *
    * {{{
    *   Network.origins @= List(PinnedOrigin("https://192.168.1.20:8443", keys = List(key),
    *     headers = () => List("Authorization" -> auth)))
    * }}} */
  def origins: PinnedOrigins = {
    PinnedOrigins.app.held = NetworkBackend.pins
    PinnedOrigins.app
  }

  /** Whether this platform can hold a server to a key, for calls, sockets and pictures: on Android, an iPhone, an iPad and
    * an Apple TV. Elsewhere what is asked of one of `origins` fails, rather than going out unpinned. */
  def pins: Boolean = NetworkBackend.pins

  /** Whether its videos can be held to one too: on Android, and on an Apple device in an app built with VLCKit. Where
    * `pins` is true and this is not (an Apple app without it, which plays nothing), a video of one of `origins`, its
    * captions and its thumbnails are refused unasked (`OriginRefusal.RefusedUnpinned`), as calls, sockets and pictures
    * go on. */
  def pinsVideo: Boolean = NetworkBackend.pins && origins.heldMedia

  /** A WebSocket to `url` — `ws://` or `wss://` where the platform has TLS; the Roku's `roStreamSocket` has none. A
    * relative `url` is on the origin (`resolve`), `http` made `ws` and `https` `wss`. */
  def webSocket(url: String): WebSocket = {
    val at = socket(url)
    if (origins.unpinnable(at)) throw unpinned(at)
    val ws = NetworkBackend.webSocket(at)
    // watched for a diagnostic, only while one listens (EveryUI's Debug network category)
    if (everyui.log.NetworkTrace.on) new SocketTrace(url, ws)
    ws
  }

  private def socket(url: String): String = {
    val full = resolve(url)
    if (full.startsWith("https://")) "wss://" + full.substring(8)
    else if (full.startsWith("http://")) "ws://" + full.substring(7)
    else full
  }

  /** A durable client to `url` on `channel`: `Event`s sequenced and replayed across a dropped connection, typed RPC
    * (`ask[Request, Response]`), reconnect per `config`. `info` identifies this client to the server. The types are
    * fabric case classes with their codecs (`given rw: RW[T] = RW.gen`). */
  def durable[Event: RW, Info: RW](url: String, channel: String, info: Info, config: DurableSocketConfig): DurableSocketClient[String, Event, Info] =
    new DurableSocketClient[String, Event, Info](
      createWebSocket = () => webSocket(url),
      config = config,
      outboundLog = new InMemoryEventLog[String, Event],
      initialChannelId = channel,
      info = info
    )

  /** The same, under a `clientId` of the app's choosing rather than a fresh one: what the server knows this client
    * by across reconnects. An app that signs different accounts in on one device names the account in it, so a new
    * sign-in is never taken for the old one's connection coming back. */
  def durableAs[Event: RW, Info: RW](url: String, channel: String, info: Info, config: DurableSocketConfig,
                                     clientId: String): DurableSocketClient[String, Event, Info] =
    new DurableSocketClient[String, Event, Info](
      createWebSocket = () => webSocket(url),
      config = config,
      outboundLog = new InMemoryEventLog[String, Event],
      initialChannelId = channel,
      info = info,
      clientId = clientId
    )

  /** Notified after each request settles: the call, its outcome (a result, or the error that failed the task) and
    * how long it took in milliseconds. The app installs this to ship request timing and failures to a server — it
    * is where a call that took 15s reveals itself. It must never throw (a throw here is swallowed) and must not
    * itself log through a path that loops back. Default: nothing. */
  var observe: (HttpCall, Either[Throwable, HttpResult], Long) => Unit = (_, _, _) => ()
  /** Where requests are never handed to [[observe]], by their address before any query (relative or whole, as they are
    * asked for): a log's own endpoint (`RemoteLog`), whose send would be timed, reported, and sent again. */
  @volatile var unobserved: Set[String] = Set.empty

  /** Basic HTTP: one request, the whole response as text; a relative URL is on the origin (`resolve`). Spice's HttpClient where it runs; the platform's stack
    * (roUrlTransfer, URLSession) elsewhere. Each request is timed and its outcome handed to [[observe]]. */
  def http(call: HttpCall): Task[HttpResult] = {
    val started = System.currentTimeMillis()
    sent(call.copy(url = resolve(call.url))).attempt.map { result =>
      val outcome: Either[Throwable, HttpResult] = result.fold(t => Left(t), value => Right(value))
      val ms = System.currentTimeMillis() - started
      if (observed(call.url)) try observe(call, outcome, ms) catch { case _: Throwable => () }
      if (everyui.log.NetworkTrace.on && observed(call.url)) try traced(call, outcome, ms) catch { case _: Throwable => () }
      result.fold(t => throw t, value => value)
    }
  }

  // to the platform's client, but for a pinned origin's where the platform cannot pin, which fails unsent
  private def sent(call: HttpCall): Task[HttpResult] =
    if (origins.unpinnable(call.url)) {
      val done = Task.completable[HttpResult]
      done.failure(unpinned(call.url))
      done
    }
    else NetworkBackend.http(call)

  private def unpinned(url: String): PinUnsupported = PinUnsupported(OriginAddress.of(url).getOrElse(""))

  // a request settled, told to a diagnostic (NetworkTrace): its sizes and time, and a body that is large by itself; a
  // log's own endpoint (`unobserved`) is not, whose send would be told and sent again
  private def traced(call: HttpCall, outcome: Either[Throwable, HttpResult], ms: Long): Unit = {
    val address = everyui.log.NetworkTrace.address(call.url)
    val sent = call.bodyBytes.map(_.length.toDouble).getOrElse(call.body.map(_.length.toDouble).getOrElse(0.0))
    val got = outcome.fold(_ => 0.0, r => r.bytes.map(_.length.toDouble).getOrElse(r.body.length.toDouble))
    everyui.log.NetworkTrace.heard("request", call.method + " " + address, List("status" -> outcome.fold(_ => "failed",
      r => r.status.toString), "ms" -> ms.toString, "sent" -> math.round(sent).toString,
      "got" -> math.round(got).toString) ++ outcome.fold(t => List("error" -> t.toString), _ => Nil))
    if (sent >= everyui.log.NetworkTrace.largeBytes)
      everyui.log.NetworkTrace.large("request body", sent, call.method + " " + address, "sent")
    if (got >= everyui.log.NetworkTrace.largeBytes)
      everyui.log.NetworkTrace.large("response body", got, call.method + " " + address, "heard")
  }

  private def observed(url: String): Boolean = unobserved.isEmpty || {
    val bare = url.takeWhile(c => c != '?' && c != '#')
    !unobserved.exists(u => u == bare || (u.indexOf("://") < 0 && bare.endsWith(u)))
  }

  def get(url: String): Task[HttpResult] = http(HttpCall("GET", url))

  /** POST `request` as JSON and read the reply as a `Response`: the whole of a JSON-over-HTTP API call. A status that
    * is not a success fails the task with an `HttpFailure` carrying the status and body, for the app to read its own
    * error format from. */
  def postJson[Request: RW, Response: RW](url: String, request: Request, headers: List[(String, String)] = Nil,
                                          timeout: Double = 0.0): Task[Response] =
    http(HttpCall("POST", url, ("Accept" -> "application/json") :: headers, Some(JsonFormatter.Compact(request.json)),
      timeout = timeout)).map { result =>
      if (result.ok) JsonParser(result.body).as[Response] else throw HttpFailure(result.status, result.body)
    }
  def post(url: String, body: String, contentType: String = "application/json"): Task[HttpResult] =
    http(HttpCall("POST", url, Nil, Some(body), contentType))
}

/** An HTTP request: a method, a URL, headers, and a text body with its content type. `timeout` is how many seconds it
  * may take, where a request is known to be slow (a server writing something new); 0 is the backend's own limit.
  * Spice's client keeps it itself; on a Roku and an Apple device the task fails once it has passed, a
  * TimeoutException, as the request runs on to the platform's own limit and its answer is let go. `credentials` sends
  * the browser's cookies and HTTP authentication to another origin, which must then answer with the page's origin
  * rather than `*`; its own origin has them either way. Only the web has the choice.
  *
  * `parts` is a multipart/form-data body (`multipart`), sent in place of `body` under a boundary of its own, which the
  * Content-Type names (`contentType` is not used). `bodyBytes` is a body of bytes, sent as they are in place of `body`,
  * of `contentType`. `binary` asks for the response's bytes as well as its text (`HttpResult.bytes`), for a file.
  *
  * {{{
  *   Network.http(HttpCall("POST", "/entity/download-export", body = Some(request), binary = true))
  *   Network.http(HttpCall.multipart("/feedback", List(FormPart.json("feedback", note), FormPart.file("file", "log.txt", log))))
  * }}} */
case class HttpCall(method: String, url: String, headers: List[(String, String)] = Nil, body: Option[String] = None,
                    contentType: String = "application/json", timeout: Double = 0.0, credentials: Boolean = false,
                    parts: List[FormPart] = Nil, bodyBytes: Option[Array[Byte]] = None, binary: Boolean = false)

object HttpCall {
  /** A multipart/form-data request of `parts` (RFC 7578, as a browser sends a form): fields of text and files. */
  def multipart(url: String, parts: List[FormPart], headers: List[(String, String)] = Nil, method: String = "POST",
                timeout: Double = 0.0, credentials: Boolean = false): HttpCall =
    HttpCall(method, url, headers, None, "multipart/form-data", timeout, credentials, parts)
}

/** An HTTP response: the status, the headers (as the backend surfaces them) and the body as text; and, where the call
  * asked for them (`binary`), the body's bytes as they came, which `body` then holds read as UTF-8. */
case class HttpResult(status: Int, headers: List[(String, String)], body: String, bytes: Option[Array[Byte]] = None) {
  def ok: Boolean = status >= 200 && status < 300

  /** The first value of the header `name`, whatever its case. */
  def header(name: String): Option[String] = {
    val wanted = name.toLowerCase
    headers.find(_._1.toLowerCase == wanted).map(_._2)
  }

  /** The Content-Type the server named, as it named it ("text/csv; charset=utf-8"). */
  def contentType: Option[String] = header("Content-Type")

  /** The type alone, without its parameters ("text/csv"). */
  def mime: Option[String] = contentType.map { t =>
    val semi = t.indexOf(";")
    (if (semi >= 0) t.substring(0, semi) else t).trim.toLowerCase
  }.filter(_.nonEmpty)

  /** The file name the server gave in its Content-Disposition (`attachment; filename="report.csv"`, or RFC 6266's
    * `filename*=UTF-8''r%C3%A9sum%C3%A9.pdf`, which wins), without any path in it. */
  def fileName: Option[String] = header("Content-Disposition").flatMap(Disposition.fileName)
}
