package everyui.component

import everyui.FxSpec
import everyui.file.Files
import everyui.render.RenderNode
import javafx.scene.layout.Pane

/** What a WebView is given that is larger than `WebView.largestSource` lets it take is refused before the engine sees
  * it, the same on every platform: `problem` is `WebProblem.TooLarge` with its size and the limit, and the view is given
  * a page of the words instead. Its size is known without loading it: a `Files.source`'s (`Files.sizeOf`, until it is
  * released), a `data:` address's length; an address the engine fetches itself is never weighed. */
class WebViewTooLargeSpec extends FxSpec {
  /** A node that writes down the addresses it is given. */
  private class Told extends RenderNode(new Pane) {
    var said: List[String] = Nil
    override def setWebSource(url: String): Unit = said = said :+ url
  }

  private def limited[T](limit: Long)(test: => T): T = {
    val was = WebView.largestSource
    WebView.largestSource = limit
    try test finally WebView.largestSource = was
  }

  "Files.sizeOf" should {
    "tell a source's size until it is released, and nothing of any other address" in {
      val source = fx(Files.source(new Array[Byte](1234), "text/html"))
      try Files.sizeOf(source) shouldBe Some(1234L)
      finally fx(Files.release(source))
      Files.sizeOf(source) shouldBe None
      Files.sizeOf("https://example.com/big.mp4") shouldBe None
    }
  }

  "A WebView given more than WebView.largestSource" should {
    "refuse a source too large, say so in `problem`, and show the words in its place" in limited(1000L) {
      val node = fx(new Told)
      val view = fx(new WebView("bridge", node))
      val source = fx(Files.source(new Array[Byte](4096), "text/html"))
      try {
        fx(view.source @= source)
        view.problem() shouldBe Some(WebProblem.TooLarge(4096L, 1000L))
        node.said.size shouldBe 1
        node.said.head should startWith("data:text/html")
        node.said.head should include(everyui.i18n.Words("media.tooLarge"))
        node.said.head should not include source
      } finally fx(Files.release(source))
    }
    "refuse a data: address longer than it, and take one within it" in limited(100L) {
      val node = fx(new Told)
      val view = fx(new WebView("bridge", node))
      val long = "data:text/html," + ("x" * 200)
      fx(view.source @= long)
      view.problem() shouldBe Some(WebProblem.TooLarge(long.length.toLong, 100L))
      val short = "data:text/html,<p>hi</p>"
      fx(view.source @= short)
      view.problem() shouldBe None
      node.said.last shouldBe short
    }
    "load a source within it, and never weigh an address the engine fetches" in limited(1000L) {
      val node = fx(new Told)
      val view = fx(new WebView("bridge", node))
      val source = fx(Files.source(new Array[Byte](999), "text/html"))
      try {
        fx(view.source @= source)
        view.problem() shouldBe None
        fx(view.source @= "https://example.com/huge.html")
        view.problem() shouldBe None
        node.said shouldBe List(source, "https://example.com/huge.html")
      } finally fx(Files.release(source))
    }
  }

  "WebProblem.TooLarge" should {
    "say its words in the language in use" in {
      WebProblem.TooLarge(1L, 0L).words shouldBe everyui.i18n.Words("media.tooLarge")
    }
  }
}
