package everyui.render

/** The first `left` bytes of `in` and no more, read as they are asked for (a range of a `Files.source` served to a web
  * view, WebSandbox.respond): closing it closes `in`. */
class BoundedStream(in: java.io.InputStream, private var left: Long) extends java.io.InputStream {
  override def read(): Int =
    if (left <= 0L) -1
    else {
      val b = in.read()
      if (b >= 0) left -= 1L
      b
    }

  override def read(into: Array[Byte], offset: Int, length: Int): Int =
    if (length == 0) 0
    else if (left <= 0L) -1
    else {
      val n = in.read(into, offset, math.min(length.toLong, left).toInt)
      if (n > 0) left -= n.toLong
      n
    }

  override def available(): Int = math.min(in.available().toLong, left).toInt

  override def close(): Unit = in.close()
}
