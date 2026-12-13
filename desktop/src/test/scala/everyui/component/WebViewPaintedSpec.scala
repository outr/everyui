package everyui.component

import everyui.{Color, FxSpec}
import everyui.render.RenderNode
import everyui.theme.{Palette, Theme}
import javafx.scene.layout.Pane

/** What a WebView says of its page as it comes, the same on every platform: `painted` and `loaded` false from each
  * `source` until the engine tells them (a first paint, then the load's end, which is a paint too), and true throughout
  * where no engine shows a page; and the ground it is drawn on behind a page that is not clear, the theme's background
  * until the page has painted, following the theme as it changes, and black after. The engine is a node that writes
  * down what it is given and is told by the spec what its page has done. */
class WebViewPaintedSpec extends FxSpec {
  /** A node whose engine tells what it is asked to: its page painted (`paint`) or loaded (`load`). */
  private class Engine extends RenderNode(new Pane) {
    var sources: List[String] = Nil
    var grounds: List[Color] = Nil
    var paint: () => Unit = () => ()
    var load: () => Unit = () => ()
    override def webReportsLoads(): Boolean = true
    override def setWebSource(url: String): Unit = sources = sources :+ url
    override def setWebGround(ground: Color): Unit = grounds = grounds :+ ground
    override def onWebPainted(f: () => Unit): Unit = paint = f
    override def onWebLoaded(f: () => Unit): Unit = load = f
  }

  "A WebView whose engine tells what its page does" should {
    "be neither painted nor loaded before its page is, and on the theme's ground" in {
      val node = fx(new Engine)
      val view = fx(new WebView("bridge", node))
      view.painted() shouldBe false
      view.loaded() shouldBe false
      node.grounds.lastOption shouldBe Some(Theme.background())
      fx(view.source @= "https://example.com/slow")
      view.painted() shouldBe false
      view.loaded() shouldBe false
      node.grounds.last shouldBe Theme.background()
    }
    "be painted once its page first paints, and on black then; loaded once it has loaded" in {
      val node = fx(new Engine)
      val view = fx(new WebView("bridge", node))
      fx(view.source @= "https://example.com/page")
      fx(node.paint())
      view.painted() shouldBe true
      view.loaded() shouldBe false
      node.grounds.last shouldBe Color.Black
      fx(node.load())
      view.painted() shouldBe true
      view.loaded() shouldBe true
      node.grounds.last shouldBe Color.Black
    }
    "be painted as it has loaded, where the engine tells no first paint" in {
      val node = fx(new Engine)
      val view = fx(new WebView("bridge", node))
      fx(view.source @= "https://example.com/page")
      fx(node.load())
      view.painted() shouldBe true
      view.loaded() shouldBe true
    }
    "be neither again as a new source is given, its ground the theme's again" in {
      val node = fx(new Engine)
      val view = fx(new WebView("bridge", node))
      fx(view.source @= "https://example.com/first")
      fx(node.load())
      view.loaded() shouldBe true
      fx(view.source @= "https://example.com/second")
      view.painted() shouldBe false
      view.loaded() shouldBe false
      node.grounds.last shouldBe Theme.background()
      node.sources shouldBe List("https://example.com/first", "https://example.com/second")
      fx(node.paint())
      view.painted() shouldBe true
    }
    "follow the theme with its ground until its page paints, and keep black after" in {
      val was = Theme.palette()
      val node = fx(new Engine)
      val view = fx(new WebView("bridge", node))
      try {
        fx(view.source @= "https://example.com/page")
        fx(Theme.palette @= Palette.light)
        node.grounds.last shouldBe Palette.light.background
        fx(Theme.palette @= Palette.dark)
        node.grounds.last shouldBe Palette.dark.background
        fx(node.paint())
        node.grounds.last shouldBe Color.Black
        fx(Theme.palette @= Palette.light)
        node.grounds.last shouldBe Color.Black
      } finally fx(Theme.palette @= was)
    }
    "tell nothing more once it is let go" in {
      val was = Theme.palette()
      val node = fx(new Engine)
      val view = fx(new WebView("bridge", node))
      fx(view.source @= "https://example.com/page")
      val told = node.grounds.size
      fx(view.dispose())
      try {
        fx(Theme.palette @= (if (was == Palette.light) Palette.dark else Palette.light))
        node.grounds.size shouldBe told
      } finally fx(Theme.palette @= was)
    }
  }

  "A WebView where no engine shows a page" should {
    "be painted and loaded throughout, as there is nothing to wait for" in {
      val view = fx(new WebView("bridge", new RenderNode(new Pane)))
      view.painted() shouldBe true
      view.loaded() shouldBe true
      fx(view.source @= "https://example.com/page")
      view.painted() shouldBe true
      view.loaded() shouldBe true
    }
  }
}
