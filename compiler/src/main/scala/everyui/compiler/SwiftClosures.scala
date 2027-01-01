package everyui.compiler

/** A pass over the emitted Swift that calls a closure with its arguments themselves, where the emitter, whose model is
  * the Roku's, packs them in a list for each call:
  *
  *   - `func closure7(_ env: V, _ args: V)` takes its first two arguments as they are (`arg0`, `arg1`) and all of them as
  *     a list only for what is after those: `func closure7(_ env: V, _ arg0: V, _ arg1: V, _ args: V)`;
  *   - `RtInvoke(f, rtArr([a, b]))` and `f["fn"](f["env"], rtArr([a, b]))` are `RtCall(f, a, b)`.
  *
  * Nearly all of a program's closures take two or fewer. Swift's runtime says how one is called (`RtCall`, `RtInvoke`,
  * `Fn.Code.closure` in swift/runtime/ScalaRuntime.swift), whichever way it was written. It comes before the names are
  * numbered (SwiftNames), which makes a closure and what it holds one object. */
class SwiftClosures {
  import SwiftClosures.*

  def apply(code: String): String = {
    val out = new StringBuilder(code.length)
    var inside = false
    code.split("\n", -1).foreach {
      case head(name) =>
        inside = true
        out.append(s"func $name(_ env: V, _ arg0: V, _ arg1: V, _ args: V) throws -> V {\n")
      case line =>
        if (line == "}") inside = false
        val own = if (inside) first.replaceAllIn(line, m => "arg" + m.group(1)) else line
        if (own.contains("RtInvoke(") || own.contains("[\"fn\"](")) called(own, 0, own.length, out) else out.append(own)
        out.append('\n')
    }
    out.setLength(out.length - 1)
    out.toString
  }

  /** `s` from `from` to `to`, each call of a closure in it handed its arguments. */
  private def called(s: String, from: Int, to: Int, out: StringBuilder): Unit = {
    var i = from
    while (i < to) {
      val c = s.charAt(i)
      if (c == '"') {
        val end = SwiftText.stringEnd(s, i)
        out.append(s.substring(i, end))
        i = end
      }
      else if (s.startsWith("RtInvoke(", i) && (i == 0 || !SwiftText.word(s.charAt(i - 1)))) {
        val (args, end) = SwiftText.parts(s, i + 9)
        handed(s, args.head, args(1), out)
        i = end + 1
      }
      else if (s.startsWith("[\"fn\"](", i)) {
        // the closure is what was just written, a name or an index of one: called by it, it is given it as `env` too
        val (args, end) = SwiftText.parts(s, i + 7)
        val fn = s.substring(args.head._1, args.head._2).trim.stripSuffix("[\"env\"]")
        if (args.size == 2 && fn.length < args.head._2 - args.head._1 && out.endsWith(fn)) {
          out.setLength(out.length - fn.length)
          val at = args.head._1 + s.substring(args.head._1, args.head._2).indexOf(fn)
          handed(s, at -> (at + fn.length), args(1), out)
          i = end + 1
        }
        else {
          out.append(c)
          i += 1
        }
      }
      else {
        out.append(c)
        i += 1
      }
    }
  }

  private def handed(s: String, fn: (Int, Int), args: (Int, Int), out: StringBuilder): Unit = {
    val start = args._1 + s.substring(args._1, args._2).takeWhile(_ == ' ').length
    // (the list is whole where the bracket that closes it is the argument's last)
    val each = if (!s.startsWith("rtArr([", start)) None else {
      val (parts, end) = SwiftText.parts(s, start + 7)
      if (end + 2 == args._2 && parts.size <= 2) Some(parts) else None
    }
    out.append(if (each.isEmpty) "RtInvoke(" else "RtCall(")
    called(s, fn._1, fn._2, out)
    each.getOrElse(List(args)).foreach { (a, b) =>
      out.append(", ")
      called(s, a + s.substring(a, b).takeWhile(_ == ' ').length, b, out)
    }
    out.append(')')
  }
}

object SwiftClosures {
  private val head = """^func (closure\d+)\(_ env: V, _ args: V\) throws -> V \{$""".r
  private val first = """\bargs\[([01])\]""".r
}
