package everyui.image

/** Whether a picture's bytes hold more than one frame: an animated GIF, WebP or PNG. Read from the file's structure
  * alone, nothing decoded, and safe on any thread and any bytes: what is cut short or broken is still as far as it can
  * be read. Kept apart from what a Roku and an Apple TV compile, as it reads bytes they have no call for. */
object MovingPicture {
  /** Whether `bytes`, a whole file, are a picture of more than one frame: a GIF with a second image in it, a WebP whose
    * header says it is animated, a PNG with an `acTL` of over one frame before its picture. */
  def moves(bytes: Array[Byte]): Boolean =
    if (says(bytes, 0, "GIF87a") || says(bytes, 0, "GIF89a")) gif(bytes)
    else if (says(bytes, 0, "RIFF") && says(bytes, 8, "WEBP")) says(bytes, 12, "VP8X") && (at(bytes, 20) & 2) != 0
    else if (at(bytes, 0) == 0x89 && says(bytes, 1, "PNG\r\n\u001a\n")) png(bytes)
    else false

  // the byte at `i`, 0 past the end
  private def at(bytes: Array[Byte], i: Int): Int = if (i >= 0 && i < bytes.length) bytes(i) & 0xff else 0

  // whether the letters of `word` are at `i`
  private def says(bytes: Array[Byte], i: Int, word: String): Boolean = {
    var same = i >= 0 && i + word.length <= bytes.length
    var k = 0
    while (same && k < word.length) {
      same = (bytes(i + k) & 0xff) == word.charAt(k).toInt
      k += 1
    }
    same
  }

  // the bytes of a colour table, from the flags that say whether there is one and how large
  private def table(flags: Int): Int = if ((flags & 0x80) != 0) 3 * (1 << ((flags & 7) + 1)) else 0

  // walked block by block to a second image descriptor
  private def gif(bytes: Array[Byte]): Boolean = {
    var i = 13 + table(at(bytes, 10))
    var frames = 0
    var reading = true
    while (reading && frames < 2 && i < bytes.length) {
      val kind = at(bytes, i)
      if (kind == 0x2c) {
        if (i + 10 <= bytes.length) frames += 1
        // (its place and size, its colours, the size of its first codes)
        i = past(bytes, i + 10 + table(at(bytes, i + 9)) + 1)
      }
      else if (kind == 0x21) i = past(bytes, i + 2)
      // (a stray terminator, which decoders pass over)
      else if (kind == 0) i += 1
      else reading = false
    }
    frames > 1
  }

  // past the run of sub-blocks at `from`, each its length and that many bytes, ended by one of none
  private def past(bytes: Array[Byte], from: Int): Int = {
    var i = from
    while (at(bytes, i) != 0) i += at(bytes, i) + 1
    i + 1
  }

  // walked chunk by chunk to an `acTL`, which comes before the first `IDAT`
  private def png(bytes: Array[Byte]): Boolean = {
    var i = 8
    var moving = false
    var reading = true
    while (reading && i + 12 <= bytes.length) {
      val long = whole(bytes, i)
      if (says(bytes, i + 4, "acTL")) {
        moving = long >= 8 && whole(bytes, i + 8) > 1
        reading = false
      }
      else if (says(bytes, i + 4, "IDAT") || long < 0 || long > bytes.length - i - 12) reading = false
      else i += long + 12
    }
    moving
  }

  // four bytes, the largest first
  private def whole(bytes: Array[Byte], i: Int): Int =
    (at(bytes, i) << 24) | (at(bytes, i + 1) << 16) | (at(bytes, i + 2) << 8) | at(bytes, i + 3)
}
