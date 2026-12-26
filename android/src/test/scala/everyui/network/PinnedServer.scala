package everyui.network

import com.sun.net.httpserver.{HttpExchange, HttpsConfigurator, HttpsServer}
import java.net.InetSocketAddress
import java.util.concurrent.{ConcurrentLinkedQueue, ExecutorService, Executors, TimeUnit}
import scala.jdk.CollectionConverters.*

/** A home server on this machine, over TLS with `held`'s certificate, answering each request with `answer` and keeping
  * what it was asked; at `port`, or any that is free. */
final class PinnedServer(held: SelfSigned, answer: PinnedServer.Asked => PinnedServer.Answer, port: Int = 0) {
  private val threads: ExecutorService = Executors.newCachedThreadPool()
  private val heard = new ConcurrentLinkedQueue[PinnedServer.Asked]()
  private var closed = false
  private val server = HttpsServer.create(new InetSocketAddress("127.0.0.1", port), 0)
  server.setHttpsConfigurator(new HttpsConfigurator(held.context))
  server.setExecutor(threads)
  server.createContext("/", (x: HttpExchange) => handle(x))
  server.start()

  val origin: String = "https://127.0.0.1:" + server.getAddress.getPort.toString

  /** Every request that reached it, in order. */
  def asked: List[PinnedServer.Asked] = heard.asScala.toList
  def paths: List[String] = asked.map(_.path)

  private def handle(x: HttpExchange): Unit = try {
    val names = x.getRequestHeaders.asScala.toList.map((k, v) => k.toLowerCase -> v.asScala.toList)
    val request = PinnedServer.Asked(x.getRequestMethod, x.getRequestURI.toString, names.toMap,
      x.getRequestBody.readAllBytes())
    heard.add(request)
    val said = answer(request)
    said.headers.foreach((k, v) => x.getResponseHeaders.add(k, v))
    x.sendResponseHeaders(said.status, if (said.body.isEmpty) -1L else said.body.length.toLong)
    if (said.body.nonEmpty) x.getResponseBody.write(said.body)
  }
  finally x.close()

  /** Stopped, its port refusing and its threads gone; once, whoever asks. */
  def close(): Unit = if (!closed) {
    closed = true
    server.stop(0)
    threads.shutdownNow()
    threads.awaitTermination(10L, TimeUnit.SECONDS)
    ()
  }
}

object PinnedServer {
  case class Asked(method: String, path: String, headers: Map[String, List[String]], body: Array[Byte]) {
    def header(name: String): Option[String] = headers.get(name.toLowerCase).flatMap(_.headOption)
  }

  case class Answer(status: Int, body: Array[Byte] = Array.emptyByteArray, headers: List[(String, String)] = Nil)

  def text(status: Int, words: String, headers: List[(String, String)] = Nil): Answer =
    Answer(status, words.getBytes("UTF-8"), headers)
}
