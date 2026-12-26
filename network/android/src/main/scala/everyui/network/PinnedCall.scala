package everyui.network

import everyui.network.OriginRefusal.{RefusedCertificate, RefusedKey}
import java.io.IOException
import okhttp3.{Callback, MediaType, Request, RequestBody, Response}
import rapid.Task
import scala.util.Try
import scala.util.control.NonFatal

/** An `HttpCall` to a pinned origin, on its own client rather than Spice's, with all a call says: its bodies, its parts,
  * its bytes, its timeout. Any answer is its result, a redirect's too; one that did not hold a pinned key fails it with
  * `PinMismatch`, and a strict origin's with a certificate that is not good with `CertificateRefused`. */
object PinnedCall {
  def send(client: PinnedClient, call: HttpCall): Task[HttpResult] = Task.defer {
    val request = made(client, call)
    val done = Task.completable[HttpResult]
    client.calling(call.timeout).newCall(request).enqueue(new Callback {
      // (what is thrown here is the call's failure: on OkHttp's thread nothing else catches it)
      override def onResponse(c: okhttp3.Call, response: Response): Unit =
        try done.success(read(response, call.binary))
        catch { case NonFatal(t) => Try(done.failure(t)) }
        finally response.close()

      override def onFailure(c: okhttp3.Call, e: IOException): Unit = {
        val why = PinnedFailure.in(e) match {
          case Some(f) => f.refusal match {
            case RefusedKey => PinMismatch(f.address)
            case RefusedCertificate(problem) => CertificateRefused(f.address, problem)
            case _ => f
          }
          case None => e
        }
        Try(done.failure(why))
      }
    })
    done
  }

  // as `SpiceHttp` makes one of Spice's, but for the User-Agent, which the gate gives where neither the call nor the
  // origin has one
  private def made(client: PinnedClient, call: HttpCall): Request = {
    val own = call.headers.filter(h => call.parts.isEmpty || !h._1.equalsIgnoreCase("content-type"))
    val body: RequestBody =
      if (call.parts.nonEmpty) {
        val boundary = Multipart.boundary()
        RequestBody.create(Multipart.encode(call.parts, boundary), MediaType.parse(Multipart.contentType(boundary)))
      }
      else call.bodyBytes match {
        case Some(bytes) => RequestBody.create(bytes, MediaType.parse(call.contentType))
        case None => call.body match {
          case Some(text) => RequestBody.create(text, MediaType.parse(call.contentType))
          case None => null
        }
      }
    // a method that must have a body and was given none has an empty one
    val bodied = body != null || !List("POST", "PUT", "PATCH").contains(call.method)
    PinnedHeaders.request(call.url, own, client.address)
      .method(call.method, if (bodied) body else RequestBody.create(Array.emptyByteArray, null: MediaType)).build()
  }

  private def read(response: Response, binary: Boolean): HttpResult = {
    val names = response.headers()
    val headers = (0 until names.size()).toList.map(i => names.name(i) -> names.value(i))
    if (binary) {
      val bytes = response.body().bytes()
      HttpResult(response.code(), headers, new String(bytes, "UTF-8"), Some(bytes))
    }
    else HttpResult(response.code(), headers, response.body().string())
  }
}
