package everyui.passkey

/** base64url as WebAuthn's JSON writes bytes (RFC 4648's URL alphabet, `-` and `_` in place of `+` and `/`, and no `=`
  * padding), for the PRF's salts and results (`PasskeyPrf`). Read leniently: the standard alphabet and padding are
  * taken too, as some platforms write them. By hand, as java.util.Base64 is Android 8's. */
object PasskeyBase64Url {
  private val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

  /** `bytes` as base64url, unpadded. */
  def encode(bytes: Array[Byte]): String = {
    val out = new Array[Char]((bytes.length * 4 + 2) / 3)
    var i = 0
    var o = 0
    while (i < bytes.length) {
      val left = bytes.length - i
      val b = ((bytes(i) & 0xff) << 16) | ((if (left > 1) bytes(i + 1) & 0xff else 0) << 8) |
        (if (left > 2) bytes(i + 2) & 0xff else 0)
      out(o) = letters.charAt((b >> 18) & 63)
      out(o + 1) = letters.charAt((b >> 12) & 63)
      if (left > 1) out(o + 2) = letters.charAt((b >> 6) & 63)
      if (left > 2) out(o + 3) = letters.charAt(b & 63)
      o += math.min(left, 3) + 1
      i += 3
    }
    new String(out)
  }

  /** The bytes `text` writes (base64url or base64, padded or not); None where it is neither. */
  def decode(text: String): Option[Array[Byte]] = {
    var end = text.length
    while (end > 0 && text.charAt(end - 1) == '=') end -= 1
    if (end % 4 == 1) None
    else {
      val out = new Array[Byte](end * 3 / 4)
      var bits = 0
      var held = 0
      var o = 0
      var i = 0
      var ok = true
      while (ok && i < end) {
        val v = value(text.charAt(i))
        if (v < 0) ok = false
        else {
          bits = ((bits << 6) | v) & 0xffff
          held += 6
          if (held >= 8) {
            held -= 8
            out(o) = ((bits >> held) & 0xff).toByte
            o += 1
          }
        }
        i += 1
      }
      if (ok) Some(out) else None
    }
  }

  private def value(c: Char): Int =
    if (c >= 'A' && c <= 'Z') c - 'A'
    else if (c >= 'a' && c <= 'z') c - 'a' + 26
    else if (c >= '0' && c <= '9') c - '0' + 52
    else if (c == '-' || c == '+') 62
    else if (c == '_' || c == '/') 63
    else -1
}
