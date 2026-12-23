package everyui.image

import everyui.component.{Activity, Container, ImageView, RestCause}
import everyui.{FxSpec, ui}

/** With no budget (Android's, the desktop's), a picture let go out of sight is drawn again as it comes back on the
  * screen, whatever brings it there: its row taken out and put back, or a row a list put away while its screen was left
  * and put back after the screen came back, which the screen's walk passes over. Pictures here are 100 by 100. */
class ImageBackInSightSpec extends FxSpec {
  private def picture(n: Int): Image = new Image("/images/back-" + n.toString + ".png", 100.0, 100.0)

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
  }
}
