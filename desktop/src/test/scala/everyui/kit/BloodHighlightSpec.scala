package everyui.kit

import everyui.theme.Theme
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Blood's code coloured as its grammar reads it: the code in its strings, its raw and block strings, and its words by
  * where they stand. */
class BloodHighlightSpec extends AnyWordSpec with Matchers {
  private val names = Map(Theme.accentText().toHex -> "keyword", Theme.successText().toHex -> "string",
    Theme.muted().toHex -> "comment", Theme.warningText().toHex -> "number", Theme.infoText().toHex -> "type")

  /** What is coloured in `code`, as "kind:text", having checked that every character of it is there. */
  private def read(code: String): List[String] = {
    val runs = Highlight.runs(code, "blood")
    runs.map(_.text).mkString shouldBe code
    runs.filter(_.color.nonEmpty).map(r => names.getOrElse(r.color, r.color) + ":" + r.text)
  }

  "Blood's code" should {
    "colour its own words, types, attributes and numbers" in {
      names should have size 5
      read("@derive(Copy) pub fn Line.total(l: Line) -> u64 needs { S } fails { E } { l.qty * 3 }") shouldBe List(
        "keyword:@derive", "type:Copy", "keyword:pub fn", "type:Line", "type:Line", "type:u64", "keyword:needs", "type:S",
        "keyword:fails", "type:E", "number:3")
      read("for i in 0..n { x.0 } 1..=0xFFu8 1.5e-3f32 3.to_u64()") shouldBe List("keyword:for", "keyword:in", "number:0",
        "number:0", "number:1", "number:0xFFu8 1.5e-3f32 3")
      read("linear struct A { type: simd<f32>, match_it: bool }") shouldBe List("keyword:linear struct", "type:A",
        "keyword:type", "type:simd", "type:f32", "type:bool")
    }

    "read // and /// as comments, and no /* */" in {
      read("/// doc\n// line\nlet a = b /* let */ c") shouldBe List("comment:/// doc\n// line", "keyword:let", "keyword:let")
      read("#!/usr/bin/env blood\nlet a = 1") shouldBe List("comment:#!/usr/bin/env blood", "keyword:let", "number:1")
    }

    "leave the code in a string to its own colours" in {
      read("let s = \"a $name b ${user.name + f(\"in $x }\")} $$5 \\\" c\" // tail") shouldBe List("keyword:let",
        "string:\"a ", "string: b ", "string:\"in ", "string: }\"", "string: $$5 \\\" c\"", "comment:// tail")
      read("\"${ if a { 1 } else { 2 } }\" let") shouldBe List("string:\"", "keyword:if", "number:1", "keyword:else",
        "number:2", "string:\"", "keyword:let")
      read("b\"by $x\" 'c' '\\n' '\\'' '\"' let") shouldBe List("string:b\"by $x\" 'c' '\\n' '\\'' '\"'", "keyword:let")
    }

    "end a raw string at its own quotes, and a block string at those that begin a line" in {
      read("r#\"raw \"$x\" ${y}\"# r#fn r\"C:\\\" let") shouldBe List("string:r#\"raw \"$x\" ${y}\"#", "string:r\"C:\\\"",
        "keyword:let")
      read("let t = \"\"\"\n  he said \"hi\" ${a { b }}\n  $n \"\"\" more\n  \"\"\"\nlet z") shouldBe List("keyword:let",
        "string:\"\"\"\n  he said \"hi\" ", "string:\n  ", "string: \"\"\" more\n  \"\"\"", "keyword:let")
    }

    "take a word for a keyword only where it is one" in {
      read("if all { fork { a } } else { all { b } }") shouldBe List("keyword:if", "keyword:fork", "keyword:else",
        "keyword:all")
      read("if f(all { x }) { race }") shouldBe List("keyword:if", "keyword:all")
      read("with_timeout(5) { scope(max_concurrency = 2) { scope(3) } }") shouldBe List("keyword:with_timeout", "number:5",
        "keyword:scope", "number:2", "number:3")
      read("x.type.Some(.None, ..default) myif") shouldBe List("type:Some", "type:None", "keyword:default")
    }

    "end what is left open with its line, as code still being written has it" in {
      read("let a = \"never ${x\nlet b") shouldBe List("keyword:let", "string:\"never ", "keyword:let")
      read("let a = \"never\nlet b") shouldBe List("keyword:let", "string:\"never", "keyword:let")
      // every beginning of a text is read to its end
      val text = "@a.b r#\"x\"# \"\"\"\n ${ '\\'' \"$n\" }\n\"\"\" b\"\\\\\" 'c' 1.5e-3 if x is .Some(v) { fork { } } \\"
      for (n <- 0 to text.length) Highlight.runs(text.take(n), "Blood").map(_.text).mkString shouldBe text.take(n)
    }
  }
}
