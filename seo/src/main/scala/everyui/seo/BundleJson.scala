package everyui.seo

/** The JSON a bundle's manifest is written in, read with nothing beyond Scala (everyui-seo carries no JSON library):
  * an object as a `Map[String, Any]`, an array as a `Vector[Any]`, a string, a number as a `Double`, a boolean, and
  * `null`. Strict: anything else, or anything after the value, fails with where. Each step reads from an index and
  * answers what it read with the index after it. */
private[seo] object BundleJson {
  def parse(text: String): Any = {
    val (v, end) = value(text, 0)
    if (space(text, end) < text.length) fail(end, "more after the value")
    v
  }

  private def fail(at: Int, what: String): Nothing = throw new IllegalArgumentException(s"bad JSON at $at: $what")

  private def space(text: String, from: Int): Int = {
    var at = from
    while (at < text.length && " \t\r\n".indexOf(text.charAt(at)) >= 0) at += 1
    at
  }

  // past `c`, after any space before it
  private def expect(text: String, from: Int, c: Char): Int = {
    val at = space(text, from)
    if (at >= text.length || text.charAt(at) != c) fail(at, s"expected '$c'")
    at + 1
  }

  private def word(text: String, at: Int, w: String, v: Any): (Any, Int) =
    if (text.startsWith(w, at)) (v, at + w.length) else fail(at, s"expected $w")

  private def value(text: String, from: Int): (Any, Int) = {
    val at = space(text, from)
    if (at >= text.length) fail(at, "expected a value")
    text.charAt(at) match {
      case '{' => obj(text, at)
      case '[' => arr(text, at)
      case '"' => str(text, at)
      case 't' => word(text, at, "true", true)
      case 'f' => word(text, at, "false", false)
      case 'n' => word(text, at, "null", null)
      case c if c == '-' || c.isDigit => num(text, at)
      case c => fail(at, s"unexpected '$c'")
    }
  }

  // after an item: past a comma (true) or past `close` (false)
  private def next(text: String, from: Int, close: Char): (Boolean, Int) = {
    val at = space(text, from)
    if (at < text.length && text.charAt(at) == ',') (true, at + 1) else (false, expect(text, at, close))
  }

  private def obj(text: String, from: Int): (Map[String, Any], Int) = {
    var at = space(text, expect(text, from, '{'))
    val fields = Vector.newBuilder[(String, Any)]
    if (at < text.length && text.charAt(at) == '}') at += 1
    else {
      var more = true
      while (more) {
        val (key, afterKey) = str(text, space(text, at))
        val (v, afterValue) = value(text, expect(text, afterKey, ':'))
        fields += key -> v
        val (again, after) = next(text, afterValue, '}')
        more = again
        at = after
      }
    }
    (fields.result().toMap, at)
  }

  private def arr(text: String, from: Int): (Vector[Any], Int) = {
    var at = space(text, expect(text, from, '['))
    val items = Vector.newBuilder[Any]
    if (at < text.length && text.charAt(at) == ']') at += 1
    else {
      var more = true
      while (more) {
        val (v, afterValue) = value(text, at)
        items += v
        val (again, after) = next(text, afterValue, ']')
        more = again
        at = after
      }
    }
    (items.result(), at)
  }

  private def str(text: String, from: Int): (String, Int) = {
    var at = expect(text, from, '"')
    val b = new StringBuilder
    var done = false
    while (!done) {
      if (at >= text.length) fail(at, "unterminated string")
      val c = text.charAt(at)
      at += 1
      if (c == '"') done = true
      else if (c != '\\') b.append(c)
      else {
        if (at >= text.length) fail(at, "unterminated escape")
        val e = text.charAt(at)
        at += 1
        e match {
          case '"' => b.append('"')
          case '\\' => b.append('\\')
          case '/' => b.append('/')
          case 'b' => b.append('\b')
          case 'f' => b.append('\f')
          case 'n' => b.append('\n')
          case 'r' => b.append('\r')
          case 't' => b.append('\t')
          case 'u' =>
            if (at + 4 > text.length) fail(at, "a short escape")
            b.append(Integer.parseInt(text.substring(at, at + 4), 16).toChar)
            at += 4
          case other => fail(at, s"an unknown escape of '$other'")
        }
      }
    }
    (b.toString, at)
  }

  private def num(text: String, from: Int): (Double, Int) = {
    var at = from
    while (at < text.length && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) at += 1
    val n = try text.substring(from, at).toDouble catch { case _: NumberFormatException => fail(from, "a bad number") }
    (n, at)
  }
}
