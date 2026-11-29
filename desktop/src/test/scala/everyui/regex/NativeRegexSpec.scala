package everyui.regex

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The guard over the regular expressions that run on Scala Native (the Qt backend): none of them may use what
  * Native's regex lacks (look-ahead, look-behind, backreferences and the rest of `RegexLiteral.unsupported`), which
  * throws there as the pattern is compiled, or matches otherwise than on the JVM. A pattern that needs one is written
  * as a plain scan instead (DESIGN.md, "Regular expressions"). The scan itself is checked on sources of its own. */
class NativeRegexSpec extends AnyWordSpec with Matchers {
  private def found(source: String): List[RegexLiteral] = RegexLiteral.in("Sample.scala", source)

  "The code that runs on Scala Native" should {
    "write no regular expression Native's regex lacks a feature of" in {
      val bad = NativeRoots.literals.flatMap(l =>
        RegexLiteral.unsupported(l.pattern).map(why => l.toString + "  (" + why + ")"))
      withClue(bad.mkString("\n", "\n", "\n")) { bad shouldBe empty }
    }

    "be read: its regular expressions found, in the shared layer and the backend alike" in {
      val all = NativeRoots.literals
      all.map(_.file).toSet should contain allOf ("shared/src/main/scala/everyui/rich/RichMarkdown.scala",
        "qt/src/main/scala/everyui/qt/Settings.scala")
      all.exists(_.pattern == "([a-zA-Z]+)\\s*=\\s*\"([^\"]*)\"") shouldBe true
    }
  }

  "The scan" should {
    "find a pattern given to each of the calls that take one" in {
      val ls = found(
        """object A {
          |  val a = "x(?<=y)".r
          |  val b = new scala.util.matching.Regex("(?=b)")
          |  val c = java.util.regex.Pattern.compile("(a)\\1", 0)
          |  val d = "s".matches("(?!d)")
          |  val e = "s".replaceAll("(?<!e)", "$1")
          |  val f = "s".replaceFirst("(?>f)", "")
          |  val g = "s".split("(?=[A-Z])")
          |""".stripMargin + "  val h = \"\"\"(\\w)\\1\"\"\".r\n}")
      ls.map(_.line) shouldBe List(2, 3, 4, 5, 6, 7, 8, 9)
      ls.map(_.pattern) shouldBe List("x(?<=y)", "(?=b)", "(a)\\1", "(?!d)", "(?<!e)", "(?>f)", "(?=[A-Z])", "(\\w)\\1")
      ls.forall(_.whole) shouldBe true
      ls.map(l => RegexLiteral.unsupported(l.pattern).nonEmpty) shouldBe List.fill(8)(true)
    }

    "find the pieces of a pattern made of more than a literal" in {
      val ls = found(
        """object B {
          |  val a = ("(?<![A-Za-z])" + name + "(?![a-z])").r
          |  val b = java.util.regex.Pattern.compile("^" + quote(q))
          |  val c = s"(?i)$q+".r
          |}""".stripMargin)
      ls.map(l => (l.pattern, l.whole)) shouldBe List(("(?<![A-Za-z])", false), ("(?![a-z])", false), ("^", false),
        ("(?i)$q+", false))
    }

    "not read comments, other strings, a character, or a literal replace as patterns" in {
      found(
        """object C {
          |  // val a = "(?=x)".r
          |  /* "(?<=y)".r */
          |  println("(?=z)")
          |  val q = '"'
          |  val b = "a(?=b".replace("(?=", "")
          |  val c = "a:b".split(':')
          |  val d = rule.matches(event)
          |}""".stripMargin) shouldBe empty
    }

    "name what Native's regex lacks" in {
      RegexLiteral.unsupported("a(?=b)") shouldBe List("a look-ahead (?=...)")
      RegexLiteral.unsupported("(?<!a)b") shouldBe List("a negative look-behind (?<!...)")
      RegexLiteral.unsupported("(a)\\2") shouldBe List("a backreference (\\2)")
      RegexLiteral.unsupported("(?<n>a)\\k<n>") shouldBe List("a named backreference (\\k<name>)")
      RegexLiteral.unsupported("a++") shouldBe List("a possessive quantifier (++)")
      RegexLiteral.unsupported("a{2}+") shouldBe List("a possessive quantifier (}+)")
      RegexLiteral.unsupported("(?x) a b") shouldBe List("the flag x")
      RegexLiteral.unsupported("\\Ga\\R") shouldBe List("\\G", "\\R")
      RegexLiteral.unsupported("[a-z&&[^q]]") shouldBe List("a class intersection (&&)")
    }

    "pass what Native's regex has" in {
      Seq("(?i)hello", "(?im)^a$", "(?:a|b)+?", "(?<name>[a-z]+)", "(?P<n>x)", "\\b\\w+\\b", "\\p{L}+", "[(?=]",
        "\\(?=", "\\\\1", "\\Q(?=\\E", "[\\s,/]+", "a{1,3}", "a*?b??", "\\d+(?:\\.\\d+)?", "^-+|-+$", "[]a]", "[^]a]",
        "\\h+\\v", "\\H\\V")
        .foreach(p => withClue(p) { RegexLiteral.unsupported(p) shouldBe empty })
    }
  }
}
