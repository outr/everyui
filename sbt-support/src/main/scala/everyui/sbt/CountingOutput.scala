package everyui.sbt

import java.io.OutputStream

/** An output stream that counts what goes through it to `underlying`, so a zip written with java.util.zip knows where
  * each entry's header starts (NativeLibs.store pads a native library's header so its data starts on a page). */
final class CountingOutput(underlying: OutputStream) extends OutputStream {
  private var count = 0L

  /** The bytes written so far. */
  def written: Long = count

  override def write(b: Int): Unit = {
    underlying.write(b)
    count += 1
  }

  override def write(b: Array[Byte], off: Int, len: Int): Unit = {
    underlying.write(b, off, len)
    count += len
  }

  override def flush(): Unit = underlying.flush()

  override def close(): Unit = underlying.close()
}
