package everyui.qt

import everyui.image.Image
import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A picture at a `file:` address loads from the file it names on Qt (both editions), in each form a `file:` URI takes:
  * one slash, as Java's `File.toURI` writes it (`file:/home/...`), which `Image.apply` found as a path under the assets
  * (it has no `://`) and `Host.file` read as one too; three slashes, as EveryUI writes its own; a `localhost`
  * authority; and escapes (`%20`) undone. Each at the natural size the path to it loads at. */
class QtFileAddressSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def size(uri: String): (Double, Double) = {
    var got = (-1.0, -1.0)
    Platform.loadImage(uri, (w, h) => got = (w, h))
    got
  }

  "A picture's file: address" should {
    "load the file it names, in every form" in {
      val mark = new java.io.File(Host.file("/images/everyui-mark.png")).getAbsoluteFile
      val natural = size("/images/everyui-mark.png")
      natural._1 should be > 0.0
      // a copy in a folder whose name has a space, which a URI escapes
      val dir = java.nio.file.Files.createTempDirectory("everyui spaced")
      val spaced = dir.resolve("the mark.png")
      java.nio.file.Files.copy(mark.toPath, spaced)
      try {
        val forms = List(mark.toURI.toString, "file://" + mark.getPath, "file://localhost" + mark.getPath,
          spaced.toUri.toString, spaced.toFile.toURI.toString)
        forms.exists(_.contains("%20")) shouldBe true
        forms.foreach { uri =>
          withClue(uri) {
            Image.address(uri) shouldBe uri
            size(uri) shouldBe natural
            var loaded: Image = null
            Image(uri).map(i => loaded = i).startUnit()
            loaded should not be null
            (loaded.width, loaded.height) shouldBe natural
          }
        }
      } finally {
        java.nio.file.Files.deleteIfExists(spaced)
        java.nio.file.Files.deleteIfExists(dir)
      }
    }
  }
}
