package everyui.image

/** GIFs written for the specs, a frame at a time, their pixels as they are: a clear code often enough that every code
  * stays 8 bits wide. `colours` are the first of each one's table of 128. */
object TestGif {
  val colours: Vector[Int] = Vector(0xd02020, 0x20c040, 0x3050e0, 0xf0d020)

  /** A frame's box and its pixels (numbers of `colours`), what is done with it before the next, which colour is clear,
    * and whether its rows are written interlaced (they are given in the order they are drawn). */
  final case class Frame(left: Int, top: Int, width: Int, height: Int, pixels: Seq[Int], disposal: Int = 0, clear: Int = -1,
                         interlaced: Boolean = false)

  /** `side` pixels square, a frame of each of `shown`, each wholly of that colour. */
  def plain(side: Int, shown: Seq[Int], hundredths: Int = 2, again: Option[Int] = Some(0)): Array[Byte] =
    apply(side, side, shown.map(c => Frame(0, 0, side, side, Seq.fill(side * side)(c))), hundredths, again)

  /** `frames` on a picture `width` by `height`; `again` how many times it is played after the first, 0 for ever, None
    * where the file does not say. */
  def apply(width: Int, height: Int, frames: Seq[Frame], hundredths: Int, again: Option[Int]): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream
    def bytes(b: Int*): Unit = b.foreach(v => out.write(v))
    def short(v: Int): Unit = bytes(v & 0xff, v >> 8)
    out.write("GIF89a".getBytes("US-ASCII"))
    short(width)
    short(height)
    bytes(0xf6, 0, 0)
    (0 until 128).foreach { i =>
      val c = colours.lift(i).getOrElse(0)
      bytes((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)
    }
    again.foreach { n =>
      bytes(0x21, 0xff, 11)
      out.write("NETSCAPE2.0".getBytes("US-ASCII"))
      bytes(3, 1)
      short(n)
      bytes(0)
    }
    frames.foreach { f =>
      bytes(0x21, 0xf9, 4, (f.disposal << 2) | (if (f.clear >= 0) 1 else 0))
      short(hundredths)
      bytes(math.max(0, f.clear), 0, 0x2c)
      short(f.left)
      short(f.top)
      short(f.width)
      short(f.height)
      bytes(if (f.interlaced) 0x40 else 0, 7)
      val rows = f.pixels.grouped(f.width).toVector
      val order =
        if (!f.interlaced) rows.indices
        else (0 until f.height by 8) ++ (4 until f.height by 8) ++ (2 until f.height by 4) ++ (1 until f.height by 2)
      order.flatMap(rows).grouped(100).foreach { some =>
        bytes(some.size + 1, 128)
        some.foreach(p => bytes(p))
      }
      bytes(1, 129, 0)
    }
    bytes(0x3b)
    out.toByteArray
  }
}
