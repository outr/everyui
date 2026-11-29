package everyui.qt

import everyui.log.LogMatcher
import everyui.regex.{NativeRoots, RegexLiteral}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Native's own regex (`java.util.regex` over its port of RE2) against what runs on it: every whole pattern written
  * in the sources compiled here compiles, what the guard (everyui.regex.NativeRegexSpec, on the JVM) refuses is
  * refused here indeed, and a pattern of the user's that Native cannot read (the log's search) is a pattern that
  * matches nothing rather than a crash. */
class RegexOnNativeSpec extends AnyWordSpec with Matchers {
  "Native's regex" should {
    "compile every whole pattern written in the code that runs on it" in {
      val literals = NativeRoots.literals.filter(_.whole)
      literals.size should be > 10
      val failed = literals.flatMap { l =>
        try {
          java.util.regex.Pattern.compile(l.pattern)
          None
        } catch { case e: Exception => Some(l.toString + "  (" + e.getMessage + ")") }
      }
      withClue(failed.mkString("\n", "\n", "\n")) { failed shouldBe empty }
    }

    "refuse what the guard names as refused" in {
      Seq("a(?=b)", "a(?!b)", "(?<=a)b", "(?<!a)b", "(?>a)", "(a)\\1", "(?<n>a)\\k<n>", "a++", "(?x)a", "\\Ga", "\\Ra",
        "\\Xa").foreach { p =>
        RegexLiteral.unsupported(p) should not be empty
        withClue(p) { an[Exception] should be thrownBy java.util.regex.Pattern.compile(p) }
      }
    }

    "leave a log search with a look-behind broken, matching nothing, rather than throwing" in {
      val m = new LogMatcher("(?<=a)b", regex = true)
      m.broken shouldBe true
      m.matches("ab") shouldBe false
      new LogMatcher("a.c", regex = true).matches("xabcx") shouldBe true
    }
  }
}
