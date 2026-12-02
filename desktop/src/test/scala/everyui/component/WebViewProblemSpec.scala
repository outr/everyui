package everyui.component

import everyui.FxSpec
import everyui.file.Files
import everyui.media.PlayIn
import everyui.render.{Platform, RenderNode}
import javafx.scene.layout.Pane

/** A sound or a video a WebView's engine cannot play (`Platform.canPlay(type, PlayIn.WebView)`) is said, not loaded:
  * `problem` is `WebProblem.CannotPlay` with its type, and the view is given a page of the words instead; a page, or
  * an address whose type cannot be told, loads as before. The JavaFX desktop shows no page at all, so every sound and
  * video is one it cannot play there, where its player plays what JavaFX Media plays. Types are told by
  * `Files.typeOf`: a `Files.source`'s as given, a `data:` address's own, else by the path's extension. */
class WebViewProblemSpec extends FxSpec {
  /** A node that writes down the addresses it is given. */
  private class Told extends RenderNode(new Pane) {
    var said: List[String] = Nil
    override def setWebSource(url: String): Unit = said = said :+ url
  }

  "Platform.canPlay on the JavaFX desktop" should {
    "play nothing in a page, and in a player what JavaFX Media plays" in {
      Platform.canPlay("video/mp4", PlayIn.WebView) shouldBe false
      Platform.canPlay("video/mp4", PlayIn.VideoView) shouldBe true
      Platform.canPlay("video/mp4; codecs=\"avc1.42E01E, mp4a.40.2\"", PlayIn.VideoView) shouldBe true
      Platform.canPlay("audio/mpeg", PlayIn.VideoView) shouldBe true
      Platform.canPlay("video/webm", PlayIn.VideoView) shouldBe false
      Platform.canPlay("text/html", PlayIn.VideoView) shouldBe false
    }
  }

  "Files.typeOf" should {
    "tell a source's type as given, a data address's own, and a path's by its extension" in {
      val source = fx(Files.source(Array[Byte](1, 2, 3), "video/mp4"))
      try {
        Files.typeOf(source) shouldBe Some("video/mp4")
        Files.typeOf("data:audio/ogg;base64,AAAA") shouldBe Some("audio/ogg")
        Files.typeOf("https://example.com/talk.webm?t=3#start") shouldBe Some("video/webm")
        Files.typeOf("/media/meeting.MP4") shouldBe Some("video/mp4")
        Files.typeOf("https://example.com/watch") shouldBe None
        Files.typeOf("notes.unknownkind") shouldBe None
      } finally fx(Files.release(source))
      Files.typeOf(source) shouldBe Some("video/mp4")   // (by its name's extension, once let go)
    }
  }

  "A WebView given a sound or a video it cannot play" should {
    "say so in `problem` with its type, and show the words in place of loading it" in {
      val node = fx(new Told)
      val view = fx(new WebView("bridge", node))
      val source = fx(Files.source(Array[Byte](0, 0, 0, 24), "video/mp4"))
      try {
        fx(view.source @= source)
        view.problem() shouldBe Some(WebProblem.CannotPlay("video/mp4"))
        node.said.size shouldBe 1
        node.said.head should startWith("data:text/html")
        node.said.head should include(everyui.i18n.Words("media.cannotPlay"))
        node.said.head should not include source
      } finally fx(Files.release(source))
    }
    "load a page, or an address whose type cannot be told, as before, its problem gone" in {
      val node = fx(new Told)
      val view = fx(new WebView("bridge", node))
      fx(view.source @= "https://example.com/talk.webm")
      view.problem() shouldBe Some(WebProblem.CannotPlay("video/webm"))
      fx(view.source @= "https://example.com/page.html")
      view.problem() shouldBe None
      fx(view.source @= "https://example.com/watch?v=1")
      view.problem() shouldBe None
      node.said.drop(1) shouldBe List("https://example.com/page.html", "https://example.com/watch?v=1")
    }
  }
}
