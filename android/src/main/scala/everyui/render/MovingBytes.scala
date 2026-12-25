package everyui.render

/** The bytes of a picture that may move, as Android's `AnimatedImageDrawable` is to have them. Plain Scala
  * (MovingBytesSpec); whether a picture does move is `everyui.image.MovingPicture`'s to say. */
object MovingBytes {
  /** How many of a picture's first bytes `mayMove` reads. */
  val headBytes: Int = 21

  /** A frame shown for less than this, in ms, is shown for `slowed` instead, as browsers have it. */
  val shortest: Int = 20
  val slowed: Int = 100

  /** Whether a picture that starts with `head` may be one that Android plays: any GIF, or a WebP that says it is
    * animated. The one check a still picture costs: only the rest of what passes it is read. */
  def mayMove(head: Array[Byte]): Boolean = isGif(head) ||
    (isWebP(head) && named(head, 12, "VP8X") && head.length > 20 && (head(20) & 0x02) != 0)

  def isGif(bytes: Array[Byte]): Boolean = named(bytes, 0, "GIF8")

  private def isWebP(bytes: Array[Byte]): Boolean = named(bytes, 0, "RIFF") && named(bytes, 8, "WEBP")

  /** `bytes` with each frame's delay under `shortest` made `slowed`: Android slows only a GIF's, and not on every
    * version. The same array where there is none; what follows a break in the file is left as it is. */
  def paced(bytes: Array[Byte]): Array[Byte] =
    if (isGif(bytes)) pacedGif(bytes) else if (isWebP(bytes)) pacedWebP(bytes) else bytes

  // each graphic control extension's delay, in hundredths of a second, low byte first
  private def pacedGif(bytes: Array[Byte]): Array[Byte] = {
    var out = bytes
    var at = 13 + (if (bytes.length > 10) colours(bytes(10)) else 0)
    var going = true
    while (going && at + 1 < bytes.length) {
      val block = bytes(at) & 0xff
      if (block == 0x21) {
        if ((bytes(at + 1) & 0xff) == 0xf9 && at + 5 < bytes.length && bytes(at + 2) == 4) {
          val delay = ((bytes(at + 4) & 0xff) | ((bytes(at + 5) & 0xff) << 8)) * 10
          if (delay < shortest) {
            if (out eq bytes) out = bytes.clone()
            out(at + 4) = (slowed / 10).toByte
            out(at + 5) = 0
          }
        }
        at = pastBlocks(bytes, at + 2)
      }
      else if (block == 0x2c && at + 9 < bytes.length) at = pastBlocks(bytes, at + 11 + colours(bytes(at + 9)))
      else going = false
    }
    out
  }

  // the bytes of the colour table a GIF's `flags` say follows
  private def colours(flags: Byte): Int = if ((flags & 0x80) == 0) 0 else 3 << ((flags & 0x07) + 1)

  // past the data blocks from `from`, each led by its length, to after the empty one that ends them
  private def pastBlocks(bytes: Array[Byte], from: Int): Int = {
    var at = from
    while (at < bytes.length && bytes(at) != 0) at += 1 + (bytes(at) & 0xff)
    at + 1
  }

  // each ANMF chunk's duration, in ms, three bytes low first
  private def pacedWebP(bytes: Array[Byte]): Array[Byte] = {
    var out = bytes
    var at = 12L
    while (at + 8L <= bytes.length) {
      val chunk = at.toInt
      if (named(bytes, chunk, "ANMF") && chunk + 23 <= bytes.length) {
        val from = chunk + 8 + 12
        val delay = (bytes(from) & 0xff) | ((bytes(from + 1) & 0xff) << 8) | ((bytes(from + 2) & 0xff) << 16)
        if (delay < shortest) {
          if (out eq bytes) out = bytes.clone()
          out(from) = slowed.toByte
          out(from + 1) = 0
          out(from + 2) = 0
        }
      }
      val size = (bytes(chunk + 4) & 0xffL) | ((bytes(chunk + 5) & 0xffL) << 8) | ((bytes(chunk + 6) & 0xffL) << 16) |
        ((bytes(chunk + 7) & 0xffL) << 24)
      at += 8L + size + (size & 1L)
    }
    out
  }

  // whether `word` is at `at`
  private def named(bytes: Array[Byte], at: Int, word: String): Boolean = {
    var i = 0
    while (i < word.length && at + i < bytes.length && bytes(at + i) == word.charAt(i).toByte) i += 1
    i == word.length
  }
}
