package everyui.regex

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/** A regular expression written in a Scala source: the string literal a regex call is given (`"...".r`, `new
  * Regex(...)`, `Pattern.compile(...)`, `String`'s `matches`, `replaceAll`, `replaceFirst` and `split`), at `line` of
  * `file`, as the regex engine reads it (a plain literal's escapes resolved). `whole` where the literal is the whole
  * pattern; a piece of one where it is concatenated with more or interpolated (`"(?i)" + query`, `s"$a+"`). */
case class RegexLiteral(file: String, line: Int, pattern: String, whole: Boolean) {
  override def toString: String = file + ":" + line + ": " + pattern
}

object RegexLiteral {
  /** What Scala Native's regex (`java.util.regex` over its port of RE2) refuses or reads otherwise than the JVM, in
    * `pattern` (or a piece of one): each by name, empty where there is none. Look-ahead and look-behind, atomic
    * groups, backreferences, possessive quantifiers, `\G \R \X`, and the flags beyond `i m s d U` (each refused as the
    * pattern is compiled), and a class intersection
    * (`[a-z&&[^q]]`), which Native reads as characters. */
  def unsupported(pattern: String): List[String] = {
    val found = List.newBuilder[String]
    var i = 0
    var depth = 0   // inside a character class (and how deep: Java's nested classes)
    val n = pattern.length
    def at(k: Int): Char = if (k < n) pattern.charAt(k) else '\u0000'
    def quantifierEnds(k: Int): Boolean = {
      // `k` is a quantifier's last character: `*`, `+` or `?` that does not open a group, or a `{n}` / `{n,m}`'s `}`
      val c = at(k)
      if (c == '*' || c == '+') true
      else if (c == '?') k > 0 && at(k - 1) != '('
      else if (c == '}') {
        val open = pattern.lastIndexOf('{', k)
        open >= 0 && pattern.substring(open + 1, k).matches("[0-9]+(,[0-9]*)?")
      } else false
    }
    while (i < n) {
      val c = at(i)
      if (c == '\\') {
        val e = at(i + 1)
        if (e == 'Q') {
          // \Q...\E: literal
          val end = pattern.indexOf("\\E", i + 2)
          i = if (end < 0) n else end + 2
        } else {
          if (e >= '1' && e <= '9' && depth == 0) found += "a backreference (\\" + e + ")"
          else if (e == 'k' && at(i + 2) == '<') found += "a named backreference (\\k<name>)"
          else if ("GRX".indexOf(e) >= 0) found += "\\" + e
          i += 2
        }
      } else if (depth > 0) {
        if (c == '[') depth += 1
        else if (c == ']') depth -= 1
        else if (c == '&' && at(i + 1) == '&') found += "a class intersection (&&)"
        i += 1
      } else if (c == '[') {
        depth = 1
        i += 1
        if (at(i) == '^') i += 1
        if (at(i) == ']') i += 1   // a `]` first in a class is itself
      } else if (c == '(' && at(i + 1) == '?') {
        val rest = pattern.substring(i)
        if (rest.startsWith("(?=")) found += "a look-ahead (?=...)"
        else if (rest.startsWith("(?!")) found += "a negative look-ahead (?!...)"
        else if (rest.startsWith("(?<=")) found += "a look-behind (?<=...)"
        else if (rest.startsWith("(?<!")) found += "a negative look-behind (?<!...)"
        else if (rest.startsWith("(?>")) found += "an atomic group (?>...)"
        else if (!rest.startsWith("(?<") && !rest.startsWith("(?P<") && !rest.startsWith("(?:")) {
          // inline flags: (?i) (?-i) (?i:...)
          val flags = rest.drop(2).takeWhile(f => f != ')' && f != ':')
          flags.filterNot(f => "imsdU-".indexOf(f) >= 0).distinct.foreach(f => found += "the flag " + f)
        }
        i += 2
      } else if (c == '+' && i > 0 && quantifierEnds(i - 1) && !(i > 1 && at(i - 2) == '\\')) {
        found += "a possessive quantifier (" + pattern.substring(math.max(0, i - 1), i + 1) + ")"
        i += 1
      } else i += 1
    }
    found.result().distinct
  }

  /** Every regular expression written in the Scala sources under `roots` (directories or files). */
  def in(roots: Seq[File], base: File): List[RegexLiteral] =
    roots.flatMap(scala).distinct.sortBy(_.getPath).flatMap { f =>
      val name = base.toPath.relativize(f.toPath).toString.replace('\\', '/')
      in(name, new String(Files.readAllBytes(f.toPath), StandardCharsets.UTF_8))
    }.toList

  private def scala(f: File): Seq[File] =
    if (f.isDirectory) Option(f.listFiles()).toSeq.flatten.sortBy(_.getName).flatMap(scala)
    else if (f.getName.endsWith(".scala")) Seq(f) else Nil

  /** A literal in a source: from `start` to `end` (its quotes included), its text, whether it is interpolated. */
  private case class Lit(start: Int, end: Int, text: String, interpolated: Boolean, plain: Boolean)

  /** The regular expressions in `source`, the text of the file `name`. */
  def in(name: String, source: String): List[RegexLiteral] = {
    val (literals, masked) = lex(source)
    def lineOf(at: Int): Int = source.substring(0, at).count(_ == '\n') + 1
    def pattern(l: Lit): String = if (l.plain) unescape(l.text) else l.text
    def found(l: Lit, whole: Boolean): RegexLiteral =
      RegexLiteral(name, lineOf(l.start), pattern(l), whole && !l.interpolated)
    def skipSpace(k: Int): Int = {
      var j = k
      while (j < masked.length && masked.charAt(j).isWhitespace) j += 1
      j
    }
    def back(k: Int): Int = {
      var j = k
      while (j >= 0 && masked.charAt(j).isWhitespace) j -= 1
      j
    }
    // the parenthesis matching the one at `open`, or the end
    def closing(open: Int): Int = {
      var d = 0
      var j = open
      while (j < masked.length) {
        val c = masked.charAt(j)
        if (c == '(') d += 1
        else if (c == ')') {
          d -= 1
          if (d == 0) return j
        }
        j += 1
      }
      masked.length
    }
    def opening(close: Int): Int = {
      var d = 0
      var j = close
      while (j >= 0) {
        val c = masked.charAt(j)
        if (c == ')') d += 1
        else if (c == '(') {
          d -= 1
          if (d == 0) return j
        }
        j -= 1
      }
      0
    }
    // the first argument of the call whose parenthesis opens at `open`
    def firstArgument(open: Int): (Int, Int) = {
      val close = closing(open)
      var d = 0
      var j = open + 1
      while (j < close) {
        val c = masked.charAt(j)
        if (c == '(' || c == '[' || c == '{') d += 1
        else if (c == ')' || c == ']' || c == '}') d -= 1
        else if (c == ',' && d == 0) return (open + 1, j)
        j += 1
      }
      (open + 1, close)
    }
    def within(from: Int, to: Int): List[Lit] = literals.filter(l => l.start >= from && l.end <= to)
    def span(from: Int, to: Int): List[RegexLiteral] = {
      val ls = within(from, to)
      val whole = ls.length == 1 && masked.substring(from, to).trim == masked.substring(ls.head.start, ls.head.end).trim
      ls.map(l => found(l, whole))
    }
    val out = List.newBuilder[RegexLiteral]
    // `"...".r` and `(...).r`, found by a scan: this runs on Scala Native too, whose regex has no look-ahead
    var dot = masked.indexOf(".r")
    while (dot >= 0) {
      val next = if (dot + 2 < masked.length) masked.charAt(dot + 2) else ' '
      val before = back(dot - 1)
      if (!(next.isLetterOrDigit || next == '_') && before >= 0) literals.find(_.end == before + 1) match {
        case Some(l) => out += found(l, whole = true)
        case None if masked.charAt(before) == ')' =>
          out ++= span(opening(before), before + 1).map(_.copy(whole = false))
        case None => ()
      }
      dot = masked.indexOf(".r", dot + 2)
    }
    // the calls that take a pattern first
    val calls = ("(?:\\bRegex|\\bPattern\\.compile|\\bPattern\\.matches|\\.matches|\\.replaceAll|\\.replaceFirst" +
      "|\\.split)\\s*\\(").r
    calls.findAllMatchIn(masked).foreach { m =>
      val (from, to) = firstArgument(m.end - 1)
      out ++= span(from, to)
    }
    out.result().distinct.sortBy(_.line)
  }

  /** A plain literal's escapes resolved, as the compiler resolves them. */
  private def unescape(s: String): String = {
    val b = new StringBuilder
    var i = 0
    while (i < s.length) {
      val c = s.charAt(i)
      if (c == '\\' && i + 1 < s.length) {
        s.charAt(i + 1) match {
          case 'n' => b += '\n'
          case 't' => b += '\t'
          case 'r' => b += '\r'
          case 'b' => b += '\b'
          case 'f' => b += '\f'
          case 'u' if i + 6 <= s.length && s.substring(i + 2, i + 6).forall(h => Character.digit(h, 16) >= 0) =>
            b += Integer.parseInt(s.substring(i + 2, i + 6), 16).toChar
            i += 4
          case o => b += o
        }
        i += 2
      } else {
        b += c
        i += 1
      }
    }
    b.toString
  }

  /** The source's string literals, and the source with every literal's insides and every comment blanked (so that
    * nothing in them is read as code). */
  private def lex(src: String): (List[Lit], String) = {
    val masked = new StringBuilder(src)
    val lits = List.newBuilder[Lit]
    val n = src.length
    var i = 0
    def blank(from: Int, to: Int): Unit = {
      var k = from
      while (k < to) {
        if (masked.charAt(k) != '\n') masked.setCharAt(k, ' ')
        k += 1
      }
    }
    while (i < n) {
      val c = src.charAt(i)
      if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
        val end = src.indexOf('\n', i)
        val to = if (end < 0) n else end
        blank(i, to)
        i = to
      } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
        var d = 1
        var j = i + 2
        while (j < n && d > 0) {
          if (src.startsWith("/*", j)) { d += 1; j += 2 }
          else if (src.startsWith("*/", j)) { d -= 1; j += 2 }
          else j += 1
        }
        blank(i, j)
        i = j
      } else if (c == '\'') {
        // a character literal ('"', '\'', 'A'), or a quote of another kind (a symbol, a type lambda's)
        if (i + 2 < n && src.charAt(i + 1) != '\\' && src.charAt(i + 2) == '\'') i += 3
        else if (i + 1 < n && src.charAt(i + 1) == '\\') {
          val end = src.indexOf('\'', i + 3)
          i = if (end < 0) n else end + 1
        } else i += 1
      } else if (c == '"') {
        // its interpolator, if one is written against it
        var p = i - 1
        while (p >= 0 && (src.charAt(p).isLetterOrDigit || src.charAt(p) == '_')) p -= 1
        val prefix = src.substring(p + 1, i)
        val interpolated = prefix.nonEmpty
        val processed = !interpolated || prefix == "s" || prefix == "f"
        if (src.startsWith("\"\"\"", i)) {
          var j = i + 3
          var end = -1
          while (j < n && end < 0) {
            if (src.startsWith("\"\"\"", j)) {
              var q = j
              while (q < n && src.charAt(q) == '"') q += 1
              end = q   // the last three quotes of a run close it
            } else if (interpolated && src.charAt(j) == '$' && j + 1 < n && src.charAt(j + 1) == '{') {
              j = braces(src, j + 1)
            } else j += 1
          }
          val to = if (end < 0) n else end
          val text = src.substring(i + 3, math.max(i + 3, to - 3))
          lits += Lit(p + 1, to, text, interpolated && hasHoles(text), plain = false)
          blank(i, to)
          i = to
        } else {
          var j = i + 1
          while (j < n && src.charAt(j) != '"' && src.charAt(j) != '\n') {
            if (src.charAt(j) == '\\' && processed) j += 2
            else if (interpolated && src.charAt(j) == '$' && j + 1 < n && src.charAt(j + 1) == '{')
              j = braces(src, j + 1)
            else j += 1
          }
          val to = math.min(n, j + 1)
          val text = src.substring(i + 1, math.max(i + 1, j))
          lits += Lit(p + 1, to, text, interpolated && hasHoles(text), plain = processed)
          blank(i, to)
          i = to
        }
      } else i += 1
    }
    // a literal's own place blanked keeps its quotes out of the code: mark where each was
    val list = lits.result()
    list.foreach(l => if (l.end - 1 < masked.length) masked.setCharAt(l.end - 1, '"'))
    (list, masked.toString)
  }

  private def hasHoles(text: String): Boolean = text.replace("$$", "").contains('$')

  private def braces(src: String, open: Int): Int = {
    var d = 0
    var j = open
    while (j < src.length) {
      if (src.charAt(j) == '{') d += 1
      else if (src.charAt(j) == '}') {
        d -= 1
        if (d == 0) return j + 1
      }
      j += 1
    }
    src.length
  }
}
