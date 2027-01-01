package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The pass that numbers the emitted Swift's names and holds each class's part of its instances once (SwiftNames). That
  * the program still does what it did is reactify's suite run on the Mac (tools/swift-spike.sh). */
class SwiftNamesSpec extends AnyWordSpec with Matchers {
  private def named(code: String): String = new SwiftNames(Seq("_cls", "_isa", "_fields", "env"))(code)
  /** The code alone, without what the pass writes beside it. */
  private def body(code: String): String = named(code).split("\n// ── the program's names").head

  "SwiftNames" should {
    "number a field's name, the runtime's by its place there and the program's after them, each always the same" in {
      val code = named("  x = this[\"env\"][\"b\"][\"fire\"](this[\"b\"])\n")
      code should include("  x = this[Name(3)][Name(4)][Name(5)](this[Name(4)])\n")
      code should include("let rtAppNames: [String] = \"b\\nfire\".split(separator: \"\\n\").map(String.init)")
    }
    "leave words that are no name as they are" in {
      for (code <- List("  x = V.vStr(\"a[\\\"b\\\"], c(\")\n", "  x = f(V.vStr(\"\\\\\"), [\"b\"])\n", "// it's [\"b\"]\n",
        "  x = rtFatal(\"b\")\n")) body(code) shouldBe code
    }
    "number the name a call by name, a test or a write is given" in {
      body("  x = try RtVcall1(this[\"a\"](this, V.vStr(\"b\")), \"b\", V.vStr(\"c, d\"))\n") shouldBe
        "  x = try RtVcall1(this[Name(4)](this, V.vStr(\"b\")), Name(5), V.vStr(\"c, d\"))\n"
      body("  if rtHas(ga, \"a\") { return rtSet(this, \"b\", rtHas(x, \"c\")) }\n") shouldBe
        "  if rtHas(ga, Name(4)) { return rtSet(this, Name(5), rtHas(x, Name(6))) }\n"
    }
    "make an object of its shape, one for each list of names in their order" in {
      val code = named("  x = f(rtObj([\"a\": g(1, 2), \"b\": rtObj([\"a\": y])]), rtObj([\"a\": 1, \"b\": 2]), rtObj([\"b\": 1, \"a\": 2]))\n")
      code should include("  x = f(rtMake(rtShape1, g(1, 2), rtMake(rtShape2, y)), rtMake(rtShape1, 1, 2), rtMake(rtShape3, 1, 2))\n")
      code should include("let rtShape1: Shape = Shape.of([4, 5])   // a, b\n")
      code should include("let rtShape3: Shape = Shape.of([5, 4])   // b, a\n")
      body("  x = rtObj([\"a\": 1, \"b\": 2, \"c\": 3, \"d\": 4])\n") shouldBe "  x = rtMake(rtShape1, 1, 2, 3, 4)\n"
      val nine = ('a' to 'i').map(c => s"\"$c\": 1").mkString(", ")
      body(s"  x = rtObj([$nine])\n") shouldBe s"  x = rtMake(rtShape1, all: [${List.fill(9)(1).mkString(", ")}])\n"
      body("  x = rtObj([:])\n") shouldBe "  x = rtObj([:])\n"
    }
    "make a closure and what it holds one object, one that holds nothing once, and one whose names are a closure's own apart" in {
      val code = named("  f(rtClosure(closure7, rtObj([\"self\": this, \"x\": g(y)])), rtClosure(closure8, rtObj([\"self\": V.vNull])))\n")
      code should include("  f(rtMake(rtShape1, rtCode(7, closure7), this, g(y)), rtStill(8, closure8))\n")
      code should include("let rtShape1: Shape = Shape.of([4, 5, 6])   // fn, self, x\n")
      body("  x = rtClosure(closure7, rtObj([\"fn\": y]))\n") shouldBe
        "  x = rtMake(Shape.closure, rtCode(7, closure7), rtMake(rtShape1, y))\n"
      body("  x = rtClosure(closure7, rtObj([\"_miss\": V.vNull]))\n") shouldBe "  x = rtMake(rtShape1, rtCode(7, closure7), V.vNull)\n"
    }
    "make a type's tag once, whatever asks for it" in {
      val code = named("  x = f(RtIsA(x, V.vStr(\"|A|\")), RtCast(g(y), V.vStr(\"|B|\")), RtIsA(y, V.vStr(\"|A|\")))\n")
      code should include("  x = f(RtIsA(x, rtTag1), RtCast(g(y), rtTag2), RtIsA(y, rtTag1))\n")
      code should include("let rtTag1 = Tag(\"|A|\")\nlet rtTag2 = Tag(\"|B|\")\n")
    }
    "hold a case class's name and its fields' names once for its instances" in {
      val code = named("  x = rtObj([\"_cls\": V.vStr(\"P\"), \"_fields\": rtArr([V.vStr(\"a\"), V.vStr(\"b\")]), \"a\": y, \"b\": z])\n")
      code should include("  x = rtMake(rtShape1, y, z, of: rtClass1)\n")
      code should include("  all.append((0, V.vStr(\"P\")))   // _cls\n" +
        "  all.append((2, rtArr([V.vStr(\"a\"), V.vStr(\"b\")])))   // _fields\n")
    }
    "hold a class's name, tag and methods once, its instances' own fields left to them" in {
      val code = named(
        """func C_new(_ a: V) throws -> V {
          |  let this: V = rtNew("C")
          |  this["_isa"] = V.vStr("|C|B|")
          |  this["__outer"] = a
          |  this["fire"] = rtFn(C_fire)
          |  _ = try C__init(this)
          |  return this
          |}
          |""".stripMargin)
      code should startWith(
        """func C_new(_ a: V) throws -> V {
          |  let this: V = rtNewOf(rtClass1)
          |  this[Name(4)] = a
          |  _ = try C__init(this)
          |  return this
          |}
          |""".stripMargin)
      code should include("  all.append((1, V.vStr(\"|C|B|\")))   // _isa\n  all.append((5, rtFn(C_fire)))   // fire\n")
    }
    "leave a constructor's own what it writes twice, and the methods that come after a runtime parent's" in {
      val twice = body("func C_new() throws -> V {\n  let this: V = rtNew(\"C\")\n  this[\"a\"] = V.vInt(1)\n" +
        "  this[\"a\"] = V.vInt(2)\n  return this\n}\n")
      twice should include("  this[Name(4)] = V.vInt(1)\n  this[Name(4)] = V.vInt(2)\n")
      val local = body("func C_new() throws -> V {\n  let this: V = rtNew(\"C\")\n  _ = ThreadLocal__install(this)\n" +
        "  this[\"initialValue\"] = rtFn(C_initialValue)\n  return this\n}\n")
      local should include("  _ = ThreadLocal__install(this)\n  this[Name(4)] = rtFn(C_initialValue)\n")
    }
  }
}
