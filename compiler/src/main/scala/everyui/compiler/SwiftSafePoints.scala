package everyui.compiler

import scala.collection.mutable

/** The last pass over the emitted Swift: what lets work put off (`Platform.offThread`) be done on a thread of its own, one
  * thread at a time running the program (swift/runtime/WorkRuntime.swift).
  *
  *   - a safe point (`rtSafe()`) at the head of each turn of a loop, each closure, and each function that may be come back
  *     to before it is over: nothing of the program's runs for long without passing one;
  *   - an object's val and a lazy val are one thread's while they are being made (`rtEnter`), found by the mark they are
  *     given as that begins;
  *   - a function of the runtime's that is UIKit's (`uiSetText`) is called by way of one written here beside the program,
  *     which does it on the main thread wherever it is called. Those in `anywhere` need no such thing. */
class SwiftSafePoints {
  import SwiftSafePoints.*

  // the functions called by way of one beside the program, each with how many arguments it is given
  private val errands = mutable.TreeSet[(String, Int)]()

  def apply(code: String): String = {
    val lines = code.split("\n", -1)
    val again = comesBack(lines)
    val out = new StringBuilder(code.length + code.length / 20)
    lines.indices.foreach { i =>
      val line = lines(i)
      line match {
        case unmade(of, part) if i + 1 < lines.length && lines(i + 1) == s"    $of[$part] = V.vBool(true)" =>
          out.append(s"  let entered = rtEnter($of, $part.id)\n  defer { rtLeave(entered) }\n")
        case _ => ()
      }
      called(line, out)
      line match {
        case head(name) if again(name) => out.append("\n  rtSafe()")
        case turn() => out.append("\n  rtSafe()")
        case _ => ()
      }
      if (i < lines.length - 1) out.append('\n')
    }
    out.toString + errands.toList.map(errand).mkString
  }

  private def called(line: String, out: StringBuilder): Unit = {
    var i = 0
    while (i < line.length) {
      val c = line.charAt(i)
      if (c == '"') {
        val end = SwiftText.stringEnd(line, i)
        out.append(line.substring(i, end))
        i = end
      }
      else if (c == 'u' && line.startsWith("ui", i) && (i == 0 || !SwiftText.word(line.charAt(i - 1)) && line.charAt(i - 1) != '.')) {
        var end = i
        while (end < line.length && SwiftText.word(line.charAt(end))) end += 1
        val name = line.substring(i, end)
        if (end < line.length && line.charAt(end) == '(' && name.length > 2 && name.charAt(2).isUpper && !anywhere(name)) {
          errands += name -> SwiftText.parts(line, end + 1)._1.size
          out.append("at_")
        }
        out.append(name)
        i = end
      }
      else {
        out.append(c)
        i += 1
      }
    }
  }
}

object SwiftSafePoints {
  /** The runtime's functions that touch nothing of UIKit's: done where they are called. */
  val anywhere: Set[String] = Set("uiAfter", "uiLater", "uiOffThread", "uiOnMain", "uiLog", "uiTicks", "uiRandom", "uiSqrt",
    "uiPow", "uiSin", "uiCos", "uiChr", "uiFreezeSeconds", "uiTimeZone", "uiZoneOffset", "uiLocalDateTime", "uiSettingGet",
    "uiStoreGet", "uiStoreKeep", "uiStoreKeys", "uiStoreDelete", "uiErrorsSeen", "uiStackOf")

  private val head = """^func (\w+)\(.*\{$""".r
  private val turn = """^ +while .*\{$""".r
  private val unmade = """^  if !rtHas\((\w+), (Name\(\d+\))\) \{$""".r
  private val closure = """closure\d+""".r

  /** The functions that may be come back to while they run, by what stands outside their loops, whose turns have a safe
    * point of their own: every closure; every one that calls a method by its slot, which may be any; and those that call
    * one another in a ring. What is none of these is over in the time of its own lines, its loops aside. */
  private def comesBack(lines: Array[String]): Set[String] = {
    val found = mutable.Set[String]()
    val calls = mutable.LinkedHashMap[String, mutable.Set[String]]()
    var name = ""
    var depth = 0
    var loop = -1   // how deep the outermost loop is that the line is in
    lines.foreach {
      case head(n) =>
        name = n
        depth = 0
        loop = -1
        calls(n) = mutable.Set[String]()
        if (closure.matches(n)) found += n
      case "}" => name = ""
      case line if name.nonEmpty =>
        val (closes, opens) = braces(line)
        depth -= closes
        if (depth <= loop) loop = -1
        if (loop < 0) {
          if (line.contains("](") || line.contains("RtVcall")) found += name
          word.findAllMatchIn(line).foreach(m => calls(name) += m.group(1))
          if (turn.matches(line)) loop = depth
        }
        depth += opens
      case _ => ()
    }
    // those of the runtime's are not the program's to come back from, but by a closure or a slot
    val own = calls.view.mapValues(_.filter(calls.contains)).toMap
    // (in a ring, or between two)
    found ++= rings(own).intersect(rings(turned(own)))
    found.toSet
  }

  // how many of a line's brackets close what was open before it, and how many it leaves open
  private def braces(line: String): (Int, Int) = {
    var closes = 0
    var opens = 0
    var i = 0
    while (i < line.length) {
      line.charAt(i) match {
        case '"' => i = SwiftText.stringEnd(line, i) - 1
        case '{' => opens += 1
        case '}' => if (opens > 0) opens -= 1 else closes += 1
        case _ => ()
      }
      i += 1
    }
    closes -> opens
  }

  // what is left once each that calls none of those left is taken away: the rings, and what comes to one
  private def rings(calls: Map[String, collection.Set[String]]): Set[String] = {
    val callers = turned(calls)
    val left = mutable.Map.from(calls.view.mapValues(_.size))
    val over = mutable.Queue.from(left.collect { case (n, 0) => n })
    while (over.nonEmpty) {
      val n = over.dequeue()
      left -= n
      callers(n).foreach { c =>
        left(c) -= 1
        if (left(c) == 0) over.enqueue(c)
      }
    }
    left.keySet.toSet
  }

  private def turned(calls: Map[String, collection.Set[String]]): Map[String, collection.Set[String]] = {
    val by = calls.keys.map(_ -> mutable.Set[String]()).toMap
    calls.foreach((n, to) => to.foreach(t => by(t) += n))
    by
  }
  private val word = """(?<![\w.])([A-Za-z_]\w*)\(""".r

  private def errand(name: String, n: Int): String = {
    val params = (0 until n).map(i => s"_ p$i: V").mkString(", ")
    val told = (0 until n).map(i => s"p$i").mkString(", ")
    s"\nfunc at_$name($params) throws -> V {\n  if Baton.away { return try Baton.onMain { uiErrand(\"$name\"); return try $name($told) } }\n" +
      s"  return try $name($told)\n}\n"
  }
}
