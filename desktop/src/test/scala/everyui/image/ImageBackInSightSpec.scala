package everyui.image

import everyui.component.{Activity, Container, ImageView, RestCause}
import everyui.render.Host
import everyui.{FxSpec, ui}

import java.io.File

/** With no budget (Android's, the desktop's), a picture let go out of sight is drawn again as it comes back on the
  * screen, whatever brings it there: its row taken out and put back, or a row a list put away while its screen was left
  * and put back after the screen came back, which the screen's walk passes over. One whose
  * new load fails says it is not drawn, and is asked for again as it next comes on the screen. Pictures here are 100 by
  * 100. */
class ImageBackInSightSpec extends FxSpec {
  private def file(n: Int): File = new File("target/imageback", "back-" + n.toString + ".png").getAbsoluteFile

  /** Picture `n`, its file written: 100 by 100, of one colour. */
  private def picture(n: Int): Image = {
    val at = file(n)
    at.getParentFile.mkdirs()
    val image = new java.awt.image.BufferedImage(100, 100, java.awt.image.BufferedImage.TYPE_INT_RGB)
    (0 until 100).foreach(x => (0 until 100).foreach(y => image.setRGB(x, y, 0x2244cc)))
    javax.imageio.ImageIO.write(image, "png", at)
    new Image("file://" + at.getPath, 100.0, 100.0)
  }

  /** Picture `n`'s file gone, and the copy the backend keeps of it. */
  private def lose(n: Int): Unit = {
    file(n).delete()
    fx(Host.forgetImage("file://" + file(n).getPath))
  }

  /** What the view draws: a picture that loaded. */
  private def pixels(v: ImageView): Boolean = fx(v.node.fx match {
    case i: javafx.scene.image.ImageView => i.getImage != null && !i.getImage.isError && i.getImage.getWidth == 100.0
    case _ => false
  })

  private def drawn(v: ImageView): String = fx(v.drawnSource)

  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
  }

  override def afterAll(): Unit = {
    fx {
      ui.children.clear()
      ImageBudget.trim()
      ImageBudget.megabytes @= ImageBudget.byDevice()
    }
    offStage()
    super.afterAll()
  }

  /** A view with its picture in a row in a screen, on the page, with no budget. */
  private def made(): (Container, Container, ImageView) = fx {
    ui.children.clear()
    ImageBudget.trim()
    ImageBudget.megabytes @= 0.0
    val screen = new Container
    val row = new Container
    val view = new ImageView
    view.image @= picture(1)
    row.children += view
    screen.children += row
    ui.children += screen
    (screen, row, view)
  }

  "A picture let go out of sight" should {
    "be drawn again as its row is taken out and put back" in {
      val (screen, row, view) = made()
      drawn(view) should endWith("back-1.png")
      fx {
        ImageView.showing(row, false)
        screen.children -= row
      }
      drawn(view) shouldBe ""
      // put back, and walked by nothing
      fx(screen.children += row)
      drawn(view) should endWith("back-1.png")
      fx(view.drawing()) shouldBe true
    }

    "be drawn again as a row put away while its screen was left is put back" in {
      val (screen, row, view) = made()
      // the screen left, as UIScreen leaves one
      fx {
        ImageView.showing(screen, false, passHidden = true)
        Activity.hide(screen, RestCause.Screen, true)
      }
      drawn(view) shouldBe ""
      fx(view.drawing()) shouldBe false
      // its list puts the row away meanwhile (hidden, at rest), and the screen comes back: the row is passed over
      fx {
        row.visible @= false
        Activity.hide(row, RestCause.Hidden, true)
        Activity.hide(screen, RestCause.Screen, false)
        ImageView.showing(screen, true, passHidden = true)
      }
      drawn(view) shouldBe ""
      // the row put back for the same entry, its view kept: on the screen, so drawn
      fx {
        Activity.hide(row, RestCause.Hidden, false)
        row.visible @= true
      }
      drawn(view) should endWith("back-1.png")
      fx(view.drawing()) shouldBe true
    }

    "stay let go while what it is in stays hidden" in {
      val (screen, row, view) = made()
      fx {
        row.visible @= false
        ImageView.showing(row, false)
      }
      drawn(view) shouldBe ""
      // the screen taken out and put back: the row still hidden, nothing drawn
      fx(ui.children -= screen)
      fx(ui.children += screen)
      drawn(view) shouldBe ""
      fx(row.visible @= true)
      drawn(view) should endWith("back-1.png")
    }

    "say it is not drawn where its new load fails, and be asked for again as it next comes on the screen" in {
      val (screen, row, view) = made()
      fx(view.drawing()) shouldBe true
      fx {
        ImageView.showing(row, false)
        screen.children -= row
      }
      lose(1)
      fx(screen.children += row)
      drawn(view) should endWith("back-1.png")
      // a picture asked for after it that fails too: once that has been told, the first has been answered
      var settled = false
      fx(Host.imageThen("file://" + file(9).getPath)(_ => settled = true))
      eventually(settled) shouldBe true
      fx(view.drawing()) shouldBe false
      pixels(view) shouldBe false
      // its file back, and nothing said to the view: still not drawn
      fx(picture(1))
      fx(view.drawing()) shouldBe false
      // off the screen and on again, walked by nothing
      fx(screen.children -= row)
      fx(screen.children += row)
      eventually(fx(view.drawing())) shouldBe true
      pixels(view) shouldBe true
    }

    "keep the picture it draws where another asked for in its place fails" in {
      val (_, _, view) = made()
      fx(view.drawing()) shouldBe true
      picture(2)
      lose(2)
      fx(view.image @= new Image("file://" + file(2).getPath, 100.0, 100.0))
      var settled = false
      fx(Host.imageThen("file://" + file(9).getPath)(_ => settled = true))
      eventually(settled) shouldBe true
      pixels(view) shouldBe true
      fx(view.drawing()) shouldBe true
    }
  }
}
