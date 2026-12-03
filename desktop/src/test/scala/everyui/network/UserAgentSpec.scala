package everyui.network

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What EveryUI's network client says it is (Voidcraft's desktop audit: the Qt app's requests and sockets reached its
  * server as `Java-http-client`, which its sign-ins listed): `<App>/<version> EveryUI/<version> (<system>)`, sent with a
  * request and as a socket opens in place of the client's own, a request's own kept, and an agent of the app's own in
  * place of all of it. Against a server of the spec's own (HeaderServer). On the JavaFX desktop and Qt's JVM edition
  * (Spice over the JDK, whose socket opens with the headers it is given from spice 1.10.22) and on Qt's Scala Native
  * edition (libcurl); Android's (OkHttp, the same from 1.10.22) is checked on an emulator by checks' AgentAndroidCheck. */
class UserAgentSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val server = new HeaderServer

  override def afterAll(): Unit = {
    UserAgent.name("", "")
    UserAgent.set("")
    server.close()
  }

  private def get(path: String, headers: List[(String, String)] = Nil): Unit =
    Network.http(HttpCall("GET", server.http + path, headers = headers, timeout = 10.0)).attempt.sync()

  "EveryUI's User-Agent" should {
    "name the app, EveryUI's release and what it runs on" in {
      UserAgent.name("Spec", "1.2.3")
      UserAgent.runsOn("Linux; Spec 1")
      UserAgent() shouldBe "Spec/1.2.3 EveryUI/" + everyui.EveryUIRelease.version + " (Linux; Spec 1)"
      UserAgent.named shouldBe true
    }
    "go with a request in place of the client's own" in {
      get("plain")
      server.to("plain").map(_.get("user-agent")) shouldBe List(Some(UserAgent()))
    }
    "leave a request's own" in {
      get("own", List("User-Agent" -> "Mine/1"))
      server.to("own").map(_.get("user-agent")) shouldBe List(Some("Mine/1"))
    }
    "go as a socket opens" in {
      val ws = Network.webSocket(server.ws + "socket")
      ws.connect().attempt.start()
      try server.to("socket").headOption.flatMap(_.get("user-agent")) shouldBe Some(UserAgent())
      finally try ws.disconnect() catch { case _: Throwable => () }
    }
    "be the app's own whole where it says one" in {
      UserAgent.set("Whole/9 (mine)")
      try {
        get("whole")
        server.to("whole").map(_.get("user-agent")) shouldBe List(Some("Whole/9 (mine)"))
      } finally UserAgent.set("")
    }
  }
}
