package everyui.component

import everyui.{Color, FxSpec}
import everyui.render.RenderNode
import everyui.theme.Theme
import javafx.scene.layout.Pane

/** A sign-in at another site in a WebView, the same on every platform: where its page has gone (`WebView.address`), the
  * navigations the app takes (`stopAt`), and a page in a profile of its own (`fresh`), never shown in the shared one
  * where there is none. The engine is a node that writes down what it is given and is told by the spec what its page
  * does. */
class WebViewSignInSpec extends FxSpec {
  private class Engine extends RenderNode(new Pane) {
    var sources: List[String] = Nil
    var ground: Color = Color.Black
    var load: () => Unit = () => ()
    var went: String => Unit = _ => ()
    var asks: Option[String => Boolean] = None
    override def webReportsLoads(): Boolean = true
    override def setWebSource(url: String): Unit = sources = sources :+ url
    override def setWebGround(g: Color): Unit = ground = g
    override def onWebLoaded(f: () => Unit): Unit = load = f
    override def onWebAddress(f: String => Unit): Unit = went = f
    override def setWebStopAt(f: Option[String => Boolean]): Unit = asks = f
  }
  private val start = "https://example.com/start"
  private val done = "https://example.com/done?code=1"
  private def made(): (Engine, WebView) = {
    val node = fx(new Engine)
    val view = fx(new WebView("bridge", node))
    (node, view)
  }

  "A WebView's address" should {
    "be what the engine says, as it says it, and nothing before" in {
      val (node, view) = made()
      view.address() shouldBe ""
      fx(view.source @= start)
      view.address() shouldBe ""
      fx(node.went(start))
      view.address() shouldBe start
      fx(node.went("https://example.com/two"))
      view.address() shouldBe "https://example.com/two"
    }
    "be nothing of a sandboxed page" in {
      val (node, view) = made()
      fx(view.source @= start)
      fx(node.went(start))
      fx(view.sandbox @= Some(Set("allow-scripts")))
      view.address() shouldBe ""
      fx(node.went("https://example.com/two"))
      view.address() shouldBe ""
    }
  }

  "WebView.stopAt" should {
    "be asked of nothing where it is not set, and take what it says true of" in {
      val (node, view) = made()
      node.asks shouldBe None
      var asked: List[String] = Nil
      fx(view.stopAt @= Some(url => {
        asked = asked :+ url
        url.startsWith("https://example.com/done?")
      }))
      fx(view.source @= start)
      asked shouldBe Nil
      fx(node.asks.get("https://example.com/two")) shouldBe false
      fx(node.asks.get(done)) shouldBe true
      asked shouldBe List("https://example.com/two", done)
      fx(view.stopAt @= None)
      node.asks shouldBe None
    }
    "leave the page's address, and end the wait for it, on the theme's ground where it had drawn nothing" in {
      val (node, view) = made()
      fx(view.stopAt @= Some(_ => true))
      fx(view.source @= start)
      view.loaded() shouldBe false
      fx(node.asks.get(done)) shouldBe true
      view.address() shouldBe ""
      view.loaded() shouldBe true
      node.ground shouldBe Theme.background()
    }
    "take a navigation it throws at, so nothing is sent by mistake" in {
      val (node, view) = made()
      fx(view.stopAt @= Some(_ => throw new IllegalStateException("no")))
      fx(view.source @= start)
      fx(node.asks.get(done)) shouldBe true
    }
    "let the app take the view apart from inside it, and take what is asked after" in {
      val (node, view) = made()
      var times = 0
      fx(view.stopAt @= Some(_ => {
        times += 1
        view.dispose()
        true
      }))
      fx(view.source @= start)
      val ask = node.asks.get
      fx(ask(done)) shouldBe true
      fx(ask(done)) shouldBe true
      times shouldBe 1
    }
  }

  "A fresh WebView" should {
    "not show its page at all where it can have no profile of its own, and say so" in {
      // (this platform has none to give: JavaFX shows no page)
      WebView.whyNotFresh should not be None
      val (node, view) = made()
      fx(view.fresh @= true)
      fx(view.source @= start)
      node.sources.contains(start) shouldBe false
      view.problem() shouldBe WebView.whyNotFresh.map(why => WebProblem.NotFresh(why))
      view.problem().get.words should not be empty
      view.address() shouldBe ""
      fx(node.went(node.sources.last))
      view.address() shouldBe ""
    }
    "show it again, in the profile every page shares, only once the app says so" in {
      val (node, view) = made()
      fx(view.fresh @= true)
      fx(view.source @= start)
      fx(view.fresh @= false)
      view.problem() shouldBe None
      node.sources.last shouldBe start
    }
  }
}
