package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Where the last pass over the emitted Swift lets another thread have a turn (SwiftSafePoints). That the two do not
  * disturb each other is demo=work on a Mac. */
class SwiftSafePointsSpec extends AnyWordSpec with Matchers {
  private def passed(code: String): String = new SwiftSafePoints()(code)
  private def function(name: String, body: String*): String =
    s"func $name(_ this: V) throws -> V {\n" + body.map("  " + _ + "\n").mkString + "}\n"
  // the functions that have a safe point as they begin
  private def heads(code: String): List[String] =
    """func (\w+)\([^\n]*\{\n  rtSafe\(\)""".r.findAllMatchIn(passed(code)).map(_.group(1)).toList

  "SwiftSafePoints" should {
    "stop at every turn of a loop, and not as a function that only loops begins" in {
      passed(function("A_all", "while try (i < n) {", "i = try i &+ 1", "}")) shouldBe
        function("A_all", "while try (i < n) {\n  rtSafe()", "i = try i &+ 1", "}")
      passed(function("A_all", "while true {", "_v1 = try f(i)", "if !(_v1).rtTrue {", "break", "}", "}")) should
        include("while true {\n  rtSafe()\n  _v1")
    }
    "stop as a closure begins, and what calls by a slot" in {
      heads(function("closure3", "return this") + function("A_size", "return try this[Name(7)](this)") +
        function("A_name", "return this[Name(8)]")) shouldBe List("closure3", "A_size")
    }
    "stop in a ring of calls, and not in what only leads to one or comes from it" in {
      heads(function("A_up", "return try A_down(this)") + function("A_down", "return try A_up(this)") +
        function("A_begin", "return try A_up(this)") + function("A_leaf", "return this") +
        function("A_self", "return try A_self(A_leaf(this))")) shouldBe List("A_up", "A_down", "A_self")
    }
    "leave a function that comes back to itself only from a loop to the loop's" in {
      heads(function("A_each", "while try more {", "_ = try A_each(this)", "}", "return this")) shouldBe Nil
      heads(function("A_each", "while try more {", "if a {", "}", "}", "return try A_each(this)")) shouldBe List("A_each")
    }
    "let one thread at a time make an object's val or a lazy one" in {
      val begun = List("if !rtHas(ga, Name(162)) {", "  ga[Name(162)] = V.vBool(true)", "}")
      passed(function("A_all", begun*)) shouldBe
        function("A_all", ("let entered = rtEnter(ga, Name(162).id)" :: "defer { rtLeave(entered) }" :: begun)*)
      val other = function("A_all", "if !rtHas(ga, Name(162)) {", "  return this", "}")
      passed(other) shouldBe other
    }
    "call UIKit's functions by way of one that takes them to the main thread" in {
      val all = passed(function("A_all", "_ = try uiSetText(this, V.vStr(\"uiSetText(a, b)\"))", "return uiTicks()"))
      all should include("_ = try at_uiSetText(this, V.vStr(\"uiSetText(a, b)\"))\n  return uiTicks()\n")
      all should include("func at_uiSetText(_ p0: V, _ p1: V) throws -> V {\n" +
        "  if Baton.away { return try Baton.onMain { uiErrand(\"uiSetText\"); return try uiSetText(p0, p1) } }\n" +
        "  return try uiSetText(p0, p1)\n}\n")
      "func at_uiSetText\\(".r.findAllIn(all).size shouldBe 1
    }
  }
}
