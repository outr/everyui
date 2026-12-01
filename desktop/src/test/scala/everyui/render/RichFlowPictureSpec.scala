package everyui.render

import everyui.component.RichText
import everyui.text.TextRun
import everyui.{FxSpec, ui}

/** A picture in styled words (`TextRun.image`) whose address is a path rather than a URL is found as an `ImageView`'s
  * source is (`Platform.resolvePath`): a relative path and a site-absolute one in the app's own assets, as the other
  * backends find it (Qt and Android in their assets, the web against the page). Setting the runs never throws, a path
  * with nothing there drawing a picture that failed, and a URL is taken as it is. */
class RichFlowPictureSpec extends FxSpec {
  private val mark = "images/everyui-mark.png"

  // `runs` set on a RichText shown, and the pictures its flow draws, in order, once it has drawn them
  private def drawn(runs: List[TextRun])(test: Vector[javafx.scene.image.Image] => Unit): Unit = {
    val r = fx {
      val r = new RichText
      r.runs @= runs
      ui.children.clear()
      ui.children += r
      r
    }
    try {
      def pictures = r.node.fx.asInstanceOf[javafx.scene.Parent].getChildrenUnmodifiable.toArray.toVector.collect {
        case p: javafx.scene.layout.StackPane => p.getChildren.get(0).asInstanceOf[javafx.scene.image.ImageView].getImage
      }
      eventually(pictures.size == runs.count(_.image.nonEmpty)) shouldBe true
      test(fx(pictures))
    } finally fx {
      ui.children.clear()
      r.dispose()
    }
  }

  "A picture in styled words on the desktop" should {
    "find a relative and a site-absolute path in the app's assets, as an ImageView's source is found" in {
      fx(RichFlow.address(mark)) shouldBe fx(Platform.resolvePath(mark))
      fx(RichFlow.address("/" + mark)) shouldBe fx(Platform.resolvePath("/" + mark))
      fx(RichFlow.address(mark)) shouldBe new java.io.File(Host.assets, mark).toURI.toString
      drawn(List(TextRun("Fine "), TextRun("relative", image = mark), TextRun(" and "),
        TextRun("absolute", image = "/" + mark))) { pictures =>
        pictures.map(_.getUrl) shouldBe Vector(Platform.resolvePath(mark), Platform.resolvePath("/" + mark))
        pictures.foreach { p =>
          eventually(p.getProgress >= 1.0) shouldBe true
          fx(p.isError) shouldBe false
          fx(p.getWidth) should be > 0.0
        }
      }
    }

    "take a URL and a data address as they are" in {
      val file = new java.io.File(Host.assets, mark).toURI.toString
      val data = "data:image/png;base64," +
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
      fx(RichFlow.address(file)) shouldBe file
      fx(RichFlow.address("https://example.com/a.png")) shouldBe "https://example.com/a.png"
      fx(RichFlow.address(data)) shouldBe data
      drawn(List(TextRun("url", image = file))) { pictures =>
        pictures.map(_.getUrl) shouldBe Vector(file)
      }
    }

    "never throw as the runs are set where a path has nothing there, drawing a picture that failed" in {
      val missing = "pictures/not-there-" + System.nanoTime() + ".png"
      drawn(List(TextRun("Here "), TextRun("missing", image = missing, title = "Missing"), TextRun(" goes on"))) {
        pictures =>
          pictures.size shouldBe 1
          eventually(pictures.head.isError) shouldBe true
      }
      // and a path JavaFX cannot read as an address at all is a picture that failed too
      drawn(List(TextRun("odd", image = "::not an address::"))) { pictures =>
        eventually(pictures.head.isError) shouldBe true
      }
    }
  }
}
