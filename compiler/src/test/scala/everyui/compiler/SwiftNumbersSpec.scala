package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The pass that keeps a function's numbers and truths as Swift's own (SwiftNumbers): what it changes, and what it must
  * leave a `V`. That the program still does what it did is reactify's suite run on the Mac (tools/swift-spike.sh). */
class SwiftNumbersSpec extends AnyWordSpec with Matchers {
  /** `body` as the body of a function with `notes` of its parameters' kinds, after the pass. */
  private def body(notes: String, lines: String*): List[String] = {
    val code = s"func f(_ n: V, _ x: V) throws -> V {$notes\n" + lines.map("  " + _ + "\n").mkString + "}\n"
    val out = new SwiftNumbers()(code)
    out should startWith("func f(_ n: V, _ x: V) throws -> V {\n")
    out.linesIterator.toList.drop(1).takeWhile(_ != "}").map(_.trim)
  }

  "SwiftNumbers" should {
    "count with Swift's own numbers, and hand them on as a V" in {
      body("   //: n=I >I", "var i: V = V.vNull", "i = try V.vInt(0)", "while (try (i < n)).rtTrue {", "i = try (i + V.vInt(1))",
        "_ = try g(i)", "}", "return try i") shouldBe List("let n: Int = rtInt(n)", "var i: Int = 0", "i = try 0",
        "while try (i < n) {", "i = try i &+ 1", "_ = try g(V.vInt(i))", "}", "return try V.vInt(i)")
    }
    "work a fraction out from whole numbers and fractions" in {
      body("   //: n=I x=D", "return try ((x / V.vDbl(2.0)) + n)") shouldBe List("let n: Int = rtInt(n)", "let x: Double = rtDouble(x)",
        "return try V.vDbl((x / 2.0) + Double(n))")
    }
    "read the result of a function that gives a number as one" in {
      val code = "func g(_ a: V) throws -> V {   //: >I\n  return try a[\"n\"]\n}\n" +
        "func f(_ a: V) throws -> V {\n  return try (g(a) + V.vInt(1))\n}\n"
      new SwiftNumbers()(code) should include("  return try V.vInt(rtInt(g(a)) &+ 1)\n")
    }
    "test a condition as Swift does, what is a V in it read as a truth" in {
      body("", "if (try (!((x[\"a\"] || _eq(x, n)) && (n != V.vNull)))).rtTrue { return V.vNull }") shouldBe
        List("if try !(((x[\"a\"]).rtTrue || rtEq(x, n)) && !rtNone(n)) { return V.vNull }")
      body("", "} else if (try (x < n)).rtTrue {") shouldBe List("} else if try (rtCompare(x, n) < 0) {")
      body("", "if !(try x).rtTrue {") shouldBe List("if try !x.rtTrue {")
    }
    "leave what may be something else a V: given two kinds, nothing, or what is not known" in {
      for (second <- List("V.vDbl(1.5)", "V.vNull", "x[\"n\"]")) {
        val out = body("", "var i: V = V.vNull", "i = try V.vInt(0)", s"i = try $second", "return try (i + V.vInt(1))")
        out.head shouldBe "var i: V = V.vNull"
        out.last shouldBe "return try (i + V.vInt(1))"
      }
    }
    "leave a local a V that a line of another form names" in {
      body("", "var i: V = V.vNull", "i = try V.vInt(0)", "do { try h(i) } catch let e as RtError {", "}",
        "return try (i + V.vInt(1))").head shouldBe "var i: V = V.vNull"
    }
    "leave a number that is only handed on as it came" in {
      body("   //: n=I", "return try g(n)") shouldBe List("return try g(n)")
    }
    "divide by a number written down at once, and leave the rest to the runtime, which knows of nothing divided by" in {
      body("   //: n=I x=I", "return try _quot(n, V.vInt(2))").last shouldBe "return try V.vInt(n / 2)"
      body("   //: n=I x=I", "return try _quot(n, x)") shouldBe List("return try _quot(n, x)")
      body("   //: n=I", "return try _rem(n, V.vInt(0))") shouldBe List("return try _rem(n, V.vInt(0))")
    }
    "keep words as they are, whatever is in them" in {
      val said = "_ = try println((V.vStr(\"a + b), \\\"n\\\" (\") + x))"
      body("", said) shouldBe List(said)
    }
  }
}
