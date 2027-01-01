package everyui.compiler

import scala.collection.mutable
import scala.util.control.NoStackTrace

/** A pass over the emitted Swift that keeps numbers and truths as Swift's own inside a function: a local that is only
  * ever given whole numbers is an `Int`, a condition a `Bool`, and `V`, the one type of everything, is what they are
  * made as they leave it (a field, a list, another function's argument).
  *
  * What a function's parameters and result are in Scala, the emitter says at the end of its first line (`//: n=I >B`,
  * [[SwiftNumbers.Kind]]); the rest is worked out from what each local is given. Nothing is changed that cannot be read
  * for certain: a line of a form not known here is left as it is, and each local in it stays a `V`. */
class SwiftNumbers {
  import SwiftNumbers.*

  def apply(code: String): String = {
    val lines = code.split("\n", -1)
    val results = lines.iterator.collect { case head(_, name, result(k)) => name -> Kind.valueOf(k) }.toMap
    val out = new StringBuilder
    var i = 0
    while (i < lines.length) {
      lines(i) match {
        case head(line, _, notes) =>
          val end = lines.indexWhere(_ == "}", i)
          val kinds = noted.findAllMatchIn(notes).map(m => m.group(1) -> Kind.valueOf(m.group(2))).toMap
          out.append(line).append('\n')
          new Body(lines.slice(i + 1, end).toList, kinds, results).written.foreach(l => out.append(l).append('\n'))
          i = end
        case l =>
          out.append(l)
          if (i < lines.length - 1) out.append('\n')
          i += 1
      }
    }
    out.toString
  }

  /** One function's body: its lines read, its locals' kinds worked out, and written again. */
  private class Body(lines: List[String], params: Map[String, Kind], results: Map[String, Kind]) {
    private val read = lines.map(line)
    private val locals: Set[String] = lines.collect { case declared(_, n) => n }.toSet
    /** What each number or truth of the function's is kept as; one that is not here is a `V`. */
    private var kinds: Map[String, Kind] = Map.empty
    /** Those read as what they are: one never so is better left the `V` it came as. */
    private val used = mutable.Set[String]()

    def written: List[String] = {
      val raw = read.collect { case Line.Other(text) => text }.filterNot(declared.matches).flatMap(words.findAllIn(_)).toSet
      var fixed: Set[String] = raw
      var result = List.empty[String]
      var settled = false
      while (!settled) {
        settle(fixed)
        used.clear()
        result = read.map(write)
        val idle = kinds.keySet -- used
        settled = idle.isEmpty
        fixed ++= idle
      }
      params.toList.sortBy(_._1).collect { case (n, k) if kinds.contains(n) => s"  let $n: ${k.swift} = ${k.of(n)}" } ++ result
    }

    /** The kinds of the locals, none of `fixed`: one is a number or a truth where all it is given is of that one kind,
      * and what it is given in terms of itself (`n = n + 1`) is too, were it so. */
    private def settle(fixed: Set[String]): Unit = {
      kinds = params.filterNot((n, _) => fixed(n))
      val given_ = mutable.Map[String, List[Node]]().withDefaultValue(Nil)
      def gather(l: Line): Unit = l match {
        case Line.Assign(_, Node.Id(n), e) if locals(n) => given_(n) = untried(e) :: given_(n)
        case Line.If(_, _, _, _, Some(then_)) => gather(then_)
        case _ => ()
      }
      read.foreach(gather)
      var open = (locals -- fixed).filter(given_.contains)
      var changed = true
      while (changed) {
        changed = false
        open.foreach { n =>
          val was = kinds
          given_(n).filterNot(mentions(_, n)).map(kind).distinct match {
            case List(Some(k)) =>
              kinds = kinds.updated(n, k)
              if (given_(n).forall(kind(_).contains(k))) {
                open -= n
                changed = true
              }
              else kinds = was
            case _ => ()
          }
        }
      }
    }
    private def mentions(e: Node, n: String): Boolean = e match {
      case Node.Id(m) => m == n
      case _ => e.parts.exists(mentions(_, n))
    }

    // ── kinds ──

    private def number(k: Option[Kind]): Boolean = k.exists(_ != Kind.B)
    /** What an expression is, where it is a number or a truth for certain. */
    private def kind(e: Node): Option[Kind] = e match {
      case Node.Id(n) => kinds.get(n)
      case Node.Paren(a) => kind(a)
      case Node.Boxed(k, _) => Some(k)
      case Node.Unary("!", _) => Some(Kind.B)
      case Node.Unary(_, a) => kind(a).filter(_ != Kind.B)
      case Node.Binary(op, _, _) if truths(op) => Some(Kind.B)
      case Node.Binary("%", a, b) => (kind(a), kind(b)) match {
        case (Some(Kind.I), Some(Kind.I)) => Some(Kind.I)
        case _ => None
      }
      case Node.Binary(_, a, b) => (kind(a), kind(b)) match {
        case (Some(Kind.I), Some(Kind.I)) => Some(Kind.I)
        case (x, y) if number(x) && number(y) => Some(Kind.D)
        case _ => None
      }
      case Node.Call(f, args) => f match {
        case "_quot" | "_rem" | "_band" | "_bor" | "_xor" if args.forall(kind(_).contains(Kind.I)) => Some(Kind.I)
        case "_div" if args.forall(a => number(kind(a))) => Some(Kind.D)
        case "_iif" if args.size == 3 && kind(args(1)).isDefined && kind(args(1)) == kind(args(2)) => kind(args(1))
        case "_iif" => None
        case _ => answers.get(f).orElse(results.get(f))
      }
      case _ => None
    }
    /** Whether Swift works it out as its own, rather than a function giving it as a `V`. */
    private def own(e: Node): Boolean = e match {
      case Node.Id(n) => kinds.contains(n)
      case Node.Paren(a) => own(a)
      case Node.Boxed(_, _) => true
      case Node.Unary("!", _) => true
      case Node.Unary(_, _) | Node.Binary(_, _, _) => kind(e).isDefined
      case Node.Call("_eq", _) => true
      case Node.Call("_quot" | "_rem", List(_, by)) => kind(e).isDefined && divides(by)
      case Node.Call("_div" | "_iif" | "_band" | "_bor" | "_xor", _) => kind(e).isDefined
      case _ => false
    }
    /** A divisor written down that needs no look: neither 0 nor -1 (the least whole number has no negative). */
    private def divides(e: Node): Boolean = e match {
      case Node.Paren(a) => divides(a)
      case Node.Boxed(Kind.I, Node.Text(t)) => t.forall(_.isDigit) && t.exists(_ != '0')
      case _ => false
    }

    // ── writing ──

    private def v(e: Node): String =
      if (own(e)) e match {
        case Node.Id(n) => s"${kinds(n).box}($n)"   // (not a use of it as what it is)
        case Node.Boxed(k, a) => s"${k.box}(${plain(a)})"
        case Node.Paren(a) => v(a)
        case _ => s"${kind(e).get.box}(${bare(native(e))})"
      }
      else plain(e)

    /** `e` as Swift's own `k`. */
    private def as(e: Node, k: Kind): String = if (k == Kind.B && truth(e).isDefined) truth(e).get else kind(e) match {
      case Some(`k`) if own(e) => native(e)
      case Some(Kind.I) if own(e) && k == Kind.D => s"Double(${bare(native(e))})"
      case _ => k.of(plain(e))
    }

    /** `true` or `false` written out, which a test that always answers alike is: Swift's own, and no `V` to ask. */
    private def truth(e: Node): Option[String] = e match {
      case Node.Paren(a) => truth(a)
      case Node.Text(t @ ("true" | "false")) => Some(t)
      case _ => None
    }
    /** Not `test`, a Bool as it is written: one that begins with a `!` is without it, as Swift takes no two together. What
      * follows a `!` is always one thing (a name, a call, or what stands in brackets). */
    private def negated(test: String): String = if (test.startsWith("!")) test.substring(1) else "!" + test

    private def native(e: Node): String = e match {
      case Node.Id(n) =>
        used += n
        n
      case Node.Paren(a) => native(a)
      case Node.Boxed(_, a) =>
        val t = plain(a)
        if (t.startsWith("-")) s"($t)" else t
      case Node.Unary("!", a) => negated(as(a, Kind.B))
      case Node.Unary(_, a) =>
        val k = kind(a).get
        s"(${if (k == Kind.I) "0 &- " else "-"}${as(a, k)})"
      case Node.Binary("&&" | "||", a, b) => s"(${as(a, Kind.B)} ${e.asInstanceOf[Node.Binary].op} ${as(b, Kind.B)})"
      case Node.Binary(op, a, b) if truths(op) => compared(op, a, b)
      case Node.Binary(op, a, b) =>
        val k = kind(e).get
        s"(${as(a, k)} ${if (k == Kind.I) wrapping.getOrElse(op, op) else op} ${as(b, k)})"
      case Node.Call("_eq", List(a, b)) => (kind(a), kind(b)) match {
        case (Some(_), Some(_)) => compared("==", a, b)
        case _ => s"rtEq(${v(a)}, ${v(b)})"
      }
      case Node.Call("_iif", List(c, a, b)) => s"(${as(c, Kind.B)} ? ${as(a, kind(e).get)} : ${as(b, kind(e).get)})"
      case Node.Call(f, List(a, b)) =>
        val k = kind(e).get
        s"(${as(a, k)} ${operators(f)} ${as(b, k)})"
      case _ => sys.error("not Swift's own: " + e)
    }

    private def compared(op: String, a: Node, b: Node): String = (kind(a), kind(b)) match {
      case (Some(Kind.B), Some(Kind.B)) if op == "==" || op == "!=" => s"(${as(a, Kind.B)} $op ${as(b, Kind.B)})"
      case (Some(x), Some(y)) if x != Kind.B && y != Kind.B =>
        val k = if (x == Kind.I && y == Kind.I) Kind.I else Kind.D
        s"(${as(a, k)} $op ${as(b, k)})"
      case _ => op match {
        case "==" if nothing(b) => s"rtNone(${v(a)})"
        case "!=" if nothing(b) => s"!rtNone(${v(a)})"
        case "==" => s"rtPrimEq(${v(a)}, ${v(b)})"
        case "!=" => s"!rtPrimEq(${v(a)}, ${v(b)})"
        case _ => s"(rtCompare(${v(a)}, ${v(b)}) $op 0)"
      }
    }
    private def nothing(e: Node): Boolean = e match {
      case Node.Paren(a) => nothing(a)
      case Node.Text("V.vNull") => true
      case _ => false
    }

    /** `e` as it was written, what is in it a `V` each. */
    private def plain(e: Node): String = e match {
      case Node.Text(t) => t
      case Node.Id(n) => n
      case Node.Paren(a) => if (own(a)) v(a) else s"(${plain(a)})"
      case Node.Boxed(k, a) => s"${k.box}(${plain(a)})"
      case Node.Unary(op, a) => s"$op${v(a)}"
      case Node.Binary(op, a, b) => s"${v(a)} $op ${v(b)}"
      case Node.Call("_iif", List(c, a, b)) => s"(${as(c, Kind.B)} ? ${v(a)} : ${v(b)})"
      case Node.Call("_arrSet", List(xs, i, x)) if kind(i).contains(Kind.I) && own(i) => s"_arrSet(${v(xs)}, ${bare(native(i))}, ${v(x)})"
      case Node.Call(f, args) => args.map(v).mkString(f + "(", ", ", ")")
      case Node.Apply(f, args) => args.map(v).mkString(v(f) + "(", ", ", ")")
      case Node.Named(l, a) => s"$l: ${v(a)}"
      case Node.At(xs, i) => s"${v(xs)}[${if (kind(i).contains(Kind.I) && own(i)) bare(native(i)) else v(i)}]"
      case Node.Of(a, n) => s"${v(a)}.$n"
      case Node.Items(all) => all.map(v).mkString("[", ", ", "]")
      case Node.Try(a) => s"try ${v(a)}"
    }
    /** Without the brackets round all of it. */
    private def bare(t: String): String = if (!t.startsWith("(")) t else {
      var depth = 0
      val close = t.indexWhere { c =>
        if (c == '(') depth += 1 else if (c == ')') depth -= 1
        depth == 0
      }
      if (close == t.length - 1 && !t.contains('"')) t.substring(1, t.length - 1) else t
    }

    private def write(l: Line): String = l match {
      case Line.Other(declared(in, n)) if kinds.contains(n) => s"${in}var $n: ${kinds(n).swift} = ${kinds(n).none}"
      case Line.Other(text) => text
      case Line.Assign(in, Node.Id(n), e) if kinds.contains(n) => s"$in$n = ${tried(e)}${bare(as(untried(e), kinds(n)))}"
      case Line.Assign(in, to, e) => s"$in${plain(to)} = ${tried(e)}${v(untried(e))}"
      case Line.Return(in, e) => s"${in}return ${tried(e)}${v(untried(e))}"
      case Line.If(in, word, not, e, inside) =>
        val test = as(untried(e), Kind.B)
        s"$in$word ${tried(e)}${if (not) negated(test) else test} {${inside.fold("")(l => " " + write(l).trim + " }")}"
    }
  }

  // ── reading ──

  private def line(text: String): Line = {
    val in = text.takeWhile(_ == ' ')
    val body = text.drop(in.length)
    try body match {
      case _ if declared.matches(text) || body.startsWith("let ") || body.startsWith("//") => Line.Other(text)
      case returned(e) => Line.Return(in, whole(e))
      case tested(word, not, rest) =>
        val p = new Reader(rest)
        val e = p.expression()
        p.expect(").rtTrue {")
        val inside = rest.substring(p.at) match {
          case "" => None
          case s if s.startsWith(" ") && s.endsWith(" }") => line(s.substring(1, s.length - 2)) match {
            case l @ (Line.Assign(_, _, _) | Line.Return(_, _)) => Some(l)
            case _ => throw Unread
          }
          case _ => throw Unread
        }
        Line.If(in, word, not == "!", e, inside)
      case _ if words2.exists(body.startsWith) || body.startsWith("}") || body.isEmpty => Line.Other(text)
      case _ =>
        val p = new Reader(body)
        val to = p.expression()
        p.expect(" = ")
        val e = p.expression()
        p.end()
        to match {
          case Node.Id(_) | Node.At(_, _) => Line.Assign(in, to, e)
          case _ => throw Unread
        }
    }
    catch { case Unread => Line.Other(text) }
  }
  private def whole(s: String): Node = {
    val p = new Reader(s)
    val e = p.expression()
    p.end()
    e
  }
}

object SwiftNumbers {
  /** A whole number (an Int or a Long), a fraction, a truth: Swift's type for it, the `V` made of one, what it is before
    * it is given anything, and what the runtime reads one from a `V` by. */
  enum Kind(val swift: String, val box: String, val none: String) {
    case I extends Kind("Int", "V.vInt", "0")
    case D extends Kind("Double", "V.vDbl", "0.0")
    case B extends Kind("Bool", "V.vBool", "false")

    def of(v: String): String = this match {
      case I => s"rtInt($v)"
      case D => s"rtDouble($v)"
      case B => if (v.forall(c => c.isLetterOrDigit || c == '_')) s"$v.rtTrue" else s"($v).rtTrue"
    }
  }

  /** An expression of the emitted Swift. */
  enum Node {
    case Text(text: String)
    case Id(name: String)
    /** `V.vInt(3)`: a number or a truth made a `V`, what is in it Swift's own. */
    case Boxed(kind: Kind, of: Node)
    case Paren(of: Node)
    case Unary(op: String, of: Node)
    case Binary(op: String, left: Node, right: Node)
    case Call(function: String, args: List[Node])
    case Apply(function: Node, args: List[Node])
    case Named(label: String, of: Node)
    case At(of: Node, index: Node)
    case Of(of: Node, member: String)
    case Items(all: List[Node])
    case Try(of: Node)

    def parts: List[Node] = this match {
      case Text(_) | Id(_) => Nil
      case Boxed(_, a) => List(a)
      case Paren(a) => List(a)
      case Unary(_, a) => List(a)
      case Binary(_, a, b) => List(a, b)
      case Call(_, as) => as
      case Apply(f, as) => f :: as
      case Named(_, a) => List(a)
      case At(a, i) => List(a, i)
      case Of(a, _) => List(a)
      case Items(as) => as
      case Try(a) => List(a)
    }
  }

  /** A line of a function: what is given to what, returned or tested (`if`, `while`, `} else if`), or left as it is. */
  enum Line {
    case Assign(indent: String, to: Node, value: Node)
    case Return(indent: String, value: Node)
    case If(indent: String, word: String, not: Boolean, test: Node, inside: Option[Line])
    case Other(text: String)
  }

  /** The `try` a line's expression begins with, and the expression. */
  private def tried(e: Node): String = if (e.isInstanceOf[Node.Try]) "try " else ""
  private def untried(e: Node): Node = e match {
    case Node.Try(a) => a
    case _ => e
  }

  /** What was read is no expression this knows. */
  object Unread extends RuntimeException with NoStackTrace

  private val head = """^(func (\w+)\([^)]*\) throws -> V \{)((?:   //:.*)?)$""".r
  /** What the emitter writes after a function's first line: its parameters' kinds, and its result's. */
  def notes(params: List[(String, Kind)], result: Option[Kind]): String = {
    val all = params.map((n, k) => s"$n=$k") ++ result.map(k => s">$k")
    if (all.isEmpty) "" else all.mkString("   //: ", " ", "")
  }
  private val noted = """(\w+)=([IDB])\b""".r
  private val result = """^.*>([IDB])$""".r
  private val declared = """^(\s*)var (\w+): V = V\.vNull$""".r
  private val returned = """^return (.+)$""".r
  private val tested = """^((?:\} else )?(?:if|while)) (!?)\((.+)$""".r
  private val words = """[A-Za-z_]\w*""".r
  private val words2 = List("if ", "while ", "do ", "throw ", "guard ", "for ", "switch ", "defer ")
  private val truths = Set("<", ">", "<=", ">=", "==", "!=", "&&", "||")
  private val wrapping = Map("+" -> "&+", "-" -> "&-", "*" -> "&*")
  private val operators = Map("_quot" -> "/", "_rem" -> "%", "_div" -> "/", "_band" -> "&", "_bor" -> "|", "_xor" -> "^")
  /** The runtime's functions that always give a number or a truth. */
  private val answers: Map[String, Kind] = List("rtLen", "rtCount", "rtRound", "rtFloor", "rtCeil", "rtIndexOf", "_cmpNum")
    .map(_ -> Kind.I).toMap ++ List("_eq", "RtIsA", "RtIsThrown", "RtTypeIs", "_startsWith", "_endsWith", "_strContains", "_setHas",
    "_optExists", "_optContains", "_arrExists", "_isNaN").map(_ -> Kind.B)

  /** The emitted Swift's expressions, read from `s`. */
  private class Reader(s: String) {
    var at: Int = 0

    def expect(what: String): Unit = if (s.startsWith(what, at)) at += what.length else throw Unread
    def end(): Unit = if (at != s.length) throw Unread
    private def next(what: String): Boolean = {
      val is = s.startsWith(what, at)
      if (is) at += what.length
      is
    }

    def expression(): Node = binary(0)

    private def binary(level: Int): Node = if (level == levels.size) unary() else {
      var left = binary(level + 1)
      var more = true
      while (more) levels(level).find(op => s.startsWith(s" $op ", at)) match {
        case Some(op) =>
          at += op.length + 2
          left = Node.Binary(op, left, binary(level + 1))
        case None => more = false
      }
      left
    }

    private def unary(): Node =
      if (next("try ")) Node.Try(expression())
      else if (next("!")) Node.Unary("!", unary())
      else if (next("-")) {
        if (at < s.length && s.charAt(at).isDigit) after(Node.Text("-" + digits())) else Node.Unary("-", unary())
      }
      else after(primary())

    private def digits(): String = {
      val from = at
      while (at < s.length && (s.charAt(at).isLetterOrDigit || (s.charAt(at) == '.' && at + 1 < s.length && s.charAt(at + 1).isDigit) ||
        (s.charAt(at) == '-' && s.charAt(at - 1) == 'E'))) at += 1
      s.substring(from, at)
    }
    private def word(): String = {
      val from = at
      while (at < s.length && (s.charAt(at).isLetterOrDigit || s.charAt(at) == '_')) at += 1
      if (at == from) throw Unread
      s.substring(from, at)
    }

    private def primary(): Node = {
      if (at >= s.length) throw Unread
      s.charAt(at) match {
        case '(' =>
          at += 1
          val e = expression()
          expect(")")
          Node.Paren(e)
        case '[' =>
          at += 1
          if (next(":]")) Node.Text("[:]") else Node.Items(until("]"))
        case '"' =>
          val from = at
          at += 1
          while (at < s.length && s.charAt(at) != '"') at += (if (s.charAt(at) == '\\') 2 else 1)
          expect("\"")
          Node.Text(s.substring(from, at))
        case c if c.isDigit => Node.Text(digits())
        case _ =>
          val name = word()
          if (name == "V" && next(".")) {
            val kind = word()
            if (next("(")) {
              val args = until(")")
              (kind, args) match {
                case ("vInt", List(a)) => Node.Boxed(Kind.I, a)
                case ("vDbl", List(a)) => Node.Boxed(Kind.D, a)
                case ("vBool", List(a)) => Node.Boxed(Kind.B, a)
                case _ => Node.Call("V." + kind, args)
              }
            }
            else Node.Text("V." + kind)
          }
          else if (name == "true" || name == "false") Node.Text(name)
          else if (next("(")) Node.Call(name, until(")"))
          else Node.Id(name)
      }
    }

    private def after(e: Node): Node = {
      var left = e
      var more = true
      while (more) {
        if (next("[")) {
          val i = expression()
          expect("]")
          left = Node.At(left, i)
        }
        else if (next("(")) left = Node.Apply(left, until(")"))
        else if (next(".")) left = Node.Of(left, word())
        else more = false
      }
      left
    }

    /** What stands between commas to `close`: `x`, or `label: x` (an argument's, or a field's in its quotes). */
    private def until(close: String): List[Node] = if (next(close)) Nil else {
      val all = mutable.ListBuffer[Node]()
      var more = true
      while (more) {
        val e = expression()
        all += (e match {
          case Node.Id(l) if next(": ") => Node.Named(l, expression())
          case Node.Text(l) if l.startsWith("\"") && next(": ") => Node.Named(l, expression())
          case _ => e
        })
        more = next(", ")
      }
      expect(close)
      all.toList
    }
  }
  private val levels: List[List[String]] =
    List(List("||"), List("&&"), List("<=", ">=", "==", "!=", "<", ">"), List("+", "-"), List("*", "/", "%"))
}
