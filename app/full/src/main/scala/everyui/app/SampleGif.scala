package everyui.app

/** Small GIFs made for the demos, written here rather than kept as files: a square of colour going round a grey ground,
  * a step a frame. */
object SampleGif {
  /** A GIF `side` pixels square (at most 255) of `frames` frames, each shown for `hundredths` of a second, playing for
    * ever: the square's colour is `red`, `green` and `blue` (0 to 255), and it starts `from` steps round. */
  def apply(side: Int, frames: Int, hundredths: Int, red: Int, green: Int, blue: Int, from: Int = 0): Array[Byte] = {
    val out = new StringBuilder
    out.append("GIF89a").append(byte(side)).append(byte(0)).append(byte(side)).append(byte(0))
    // 128 colours, the first the ground's, the second the square's, the rest never drawn
    out.append(byte(0xf6)).append(byte(0)).append(byte(0))
    out.append(byte(0x44)).append(byte(0x48)).append(byte(0x50))
    out.append(byte(red)).append(byte(green)).append(byte(blue))
    (0 until 126 * 3).foreach(_ => out.append(byte(0)))
    // again and again
    out.append(byte(0x21)).append(byte(0xff)).append(byte(11)).append("NETSCAPE2.0")
    out.append(byte(3)).append(byte(1)).append(byte(0)).append(byte(0)).append(byte(0))
    (0 until frames).foreach { f =>
      out.append(byte(0x21)).append(byte(0xf9)).append(byte(4)).append(byte(0))
      out.append(byte(hundredths % 256)).append(byte(hundredths / 256)).append(byte(0)).append(byte(0))
      out.append(byte(0x2c)).append(byte(0)).append(byte(0)).append(byte(0)).append(byte(0))
      out.append(byte(side)).append(byte(0)).append(byte(side)).append(byte(0)).append(byte(0))
      out.append(byte(7))
      drawn(out, side, 2.0 * math.Pi * ((f + from) % frames).toDouble / frames.toDouble)
      out.append(byte(0))
    }
    out.append(byte(0x3b))
    out.toString.getBytes("ISO-8859-1")
  }

  // a frame's pixels as codes of eight bits, each a colour, started afresh (128) before there are enough for nine, and
  // ended by 129: LZW with nothing packed
  private def drawn(out: StringBuilder, side: Int, turn: Double): Unit = {
    val across = side / 4
    val left = ((side - across) / 2.0 * (1.0 + math.cos(turn))).toInt
    val top = ((side - across) / 2.0 * (1.0 + math.sin(turn))).toInt
    val pixels = side * side
    var at = 0
    while (at < pixels) {
      val some = math.min(100, pixels - at)
      out.append(byte(some + 1)).append(byte(128))
      var i = 0
      while (i < some) {
        val x = (at + i) % side
        val y = (at + i) / side
        val inside = x >= left && x < left + across && y >= top && y < top + across
        out.append(byte(if (inside) 1 else 0))
        i += 1
      }
      at += some
    }
    out.append(byte(1)).append(byte(129))
  }

  private def byte(n: Int): Char = n.toChar
}
