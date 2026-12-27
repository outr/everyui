package everyui.image

/** A `data:` address read, and bytes as words: what Android and the desktop read a picture written into its address
  * with (`SvgImage`), and an app a picture it was handed. Bytes go into arrays and characters are looked at one by one
  * here, which every platform compiles. */
object DataAddress {
  /** A `data:` address's media type and bytes (base64 or percent-encoded); None for any other address, or one that
    * cannot be read. */
  def apply(url: String): Option[(String, Array[Byte])] = {
    val comma = url.indexOf(',')
    if (!url.startsWith("data:") || comma < 0) None
    else {
      val head = url.substring(5, comma).split(';').toList.map(_.trim)
      val body = url.substring(comma + 1)
      try Some((head.headOption.getOrElse(""),
        if (head.contains("base64")) base64(body) else percent(body)))
      catch { case _: IllegalArgumentException => None }
    }
  }

  /** `bytes` written into an address of their own, `kind` their media type (`image/jpeg`): base64, by hand as it
    * is read (java.util.Base64 is Android 8's). */
  def of(kind: String, bytes: Array[Byte]): String = {
    val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".getBytes("UTF-8")
    val out = new Array[Byte]((bytes.length + 2) / 3 * 4)
    var i = 0
    var at = 0
    while (i < bytes.length) {
      val left = bytes.length - i
      val b = ((bytes(i) & 0xff) << 16) | ((if (left > 1) bytes(i + 1) & 0xff else 0) << 8) |
        (if (left > 2) bytes(i + 2) & 0xff else 0)
      out(at) = letters((b >> 18) & 63)
      out(at + 1) = letters((b >> 12) & 63)
      out(at + 2) = if (left > 1) letters((b >> 6) & 63) else padding
      out(at + 3) = if (left > 2) letters(b & 63) else padding
      at += 4
      i += 3
    }
    "data:" + kind + ";base64," + text(out)
  }

  /** Bytes as words, read as UTF-8. */
  def text(bytes: Array[Byte]): String = new String(bytes, "UTF-8")

  // `=`
  private val padding: Byte = 61

  // base64 as a MIME decoder reads it, past line breaks, spaces and anything else outside its alphabet, to the first
  // `=`; by hand, as java.util.Base64 is Android 8's
  private def base64(s: String): Array[Byte] = {
    val out = new Array[Byte](s.length / 4 * 3 + 3)
    var at = 0
    var bits = 0
    var held = 0
    var i = 0
    while (i < s.length && s.charAt(i) != '=') {
      val c = s.charAt(i)
      val v =
        if (c >= 'A' && c <= 'Z') c - 'A'
        else if (c >= 'a' && c <= 'z') c - 'a' + 26
        else if (c >= '0' && c <= '9') c - '0' + 52
        else if (c == '+') 62
        else if (c == '/') 63
        else -1
      if (v >= 0) {
        bits = ((bits << 6) | v) & 0xffff
        held += 6
        if (held >= 8) {
          held -= 8
          out(at) = ((bits >> held) & 0xff).toByte
          at += 1
        }
      }
      i += 1
    }
    out.take(at)
  }

  // %XX escapes as their bytes, everything else as its UTF-8
  private def percent(s: String): Array[Byte] = {
    // (a character is three bytes at the most, and a pair of them four)
    val out = new Array[Byte](s.length * 3)
    var at = 0
    // where what is not escaped yet to be written begins
    var from = 0
    def flush(to: Int): Unit = if (to > from) {
      val bytes = s.substring(from, to).getBytes("UTF-8")
      var k = 0
      while (k < bytes.length) {
        out(at) = bytes(k)
        at += 1
        k += 1
      }
    }
    var i = 0
    while (i < s.length) {
      val high = if (s.charAt(i) == '%' && i + 2 < s.length) digit(s.charAt(i + 1)) else -1
      val low = if (high >= 0) digit(s.charAt(i + 2)) else -1
      if (low >= 0) {
        flush(i)
        out(at) = (high * 16 + low).toByte
        at += 1
        i += 3
        from = i
      } else i += 1
    }
    flush(s.length)
    out.take(at)
  }

  // a hex digit's worth, -1 for any other character
  private def digit(c: Char): Int =
    if (c >= '0' && c <= '9') c - '0'
    else if (c >= 'a' && c <= 'f') c - 'a' + 10
    else if (c >= 'A' && c <= 'F') c - 'A' + 10
    else -1
}
