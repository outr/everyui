package everyui.render

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable

/** A moving picture's bytes made into what plays them, by Android 9's ImageDecoder: touched only behind a check of the
  * version. */
object MovingDecoder {
  /** `bytes` to be drawn `wide` by `high` screen pixels (0 where not known), at rest on its first frame; null
    * where Android finds no animation in them. Reads the bytes as it plays, so they are not to change.
    * On a loading thread. */
  def apply(bytes: Array[Byte], wide: Int, high: Int): MovingDrawable = {
    var whole = true
    // (a source made from the array itself is Android 12's)
    val source = ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
    val decoded = ImageDecoder.decodeDrawable(source, (decoder, info, _) => {
      val own = info.getSize
      val (w, h) = MovingSize.target(own.getWidth, own.getHeight, wide, high)
      whole = MovingBytes.isGif(bytes) || !MovingSize.smaller(own.getWidth, own.getHeight, w, h)
      decoder.setTargetSize(w, h)
    })
    decoded match {
      case frames: AnimatedImageDrawable => new MovingDrawable(frames, whole)
      case _ => null
    }
  }
}
