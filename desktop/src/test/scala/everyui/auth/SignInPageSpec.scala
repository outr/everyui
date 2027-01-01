package everyui.auth

import everyui.FxSpec
import everyui.async.Task
import everyui.render.SignInAccess

/** A provider's page the app closes itself (`SignIn.show`), on the desktop: the browser sent to the address once it
  * comes, and to none that comes after the page was closed; and `closed` told once, by the app, by an address that is
  * "", by a browser that would not open, or by the time running out. A stand-in for the system's browser keeps the
  * addresses it is sent, so nothing opens on the screen. */
class SignInPageSpec extends FxSpec {
  private val provider = "https://provider.example.com/authorize?state=s1"
  private var sent = List.empty[String]

  private def shown(minutes: Double = 10.0, open: String => Unit = url => { sent = sent :+ url })(
      address: Task[String]): SignInPage = fx {
    sent = Nil
    SignInAccess.opener = open
    SignIn.show(minutes)(address)
  }

  private def closed(page: SignInPage): Boolean = fx(page.closed())

  "A sign-in's page on the desktop" should {
    "open the browser at its address, and be up until the app closes it" in {
      val page = shown()(Task.pure(provider))
      fx(sent) shouldBe List(provider)
      closed(page) shouldBe false
      fx(page.close())
      closed(page) shouldBe true
    }
    "wait for an address that comes later" in {
      var come: String => Unit = _ => ()
      val page = shown()(Task.async[String](done => come = done))
      fx(sent) shouldBe Nil
      fx(come(provider))
      fx(sent) shouldBe List(provider)
      closed(page) shouldBe false
      fx(page.close())
    }
    "open nothing once it is closed, whatever address comes" in {
      var come: String => Unit = _ => ()
      val page = shown()(Task.async[String](done => come = done))
      fx(page.close())
      closed(page) shouldBe true
      fx(come(provider))
      fx(sent) shouldBe Nil
    }
    "be closed with no address to open, or no browser to open it" in {
      closed(shown()(Task.pure(""))) shouldBe true
      sent shouldBe Nil
      closed(shown(open = _ => throw new RuntimeException("no browser"))(Task.pure(provider))) shouldBe true
    }
    "be closed as its time runs out, and tell it once" in {
      var told = 0
      val page = fx {
        val p = shown(minutes = 0.0)(Task.pure(provider))
        p.closed.attach(_ => told += 1)
        p
      }
      eventually(closed(page)) shouldBe true
      fx(page.close())
      fx(told) shouldBe 1
    }
  }

  override def afterAll(): Unit = {
    SignInAccess.opener = url => everyui.render.Platform.openUrl(url)
    super.afterAll()
  }
}
