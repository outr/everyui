package everyui.network

import fabric.*
import fabric.io.{JsonFormatter, JsonParser}
import rapid.Task
import spice.http.{ConnectionStatus, WebSocket}

import scala.concurrent.duration.DurationLong

/** Spice's `WebSocket` over the platform's socket (the Roku's `roStreamSocket` in a Task node, tvOS's
  * `URLSessionWebSocketTask`). Text frames; the platform reports open, each message and the close. */
class PlatformWebSocket(url: String) extends WebSocket {
  private var handle: Any = null
  private var opened: Boolean = false

  override def connect(): Task[ConnectionStatus] = {
    _status @= ConnectionStatus.Connecting
    val connected = Task.completable[ConnectionStatus]
    handle = uiSocketOpen(url,
      () => {
        opened = true
        _status @= ConnectionStatus.Open
        connected.success(ConnectionStatus.Open)
      },
      text => receive.text @= text,
      (code, reason) => {
        _status @= ConnectionStatus.Closed
        receive.close @= ()
        if (!opened) connected.success(ConnectionStatus.Closed)
      }
    )
    send.text.attach(text => uiSocketSend(handle, text))
    send.close.on(uiSocketClose(handle))
    connected
  }

  override def disconnect(): Unit = if (handle != null) uiSocketClose(handle)
}

/** Roku and tvOS: the platform's socket and HTTP stack behind the module's API. */
object NetworkBackend {
  /** Where relative URLs go when the app names nowhere (`Network.origin`): nowhere, off the web. */
  def origin(): String = ""
  def webSocket(url: String): WebSocket = new PlatformWebSocket(url)
  /** A binary frame's bytes, for a diagnostic (`SocketTrace`): not told here, where frames are text. */
  def sizeOf(data: spice.http.BinaryData): Long = -1L

  /** Whether a server can be held to a key here (`Network.origins`): on Apple devices, not on a Roku (`OriginPins`). */
  def pins: Boolean = OriginPins.pins
  def http(call: HttpCall): Task[HttpResult] = {
    val done = Task.completable[HttpResult]
    // a request that got no answer (no connection, no such host, a refused certificate, the platform's own time up:
    // status -1, or a Roku's negative curl code, the reason as the body) fails the task, as Spice's client fails it on
    // Android, the desktop and the web: an answer is only ever a status the server gave
    def settle(status: Int, result: HttpResult, why: String): Unit =
      // (a pinned origin's refusal is said as such)
      if (status < 0) done.failure(OriginPins.failure(status, call.url).getOrElse(new RuntimeException(call.method + " " +
        call.url + ": " + (if (why.isEmpty) "no answer" else why))))
      else done.success(result)
    if (call.parts.nonEmpty || call.bodyBytes.isDefined || call.binary) {
      val boundary = Multipart.boundary()
      // the body's type goes with it: a multipart body's names its boundary
      val typed = if (call.parts.nonEmpty) call.headers.filter(_._1.toLowerCase != "content-type") :+
          ("Content-Type" -> Multipart.contentType(boundary))
        else if (call.bodyBytes.isEmpty && call.body.isEmpty) call.headers
        else if (call.headers.exists(_._1.toLowerCase == "content-type")) call.headers
        else call.headers :+ ("Content-Type" -> call.contentType)
      val body = if (call.parts.nonEmpty) Multipart.encode(call.parts, boundary)
        else call.bodyBytes.getOrElse(call.body.map(_.getBytes("UTF-8")).getOrElse(Array.empty[Byte]))
      val hasBody = call.parts.nonEmpty || call.bodyBytes.isDefined || call.body.isDefined
      uiHttpBytes(call.method, call.url, json(typed), body, hasBody, call.binary,
        (status, headersJson, text, bytes) => settle(status,
          HttpResult(status, headers(headersJson), text, if (call.binary) Some(bytes) else None), text))
    }
    else {
      // a text body goes with its type, as Spice's client sends it, unless a header names one already
      val typed = if (call.body.isEmpty || call.headers.exists(_._1.toLowerCase == "content-type")) call.headers
        else call.headers :+ ("Content-Type" -> call.contentType)
      uiHttp(call.method, call.url, json(typed), call.body.getOrElse(""), call.body.isDefined,
        (status, headersJson, body) => settle(status, HttpResult(status, headers(headersJson), body), body))
    }
    // a call's own limit (`timeout`), where it has one, as Spice's client keeps it: the platform's own (a minute on
    // URLSession) otherwise
    if (call.timeout > 0.0) done.timeout((call.timeout * 1000.0).toLong.millis) else done
  }

  private def json(headers: List[(String, String)]): String = JsonFormatter.Compact(obj(headers.map((k, v) => k -> str(v))*))

  /** The response's headers as the platform gave them (a JSON object of names to values), none where it gave none. */
  private def headers(json: String): List[(String, String)] =
    try JsonParser(json).asObj.value.toList.map((k, v) => k -> (if (v.isStr) v.asString else v.toString))
    catch { case _: Throwable => Nil }
}
