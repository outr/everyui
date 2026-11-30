package everyui.auth

import everyui.async.Task
import everyui.qt.{Abi, OnQtThread, QtLayerSpec}
import everyui.render.SignInAccess
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.net.{Socket, URI}

/** Signing in with another site on the Qt backend, as the JavaFX desktop's SignInSpec checks it there: the redirect to
  * 127.0.0.1 at a port of this sign-in's own, listened for until it comes or the time runs out, the answer handed back
  * on the thread that draws (the layer's own events pumped, as no loop runs in a spec). A browser stands in for the
  * system's, so nothing opens on the screen. */
class QtSignInSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started
  private val callback = SignInCallback(loopback = "/signin")

  /** What the browser stand-in is sent to, and what it then asks for of the redirect (a plain GET over a socket,
    * which Scala Native has as the JVM does), reading the answer to its end. */
  private def browsing(follow: String => List[String]): Unit = SignInAccess.opener = url => {
    val t = new Thread(() => follow(url).foreach { address =>
      val u = new URI(address)
      val s = new Socket("127.0.0.1", u.getPort)
      try {
        val target = u.getRawPath + (if (u.getRawQuery == null) "" else "?" + u.getRawQuery)
        s.getOutputStream.write(("GET " + target + " HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n").getBytes("UTF-8"))
        s.getOutputStream.flush()
        s.getInputStream.readAllBytes()
      } finally s.close()
    })
    t.setDaemon(true)
    t.start()
  }

  private def signedIn(minutes: Double)(authorize: String => Task[String]): Option[String] = {
    var result: Option[Option[String]] = None
    SignIn.signInWith(callback, minutes)(authorize).map(r => result = Some(r)).start()
    val end = System.currentTimeMillis() + 10000L
    while (result.isEmpty && System.currentTimeMillis() < end) Abi.eui_test_pump(20.0)
    result.getOrElse(fail("the sign-in never ended"))
  }

  "Signing in on the Qt backend" should {
    "hand the app a loopback redirect, and answer with the address it ends at" in {
      var redirect = ""
      browsing(url => {
        val back = new URI(url).getQuery.stripPrefix("redirect_uri=")
        List(back.stripSuffix("/signin") + "/favicon.ico", back + "?code=abc&state=s1")
      })
      val ended = signedIn(1.0) { r =>
        redirect = r
        Task.pure("https://provider.example.com/authorize?redirect_uri=" + r)
      }
      redirect should fullyMatch regex """http://127\.0\.0\.1:\d+/signin"""
      ended shouldBe Some(redirect + "?code=abc&state=s1")
    }

    "be None where no redirect comes in time" in {
      browsing(_ => Nil)
      signedIn(0.01)(r => Task.pure("https://provider.example.com/authorize?redirect_uri=" + r)) shouldBe None
    }
  }
}
