package everyui.compiler

import scala.collection.mutable

/** The last pass over the emitted Swift: every name the program gives a field or a method is numbered, and what every
  * instance of a class has alike is held once, by the class.
  *
  * The emitter writes the object model as the Roku's: `this["fire"]`, `rtObj(["self": this])`, and in each constructor
  * the class's name, its tag and a function for each of its methods. Left so, a program looked every field up by hashing
  * its name, and made some thirty functions for each `Var` there was. Here
  *
  *   - `x["fire"]` is `x[Name(41)]`, a name's number its place in the runtime's own (`rtFixedNames`) and then the
  *     program's (`rtAppNames`, written beside it);
  *   - a constructor's `this["_isa"] = …` and `this["m"] = rtFn(C_m)` are the class's (`rtCls`, made once), its instance
  *     `rtNewOf(…)`;
  *   - `rtObj(["self": this, "fv_x": x])` is `rtMake(…)` with the fields' shape, made once;
  *   - `rtClosure(closure7, rtObj([…]))` is one object, its function (`rtCode(7, closure7)`, made once) first among what
  *     it holds, and is itself what it is called with; one that holds nothing is made once (`rtStill(7, closure7)`);
  *   - a type's tag in a test or a cast is a `Tag`, made once and compared by its number.
  *
  * Swift's runtime (`Obj`, `Shape`, `Cls` in swift/runtime/ScalaRuntime.swift) says how they are looked up. */
class SwiftNames(fixed: Seq[String]) {
  import SwiftNames.*
  import SwiftText.{parts, stringEnd, word}

  private val numbers = mutable.LinkedHashMap.from(fixed.zipWithIndex)
  private val shapes = mutable.LinkedHashMap[List[String], String]()
  private val classes = mutable.LinkedHashMap[List[(String, String)], String]()
  private val tags = mutable.LinkedHashMap[String, String]()

  def apply(code: String): String = {
    val body = numbered(classed(code))
    val own = new StringBuilder("\n// ── the program's names, classes and shapes ──\n\n")
    classes.foreach { (all, name) =>
      own.append(s"func ${name}_made() -> Unmanaged<Cls> {\n  var all: [(Int, V)] = []\n")
      all.foreach((n, value) => own.append(s"  all.append((${number(n)}, $value))   // $n\n"))
      own.append(s"  return rtCls(all)\n}\nlet $name: Unmanaged<Cls> = ${name}_made()\n\n")
    }
    shapes.foreach((names, shape) =>
      own.append(s"let $shape: Shape = Shape.of([${names.map(number).mkString(", ")}])   // ${names.mkString(", ")}\n"))
    tags.foreach((text, tag) => own.append(s"let $tag = Tag($text)\n"))
    val names = numbers.keysIterator.drop(fixed.size).mkString("\n")
    // (one literal cut at launch: an array of thousands of them is slow for swiftc to check)
    own.append("\nlet rtAppNames: [String] = " +
      (if (names.isEmpty) "[]" else SwiftEmitter.literal(names) + ".split(separator: \"\\n\").map(String.init)") + "\n")
    body + own
  }

  private def number(name: String): Int = numbers.getOrElseUpdate(name, numbers.size)
  private def shape(names: List[String]): String = shapes.getOrElseUpdate(names, "rtShape" + (shapes.size + 1))
  private def cls(all: List[(String, String)]): String = classes.getOrElseUpdate(all, "rtClass" + (classes.size + 1))

  /** The constructors, each class's part of its instances taken out of them. A name the constructor itself writes more
    * than once stays the instance's, and so do the methods where a parent of the runtime's gives it some of its own
    * (`ThreadLocal__install`), which are to come before them. */
  private def classed(code: String): String = {
    val out = new StringBuilder
    val lines = code.split("\n", -1)
    var i = 0
    while (i < lines.length) {
      lines(i) match {
        case made(variable, name) =>
          val end = lines.indexWhere(_ == "}", i)
          val body = lines.slice(i + 1, end).toList
          val writes = body.collect { case write(`variable`, n, value) => n -> value }
          val times = writes.groupBy(_._1).view.mapValues(_.size).toMap
          val installs = body.exists(_.contains(s"__install($variable)"))
          def ofClass(n: String, value: String): Boolean =
            times(n) == 1 && constant.matches(value) && !(installs && value.startsWith("rtFn("))
          val held = ("_cls", s"V.vStr($name)") :: writes.filter(ofClass)
          out.append(s"  let $variable: V = rtNewOf(${cls(held)})\n")
          body.foreach {
            case write(`variable`, n, value) if ofClass(n, value) => ()
            case l => out.append(l).append('\n')
          }
          i = end
        case l =>
          out.append(l)
          if (i < lines.length - 1) out.append('\n')
          i += 1
      }
    }
    out.toString
  }

  private def numbered(s: String): String = {
    val out = new StringBuilder(s.length)
    walk(s, 0, s.length, out)
    out.toString
  }

  private def walk(s: String, from: Int, to: Int, out: StringBuilder): Unit = {
    var i = from
    while (i < to) {
      val c = s.charAt(i)
      if (c == '"') {
        val end = stringEnd(s, i)
        out.append(s.substring(i, end))
        i = end
      }
      else if (c == '/' && i + 1 < to && s.charAt(i + 1) == '/') {
        val end = s.indexOf('\n', i) match { case -1 => to; case n => n.min(to) }
        out.append(s.substring(i, end))
        i = end
      }
      else if (c == '[' && i > from && indexable(s.charAt(i - 1)) && i + 1 < to && s.charAt(i + 1) == '"') {
        val end = stringEnd(s, i + 1)
        val name = s.substring(i + 2, end - 1)
        if (end < to && s.charAt(end) == ']' && !name.contains('\\')) {
          out.append(s"[Name(${number(name)})]")
          i = end + 1
        }
        else {
          out.append(c)
          i += 1
        }
      }
      else if (c.isLetter && (i == 0 || !word(s.charAt(i - 1)))) {
        val end = wordEnd(s, i, to)
        val name = s.substring(i, end)
        if (name == "rtObj" && s.startsWith("([", end)) i = literal(s, i, end + 2, out)
        else if (name == "rtClosure" && s.startsWith("(closure", end)) i = closure(s, end + 1, out)
        else if (end < to && s.charAt(end) == '(' && named(name)) i = call(s, end + 1, name, out)
        else {
          out.append(name)
          i = end
        }
      }
      else {
        out.append(c)
        i += 1
      }
    }
  }

  /** `RtVcall1(x, "name", …)`, `rtHas(x, "name")`: the name numbered. Returns where the call ends. */
  private def call(s: String, from: Int, name: String, out: StringBuilder): Int = {
    val (args, end) = parts(s, from)
    out.append(name).append('(')
    args.zipWithIndex.foreach { case ((a, b), i) =>
      if (i > 0) out.append(',')
      s.substring(a, b) match {
        case bare(n) if i == 1 => out.append(s" Name(${number(n)})")
        case tagged(tag) if i == 1 && typed(name) =>
          out.append(" ").append(tags.getOrElseUpdate(tag, "rtTag" + (tags.size + 1)))
        case _ => walk(s, a, b, out)
      }
    }
    out.append(')')
    end + 1
  }

  /** `rtClosure(closure7, rtObj(["a": x]))`, its arguments from `from`: one object, unless what it holds has the names
    * of a closure's own. Returns where the call ends. */
  private def closure(s: String, from: Int, out: StringBuilder): Int = {
    val (args, end) = parts(s, from)
    val n = s.substring(args.head._1, args.head._2).trim.stripPrefix("closure")
    val at = args(1)._1 + s.substring(args(1)._1, args(1)._2).takeWhile(_ == ' ').length
    val code = s"rtCode($n, closure$n)"
    val held = if (!s.startsWith("rtObj([\"", at)) None else {
      val (fields, last) = parts(s, at + 7)
      val named = fields.map((a, b) => s.substring(a, b) match {
        case field(name) => Some((name, a + s.substring(a, b).indexOf("\":") + 2, b))
        case _ => None
      })
      if (last + 2 != args(1)._2 || named.exists(_.forall((n, _, _) => n == "fn" || n == "env"))) None
      else Some(named.flatten)
    }
    held match {
      case Some(fields) if fields.forall((_, a, b) => s.substring(a, b).trim == "V.vNull") &&
          !fields.exists(_._1 == "_miss") =>
        out.append(s"rtStill($n, closure$n)")
      case Some(fields) =>
        out.append(s"rtMake(${shape("fn" :: fields.map(_._1))}, ")
        val many = fields.size + 1 > SwiftNames.most
        if (many) out.append("all: [")
        out.append(code)
        fields.foreach { (_, a, b) =>
          out.append(", ")
          walk(s, a + s.substring(a, b).takeWhile(_ == ' ').length, b, out)
        }
        if (many) out.append(']')
        out.append(')')
      case None =>
        out.append(s"rtMake(Shape.closure, $code, ")
        walk(s, at, args(1)._2, out)
        out.append(')')
    }
    end + 1
  }

  /** `rtObj(["a": x, "b": y])`, its fields from `from`: made of its shape, and a case class's instance of its class
    * too. Returns where it ends. */
  private def literal(s: String, start: Int, from: Int, out: StringBuilder): Int = {
    val (fields, end) = parts(s, from)
    val pairs = fields.map { (a, b) =>
      s.substring(a, b) match {
        case field(name) => Some(name -> (a + s.substring(a, b).indexOf("\":") + 2, b))
        case _ => None
      }
    }
    if (pairs.isEmpty || pairs.exists(_.isEmpty) || s.charAt(end + 1) != ')') {
      out.append(s.substring(start, from))
      walk(s, from, end, out)
      out.append(s.substring(end, end + 2))
    }
    else {
      def text(at: (Int, Int)): String = s.substring(at._1, at._2).trim
      val all = pairs.flatten
      val instance = all.exists((n, at) => n == "_cls" && constant.matches(text(at)))
      val (held, own) = all.partition((n, at) => instance && (n == "_cls" || n == "_fields") && constant.matches(text(at)))
      val of = if (held.isEmpty) "" else cls(held.map((n, at) => n -> text(at)))
      if (own.isEmpty) out.append(s"rtNewOf($of)")
      else {
        out.append(s"rtMake(${shape(own.map(_._1))}, ")
        val many = own.size > SwiftNames.most
        if (many) out.append("all: [")
        own.zipWithIndex.foreach { case ((_, (a, b)), i) =>
          if (i > 0) out.append(", ")
          walk(s, a + s.substring(a, b).takeWhile(_ == ' ').length, b, out)
        }
        if (many) out.append(']')
        if (of.nonEmpty) out.append(s", of: $of")
        out.append(')')
      }
    }
    end + 2
  }
}

object SwiftNames {
  import SwiftText.word

  /** The most fields the runtime has an `rtMake` of its own for: more are handed over in an array. */
  private val most = 8
  private val text = """"(?:[^"\\\n]++|\\.)*+""""
  private val made = s"""^  let (this|vt): V = rtNew\\(($text)\\)$$""".r
  private val write = """^  (this|vt)\["([^"\\]+)"\] = (.*)$""".r
  /** What every instance is given alike: words, a whole number, a list of words, a method. */
  private val constant = s"""V\\.vStr\\($text\\)|V\\.vInt\\(-?\\d+\\)|rtFn\\(\\w+\\)|""".concat(
    s"""rtArr\\(\\[(?:V\\.vStr\\($text\\)(?:, )?)*+\\]\\)""").r
  private val field = """(?s)^\s*"([^"\\]+)":.*$""".r
  private val bare = """^\s*"([^"\\]+)"\s*$""".r
  private val tagged = s"""^\\s*V\\.vStr\\(($text)\\)\\s*$$""".r
  /** Those that take a type's tag after a value. */
  private val typed: Set[String] = Set("RtIsA", "RtCast")
  /** The runtime's functions that take a name after an object, by its number. */
  private val named: Set[String] = Set("rtHas", "rtSet") ++ typed ++ (0 to 8).map("RtVcall" + _)

  private def indexable(c: Char): Boolean = word(c) || c == ')' || c == ']'

  private def wordEnd(s: String, from: Int, to: Int): Int = {
    var i = from
    while (i < to && word(s.charAt(i))) i += 1
    i
  }
}
