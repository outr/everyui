package everyui.render

import java.nio.IntBuffer
import javafx.scene.image.{PixelBuffer, PixelFormat, WritableImage}

/** The first frame of a GIF that moves, as a picture any view draws, with the file a `GifPlayer` plays it from. */
private[render] final class MovingStill private (val file: GifFile, val pixels: Array[Int])
  extends WritableImage(MovingStill.buffer(file, pixels))

private[render] object MovingStill {
  /** The first frame of `bytes`, where they are a GIF of more than one. On any thread. */
  def of(bytes: Array[Byte]): Option[MovingStill] = GifFile(bytes).filter(_.frames.size > 1).map { file =>
    val canvas = new GifCanvas(file, new Array[Int](file.width * file.height))
    canvas.draw(0, file.pixels(file.frames.head))
    new MovingStill(file, canvas.pixels)
  }

  /** `pixels`, `file`'s size, as a picture's own: changed there, they are drawn as the buffer is told
    * (`updateBuffer`). Each is wholly clear or wholly opaque, so the same premultiplied. */
  def buffer(file: GifFile, pixels: Array[Int]): PixelBuffer[IntBuffer] =
    new PixelBuffer[IntBuffer](file.width, file.height, IntBuffer.wrap(pixels), PixelFormat.getIntArgbPreInstance)
}
