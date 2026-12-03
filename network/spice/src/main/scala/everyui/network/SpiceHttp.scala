package everyui.network

import rapid.Task
import spice.http.{Headers, HttpMethod, HttpRequest, WebSocket}
import spice.http.client.{ClientPlatform, HttpClient, HttpClientImplementation, HttpClientImplementationManager, RetryManager}
import spice.http.client.intercept.Interceptor
import spice.http.content.{BytesContent, Content, StringContent}
import spice.net.{ContentType, DNS, URL}

import scala.concurrent.duration.*

/** The network module on a backend where Spice's own client runs (the JVM, Scala.js): one `HttpClient` over the
  * implementation the backend names — named rather than found through moduload's classpath scan, which an APK
  * or a native image has no resources for. */
object SpiceHttp {
  /** Name the client implementation for `HttpClient`'s companion, which asks the implementation manager as it
    * initialises: a no-op where moduload already found one on the classpath. */
  def use(implementation: HttpClientImplementation): Unit =
    try HttpClientImplementationManager.register(_ => implementation)
    catch case _: IllegalArgumentException => ()

  /** How often a connection that speaks HTTP/2 is pinged: one whose pong has not come by the next ping is taken for
    * dead, failed with every call on it, and dropped from the pool, so what comes after goes out on a fresh one. A
    * connection the network dropped without a word (a television asleep, a router's table cleared) was otherwise found
    * only by a call's timing out on it, a minute later, each call sent on it meanwhile waiting the same minute. Where
    * the client has no pings (the JDK's), nothing changes. */
  val ping: FiniteDuration = 15.seconds

  def client(implementation: HttpClientImplementation): HttpClient = HttpClient(
    request = HttpRequest(),
    implementation = implementation,
    retryManager = RetryManager.simple(retries = 2, delay = 1.second),
    interceptor = Interceptor.empty,
    saveDirectory = ClientPlatform.defaultSaveDirectory,
    timeout = 60.seconds,
    streamingTimeout = None,
    pingInterval = Some(ping),
    dns = DNS.default,
    dropNullValuesInJson = false,
    sessionManager = None,
    failOnHttpStatus = false,
    validateSSLCertificates = true,
    followRedirects = true,
    withCredentials = false,
    proxy = None,
    failures = 0
  )

  /** A binary frame's bytes, where they are a buffer's (spice's own frames); -1 where they are not (a browser's Blob). */
  def sizeOf(data: spice.http.BinaryData): Long = data match {
    case spice.http.ByteBufferData(bb) => bb.remaining().toLong
    case _ => -1L
  }

  /** A socket to `url`, opened with `headers` (the agent's: `agentHeaders`, where the client passes them on). */
  def webSocket(client: HttpClient, url: String, headers: Headers = Headers.empty): WebSocket =
    client.implementation.instance(client).webSocket(URL.parse(url), headers)

  /** EveryUI's User-Agent (`UserAgent`) as a socket's opening headers. */
  def agentHeaders: Headers = Headers.empty.withHeader("User-Agent", UserAgent())

  /** `call` with EveryUI's User-Agent (`UserAgent`), unless it names one of its own: for a client that lets a request
    * say it, which a browser does not (its own always goes, and one of the page's would have the server asked first,
    * CORS's preflight). */
  def withAgent(call: HttpCall): HttpCall =
    if (call.headers.exists(_._1.toLowerCase == "user-agent")) call
    else call.copy(headers = call.headers :+ ("User-Agent" -> UserAgent()))

  /** A request, what is made of it before it goes (its URL parsed, its content typed) made inside the task: a failure
    * there fails the task, as one in sending does, for `attempt` and `Network.observe` to see, rather than throwing
    * from the call. */
  def call(client: HttpClient, call: HttpCall): Task[HttpResult] = Task.defer(send(client, call))

  private def send(client: HttpClient, call: HttpCall): Task[HttpResult] = {
    var c = client.url(URL.parse(call.url)).method(HttpMethod(call.method)).withCredentials(call.credentials)
    if (call.timeout > 0.0) c = c.timeout((call.timeout * 1000.0).toLong.millis)
    // a multipart body's Content-Type is its own, naming its boundary
    call.headers.filter(h => call.parts.isEmpty || h._1.toLowerCase != "content-type")
      .foreach((k, v) => c = c.header(k, v))
    if (call.parts.nonEmpty) {
      val boundary = Multipart.boundary()
      c = c.content(BytesContent(Multipart.encode(call.parts, boundary), ContentType.parse(Multipart.contentType(boundary))))
    }
    else call.bodyBytes match {
      case Some(bytes) => c = c.content(BytesContent(bytes, ContentType.parse(call.contentType)))
      case None => call.body.foreach(b => c = c.content(StringContent(b, ContentType.parse(call.contentType))))
    }
    c.send().flatMap { response =>
      val headers = response.headers.map.toList.flatMap((k, vs) => vs.map(v => k -> v))
      if (call.binary) response.content.map(bytes).getOrElse(Task.pure(Array.empty[Byte])).map { b =>
        HttpResult(response.status.code, headers, new String(b, "UTF-8"), Some(b))
      }
      else response.content.map(_.asString).getOrElse(Task.pure("")).map(body => HttpResult(response.status.code, headers, body))
    }
  }

  /** A response's bytes as they came: kept as bytes where the client kept them, a text response's as its UTF-8, and a
    * file the client spooled a large one to read back. */
  private def bytes(content: Content): Task[Array[Byte]] = content match {
    case b: BytesContent => Task.pure(b.value)
    case s: StringContent => Task.pure(s.value.getBytes("UTF-8"))
    case other => other.asStream.toList.map(_.toArray)
  }
}
