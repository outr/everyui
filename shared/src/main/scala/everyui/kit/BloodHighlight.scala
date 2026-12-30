package everyui.kit

import everyui.text.TextRun

/** Blood's code (github.com/anomalyco/blood, `.blood`) coloured as its own grammar reads it, where the common lexer
  * would not do: a string holds code (`"$name"`, `"${user.name}"`; `$$` is a dollar), a raw one (`r#"…"#`) and a block
  * one (`"""` alone on its line) end as Blood's do, a comment is `//` or `///` only, and a word is a keyword by where it
  * stands (`fork { … }`, but a variable `fork`; a field `x.type`; `r#fn`). The colours are `Highlight`'s.
  *
  * It reads the text once, left to right, so a snippet still being written colours as well as it can: a string left
  * open ends with its line. */
private[kit] class BloodHighlight(code: String) {
  private val keyword = Highlight.keywordColour
  private val string = Highlight.stringColour
  private val comment = Highlight.commentColour
  private val number = Highlight.numberColour
  private val kind = Highlight.typeColour

  private var out: List[TextRun] = Nil
  // how far the runs reach
  private var done = 0

  /** The code as runs: every character of it, in order. */
  def runs: List[TextRun] = {
    out = Nil
    done = 0
    val start = if (code.startsWith("#!")) lineEnd(0) else 0
    colour(0, start, comment)
    read(start, false, false)
    if (done < code.length) out = TextRun(code.substring(done)) :: out
    out.reverse
  }

  // `from` to `to` in a colour, and what was passed over before it plain. One of the colour of the run before, with only
  // spaces and line breaks between, joins it
  private def colour(from: Int, to: Int, value: String): Unit = if (to > from) {
    val between = code.substring(done, from)
    val text = code.substring(from, to)
    if (out.nonEmpty && out.head.color == value && between.trim.isEmpty)
      out = out.head.copy(text = out.head.text + between + text) :: out.tail
    else {
      if (between.nonEmpty) out = TextRun(between) :: out
      out = TextRun(text, color = value) :: out
    }
    done = to
  }

  /** Code from `from`: to its end, or (`inside` a string's `${`) to the `}` that closes it, or the line's end where the
    * string is one of a line (`line`). Where it stopped. */
  private def read(from: Int, inside: Boolean, line: Boolean): Int = {
    var k = from
    var stop = -1
    var braces = 0
    // how many ( and [ are open, and how many were where a condition being read began (-1 for none): in `if all { … }`
    // `all` is a name, and `{` begins the body
    var open = 0
    var head = -1
    while (stop < 0 && k < code.length) {
      val c = at(k)
      if (c == '\n' && line) stop = k
      else if (c == '/' && at(k + 1) == '/') {
        val end = lineEnd(k)
        colour(k, end, comment)
        k = end
      }
      else if (c == '"') k = quoted(k, k, true)
      else if (c == '\'') {
        val end = characterEnd(k)
        colour(k, end, string)
        k = math.max(end, k + 1)
      }
      else if (c == '@') {
        val end = attributeEnd(k)
        colour(k, end, keyword)
        k = math.max(end, k + 1)
      }
      else if (c == '$' && at(k + 1) == '{') k = embedded(k, line)
      else if (c == '$') k = wordEnd(k + 1)
      else if (digit(c)) {
        val end = numberEnd(k)
        colour(k, end, number)
        k = end
      }
      else if (letter(c)) {
        val end = wordEnd(k)
        val word = code.substring(k, end)
        val field = k > 0 && at(k - 1) == '.' && !(k > 1 && at(k - 2) == '.')
        val hashes = if (word == "r") hashesEnd(end) else end
        if (word == "r" && at(hashes) == '"') {
          val close = "\"" + code.substring(end, hashes)
          val found = code.indexOf(close, hashes + 1)
          val last = if (found < 0) code.length else found + close.length
          colour(k, last, string)
          k = last
        }
        // `r#fn`: a name that would be a keyword
        else if (word == "r" && hashes == end + 1 && letter(at(hashes))) k = wordEnd(hashes)
        else if ((word == "b" || word == "c") && at(end) == '"' && !code.startsWith("\"\"\"", end)) k = quoted(k, end, false)
        else {
          if (c >= 'A' && c <= 'Z' && word != "Self") colour(k, end, kind)
          else if (!field) {
            if (BloodHighlight.words.contains(word)) {
              colour(k, end, keyword)
              if (BloodHighlight.heads.contains(word)) head = open
            }
            else if (head != open && concurrent(word, end)) colour(k, end, keyword)
            else if (BloodHighlight.scalars.contains(word) || ((word == "simd" || word == "buf") && at(past(end)) == '<'))
              colour(k, end, kind)
          }
          k = end
        }
      }
      else {
        if (c == '{') {
          braces += 1
          head = -1
        }
        else if (c == '}') {
          if (inside && braces == 0) stop = k
          braces -= 1
          head = -1
        }
        else if (c == '(' || c == '[') open += 1
        else if (c == ')' || c == ']') {
          open -= 1
          if (head > open) head = -1
        }
        else if (c == ';' || (c == '=' && at(k + 1) != '=' && !(k > 0 && "=!<>+-*/%&|^.".indexOf(at(k - 1).toString) >= 0)))
          head = -1
        k += 1
      }
    }
    if (stop < 0) code.length else stop
  }

  /** The string whose quote is at `quote`, from `from` (its `b` or `c`): coloured but for the code in it (`holes`), and
    * where it ends. */
  private def quoted(from: Int, quote: Int, holes: Boolean): Int = {
    val block = code.startsWith("\"\"\"", quote) && blankTo(quote + 3, lineEnd(quote))
    var start = from
    var k = quote + (if (block) 3 else 1)
    var end = -1
    while (end < 0 && k < code.length) {
      val c = at(k)
      if (block && at(k - 1) == '\n' && closes(k)) end = code.indexOf("\"\"\"", k) + 3
      else if (!block && c == '"') end = k + 1
      else if (!block && c == '\n') end = k
      else if (c == '\\' && at(k + 1) != '\n') k += 2
      else if (holes && c == '$' && at(k + 1) == '$') k += 2
      else if (holes && c == '$' && (at(k + 1) == '{' || letter(at(k + 1)))) {
        colour(start, k, string)
        k = if (at(k + 1) == '{') embedded(k, !block) else wordEnd(k + 1)
        start = k
      }
      else k += 1
    }
    if (end < 0) end = code.length
    colour(start, end, string)
    end
  }

  // the code of the `${` at `from`, and where it ends, its `}` with it
  private def embedded(from: Int, line: Boolean): Int = {
    val end = read(from + 2, true, line)
    if (at(end) == '}') end + 1 else end
  }

  // `fork { … }` and its kin, words of their own only so
  private def concurrent(word: String, end: Int): Boolean = {
    val next = past(end)
    if (word == "fork" || word == "all" || word == "race" || word == "race_ok") at(next) == '{'
    else if (word == "with_timeout") at(next) == '('
    else word == "scope" && (at(next) == '{' || (at(next) == '(' && code.startsWith("max_concurrency", past(next + 1))))
  }

  // the character at an index, a NUL past the end
  private def at(k: Int): Char = if (k >= 0 && k < code.length) code.charAt(k) else '\u0000'
  private def digit(c: Char): Boolean = c >= '0' && c <= '9'
  private def letter(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_'

  private def lineEnd(from: Int): Int = {
    val nl = code.indexOf("\n", from)
    if (nl < 0) code.length else nl
  }

  private def wordEnd(from: Int): Int = {
    var k = from
    while (letter(at(k)) || digit(at(k))) k += 1
    k
  }

  private def hashesEnd(from: Int): Int = {
    var k = from
    while (at(k) == '#') k += 1
    k
  }

  // the first character from `from` that is no space or line break
  private def past(from: Int): Int = {
    var k = from
    while (at(k) == ' ' || at(k) == '\t' || at(k) == '\n' || at(k) == '\r') k += 1
    k
  }

  private def blankTo(from: Int, to: Int): Boolean = from <= to && past(from) >= to

  // whether a block string's closing quotes begin the line at `from`
  private def closes(from: Int): Boolean = {
    var k = from
    while (at(k) == ' ' || at(k) == '\t') k += 1
    code.startsWith("\"\"\"", k) && at(k + 3) != '"'
  }

  // where the character literal at `from` ends; `from` where it is none
  private def characterEnd(from: Int): Int = {
    val close = if (at(from + 1) == '\\') code.indexOf("'", from + 3) else from + 2
    if (at(from + 1) != '\'' && close > 0 && close <= lineEnd(from) && at(close) == '\'') close + 1 else from
  }

  // where the attribute at `from` ends (`@derive`, `@#name`, `@std.test`); `from` where it is none
  private def attributeEnd(from: Int): Int = {
    val name = if (at(from + 1) == '#') from + 2 else from + 1
    if (!letter(at(name))) from
    else {
      var k = wordEnd(name)
      while (at(k) == '.' && letter(at(k + 1))) k = wordEnd(k + 1)
      k
    }
  }

  // where the number at `from` ends: `0..n` and `1.to_u64()` end before the dot
  private def numberEnd(from: Int): Int = {
    val radix = at(from) == '0' && "xXoObB".indexOf(at(from + 1).toString) >= 0
    var k = from
    while (digit(at(k)) || at(k) == '_') k += 1
    if (!radix) {
      if (at(k) == '.' && digit(at(k + 1))) {
        k += 1
        while (digit(at(k)) || at(k) == '_') k += 1
      }
      if ((at(k) == 'e' || at(k) == 'E') && (digit(at(k + 1)) || ((at(k + 1) == '-' || at(k + 1) == '+') && digit(at(k + 2))))) k += 2
    }
    wordEnd(k)
  }
}

private[kit] object BloodHighlight {
  private val words: Set[String] = Set("fn", "struct", "enum", "trait", "impl", "service", "layer", "bundle", "type",
    "test", "prop", "namespace", "pub", "priv", "mut", "move", "view", "linear", "shareable", "extern", "default", "dyn",
    "if", "else", "match", "loop", "while", "for", "in", "continue", "return", "break", "try", "catch", "defer",
    "errdefer", "provide", "let", "const", "requires", "ensures", "needs", "fails", "where", "from", "is", "assert",
    "fail", "quote", "true", "false", "self", "Self")
  // what is followed by a condition, ended by its body
  private val heads: Set[String] = Set("if", "while", "match", "for", "requires", "ensures")
  private val scalars: Set[String] = Set("bool", "str", "u8", "u16", "u32", "u64", "i8", "i16", "i32", "i64", "f16",
    "f32", "f64")
}
