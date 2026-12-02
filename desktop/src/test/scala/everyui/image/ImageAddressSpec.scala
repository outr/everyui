package everyui.image

import everyui.component.ImageView
import everyui.render.{Host, Platform}
import everyui.FxSpec

/** A picture's source is an address as it is where it begins with any URI scheme (`Image.scheme`), as RichFlow's run
  * pictures read theirs, and a path to find (`Platform.resolvePath`) otherwise: a `file:` URI as Java writes one
  * (`file:/home/...`, one slash), which has no `://`, was found as a path under the assets, and so was `data:` in a
  * custom emoji's address, a Roku's `tmp:/` and any other scheme without `//`. `Image.apply`, an `ImageView` sized by
  * its picture (`ImageView(source, height)`), a custom emoji's source and a map's tiles all read it so. */
class ImageAddressSpec extends FxSpec {
  private val mark = "images/everyui-mark.png"

  "A picture's address" should {
    "be a URI where it begins with any scheme, and a path otherwise" in {
      val schemes = List("https://example.com/a.png", "http://x/y", "file:/home/me/a.png", "file:///home/me/a.png",
        "data:image/png;base64,AAAA", "blob:https://example.com/1", "content://media/1", "pkg:/images/a.png",
        "tmp:/a.png", "cachefs:/a.png", "jar:file:/a.jar!/a.png", "svn+ssh://host/a.png", "x-app.v2:thing")
      val paths = List("images/a.png", "/images/a.png", "a.png", "C:/pictures/a.png", "c:\\a.png", "", ":a",
        "./x:y.png", "images/x:y.png", "1x:a.png", "//cdn.example.com/a.png")
      schemes.foreach(s => withClue(s)(Image.scheme(s) shouldBe true))
      paths.foreach(p => withClue(p)(Image.scheme(p) shouldBe false))
      schemes.foreach(s => withClue(s)(fx(Image.address(s)) shouldBe s))
      List(mark, "/" + mark).foreach(p => withClue(p)(fx(Image.address(p)) shouldBe fx(Platform.resolvePath(p))))
      fx(everyui.render.RichFlow.address("file:/home/me/a.png")) shouldBe "file:/home/me/a.png"
    }

    "load a file: URI with one slash, as Java writes it, at its natural size, as the path to it loads" in {
      val file = new java.io.File(Host.assets, mark)
      val oneSlash = file.toURI.toString
      oneSlash.startsWith("file:/") shouldBe true
      oneSlash.contains("://") shouldBe false
      def loaded(source: String): Image = {
        var got: Image = null
        fx(Image(source).map(i => got = i).startUnit())
        eventually(got != null) shouldBe true
        got
      }
      val byPath = loaded(mark)
      byPath.width should be > 0.0
      List(oneSlash, "file://" + file.getAbsolutePath).foreach { uri =>
        val i = loaded(uri)
        withClue(uri)((i.source, i.width, i.height) shouldBe ((uri, byPath.width, byPath.height)))
      }
    }

    "size an ImageView by a picture at a file: URI" in {
      val uri = new java.io.File(Host.assets, mark).toURI.toString
      val view = fx(ImageView(uri, 40.0))
      try {
        eventually(view.size.width() > 0.0) shouldBe true
        val i = fx(view.image())
        i.source shouldBe uri
        fx(view.size.width()) shouldBe (i.width * 40.0 / i.height) +- 0.001
        fx(view.size.height()) shouldBe 40.0
      } finally fx(view.dispose())
    }

    "be read so for a custom emoji" in {
      val uri = new java.io.File(Host.assets, mark).toURI.toString
      everyui.emoji.CustomEmoji("mark", uri).source shouldBe uri
      everyui.emoji.CustomEmoji("dot", "data:image/png;base64,AAAA").source shouldBe "data:image/png;base64,AAAA"
      fx(everyui.emoji.CustomEmoji("rel", mark).source) shouldBe fx(Platform.resolvePath(mark))
    }
  }
}
