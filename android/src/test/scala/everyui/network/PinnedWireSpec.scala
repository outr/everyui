package everyui.network

import everyui.network.PinnedServer.text
import java.io.IOException
import java.net.{InetSocketAddress, Proxy, ProxySelector, SocketAddress, URI}
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.{OkHttpClient, Request}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a pinned origin is sent whatever asks it, a call, a picture, a video or a part of one: its own address for a Host
  * and once, no Origin, which only a page has, and straight to it, whatever proxy the device is set to. */
class PinnedWireSpec extends AnyWordSpec with Matchers {
  // each kind of request made once, of a server that answers them all, `before` which nothing has been
  private def asked(test: PinnedServer => Unit, before: PinnedServer => Unit = _ => ()): Unit = {
    val server = new PinnedServer(SelfSigned.first, a => text(200, a.path))
    before(server)
    val origins = new PinnedOrigins
    val clients = new PinnedClients(origins)
    val ordinary = new OkHttpClient()
    val player = {
      origins @= List(PinnedOrigin(server.origin, List(SelfSigned.first.key)))
      new PinnedMediaCalls(server.origin + "/film.mp4", ordinary, clients, _ => (), progressive = true)
    }
    try {
      val call = server.origin + "/call"
      PinnedCall.send(clients.at(call).getOrElse(fail("not pinned")), HttpCall("GET", call)).sync().status shouldBe 200
      PinnedFetch.good(server.origin + "/picture", clients = clients).foreach(_.close())
      PinnedFetch.open(server.origin + "/part", media = true, clients = clients).foreach(_.close())
      player.newCall(new Request.Builder().url(server.origin + "/film.mp4").build()).execute().close()
      server.paths shouldBe List("/call", "/picture", "/part", "/film.mp4")
      test(server)
    }
    finally {
      player.close()
      clients.close()
      ordinary.dispatcher().executorService().shutdown()
      server.close()
    }
  }

  "A request to a pinned origin" should {
    "have one Host, the address and port it is pinned at, and no Origin" in asked { server =>
      server.asked.foreach { a =>
        withClue(a.path) {
          a.headers.get("host") shouldBe Some(List(server.origin.stripPrefix("https://")))
          a.headers.get("origin") shouldBe None
        }
      }
    }
    "go through no proxy the device is set to" in {
      val before = ProxySelector.getDefault
      val consulted = new AtomicInteger()
      val port = new AtomicInteger(-1)
      // a proxy that is not there, for this server alone, as other specs may be running: what asked for it would fail.
      // (The JDK's own sockets ask too, for a SOCKS one, which Android's do not: they are not what is looked at)
      ProxySelector.setDefault(new ProxySelector {
        override def select(uri: URI): java.util.List[Proxy] =
          if (uri.getScheme == "https" && uri.getPort == port.get) {
            consulted.incrementAndGet()
            java.util.Collections.singletonList(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("127.0.0.1", 1)))
          }
          else if (before == null) java.util.Collections.singletonList(Proxy.NO_PROXY)
          else before.select(uri)
        override def connectFailed(uri: URI, address: SocketAddress, e: IOException): Unit = ()
      })
      try asked(_ => consulted.get shouldBe 0, server => port.set(URI.create(server.origin).getPort))
      finally ProxySelector.setDefault(before)
    }
  }
}
