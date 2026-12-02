package everyui.qt

/** A `file:` URI read as the path it names: `file:/a/b`, as Java's `File.toURI` writes one, `file:///a/b`, and
  * `file://localhost/a/b` are all `/a/b`, its escapes (`%20`) undone as UTF-8. What the layer, which reads a picture's
  * file by its path, is given for a picture's `file:` address (`Host.file`). */
object FileUri {
  /** The path `uri` names, where it is a `file:` URI; else `uri` as it is. */
  def path(uri: String): String =
    if (!uri.regionMatches(true, 0, "file:", 0, 5)) uri
    else {
      var rest = uri.substring(5)
      if (rest.startsWith("//")) {
        // an authority (none, or `localhost`) up to the path
        val slash = rest.indexOf('/', 2)
        rest = if (slash < 0) "/" else rest.substring(slash)
      }
      // (EveryUI's own `file://` addresses are its paths as they are, unescaped: one naming a file so is that file)
      if (new java.io.File(rest).exists) rest
      else {
        var end = 0
        while (end < rest.length && rest.charAt(end) != '?' && rest.charAt(end) != '#') end += 1
        decoded(rest.substring(0, end))
      }
    }

  // `%XX` escapes undone, the bytes a run of them makes read as UTF-8; anything else as it is
  private def decoded(s: String): String =
    if (s.indexOf('%') < 0) s
    else {
      val out = new java.lang.StringBuilder(s.length)
      val bytes = new java.io.ByteArrayOutputStream()
      var k = 0
      while (k < s.length) {
        val hi = if (s.charAt(k) == '%' && k + 2 < s.length) Character.digit(s.charAt(k + 1), 16) else -1
        val lo = if (hi >= 0) Character.digit(s.charAt(k + 2), 16) else -1
        if (hi >= 0 && lo >= 0) {
          bytes.write(hi * 16 + lo)
          k += 3
        } else {
          if (bytes.size > 0) {
            out.append(new String(bytes.toByteArray, "UTF-8"))
            bytes.reset()
          }
          out.append(s.charAt(k))
          k += 1
        }
      }
      if (bytes.size > 0) out.append(new String(bytes.toByteArray, "UTF-8"))
      out.toString
    }
}
