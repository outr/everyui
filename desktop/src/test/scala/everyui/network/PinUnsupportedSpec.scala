package everyui.network

import java.net.InetSocketAddress
import java.nio.channels.ServerSocketChannel
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.Failure

/** An origin held to a key (`Network.origins`) where the platform cannot hold it to one (`Network.pins`: the
  * desktop, as the web and a Roku): a call to it fails and a socket is not made, and nothing connects to it. */
class PinUnsupportedSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  // one that takes connections and never answers. Not blocking, so asking it for a connection says at once if none came
  private val server = ServerSocketChannel.open()
  server.bind(new InetSocketAddress("127.0.0.1", 0))
  server.configureBlocking(false)
  private val origin = "https://127.0.0.1:" + server.socket().getLocalPort.toString

  override def afterAll(): Unit = {
    Network.origins @= Nil
    server.close()
  }

  "A pinned origin where it cannot be pinned" should {
    "have a call to it fail, saying so, and nothing connect to it" in {
      Network.pins shouldBe false
      Network.origins @= List(PinnedOrigin(origin, List("A" * 43), headers = () => List("Authorization" -> "secret")))
      val refused = Network.get(origin + "/a").attempt.sync()
      refused shouldBe Failure(PinUnsupported(origin))
      refused.failed.map(_.getMessage).getOrElse("") should include("cannot be pinned here")
      server.accept() shouldBe null
    }
    "have no socket made to it" in {
      a[PinUnsupported] should be thrownBy Network.webSocket(origin + "/socket")
      server.accept() shouldBe null
    }
  }
}
