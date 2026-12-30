package everyui.image

import everyui.FxSpec
import everyui.component.ImageView

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** `ImageView.smooth`: a picture larger than itself is asked to be smoothed or not, as the app says; one in a box smaller
  * than itself smoothed either way. What is asked of JavaFX alone: it smooths whatever it is asked (NGImageView leaves its
  * flag unread), so what the other platforms draw is not seen here. */
class ImageSmoothSpec extends FxSpec {
  private def png: Array[Byte] = {
    val image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB)
    for (x <- 0 until 4; y <- 0 until 4) image.setRGB(x, y, if ((x + y) % 2 == 0) 0xff0000 else 0x0000ff)
    val out = new ByteArrayOutputStream
    ImageIO.write(image, "png", out)
    out.toByteArray
  }

  "A picture" should {
    "be asked to be smoothed or not as the app says, and to be smoothed in a box smaller than itself" in {
      val view = fx {
        val v = new ImageView
        v.sizedByPicture @= false
        v.size.width @= 200.0
        v.size.height @= 200.0
        v.showBytes(png, "image/png")
        v
      }
      eventually(view.image().width == 4.0) shouldBe true
      val native = view.node.fx.asInstanceOf[javafx.scene.image.ImageView]
      eventually(native.getImage != null && native.getImage.getProgress == 1.0) shouldBe true
      fx(native.isSmooth) shouldBe true
      fx(view.smooth @= false)
      fx(native.isSmooth) shouldBe false
      fx(view.size.width @= 3.0)
      fx(native.isSmooth) shouldBe true
      fx(view.size.width @= 200.0)
      fx(native.isSmooth) shouldBe false
      fx(view.smooth @= true)
      fx(native.isSmooth) shouldBe true
      fx(view.dispose())
    }
  }
}
