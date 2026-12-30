package everyui.monaco

import everyui.ui
import fabric.*

/** The app's own languages: given to each copy of Monaco, and read by Monaco itself in JavaFX's web view. */
class MonacoLanguageSpec extends MonacoFxSpec {
  private def ini(word: String): MonacoLanguage = MonacoLanguage("spec-ini", List(".ini"), MonacoLanguage.monarch(
    raw"""{ "tokenizer": { "root": [["^\\[.*\\]$$", "type"], ["[a-z]+", { "cases": { "$word": "keyword", "@default": "" } }]] } }"""),
    MonacoLanguageConfiguration(lineComment = Some(";"), wordPattern = Some("[a-z]+")))

  private def registered(guest: FakeGuest): List[Json] =
    fx(guest.calls.filter(c => c._1.startsWith("languages.") && Wire.string(c._2, "languageId") == "spec-ini").map(_._2))

  "A language of the app's" should {
    "reach a Monaco there is and one that loads later, take the place of one before it, and go" in {
      val guest = fx(new FakeGuest("spec-language", (_, _) => Some(Null)))
      val bridge = fx(Monaco.bridge(guest))
      fx(bridge.attach(guest))
      eventually()(bridge.isReady) shouldBe true
      fx(guest.calls.exists(c => c._1 == "languages.register" && Wire.string(c._2, "languageId") == "blood")) shouldBe true
      val first = fx(MonacoLanguages.registerLanguage(ini("a")))
      val second = fx(MonacoLanguages.registerLanguage(ini("b")))
      eventually()(second.isCompleted) shouldBe true
      registered(guest) should have size 2
      val later = fx(new FakeGuest("spec-language-2", (_, _) => Some(Null)))
      val other = fx(Monaco.bridge(later))
      fx(other.attach(later))
      eventually()(other.isReady) shouldBe true
      registered(later) shouldBe List(ini("b").toJson)
      // the first one's end leaves the second there
      fx(first.value.get.get.dispose())
      registered(guest) should have size 2
      fx(second.value.get.get.dispose())
      fx(guest.methods.last) shouldBe "languages.unregister"
      fx(bridge.close())
      fx(other.close())
    }

    "not keep Monaco from loading where it does not take the language" in {
      val added = fx(MonacoLanguages.registerLanguage(ini("a")))
      var guest: FakeGuest = null
      guest = fx(new FakeGuest("spec-language-3", (m, a) =>
        if (m == "languages.register" && Wire.string(a, "languageId") == "spec-ini") {
          guest.say("_return", obj("callId" -> str(guest.ids.last), "error" -> str("no tokenizer")))
          None
        }
        else Some(Null)))
      val bridge = fx(Monaco.bridge(guest))
      fx(bridge.attach(guest))
      eventually()(bridge.isReady) shouldBe true
      fx(added.value.get.get.dispose())
      fx(bridge.close())
    }

    "say its configuration as VS Code's file does, a whole file taken as it is" in {
      BloodLanguage.language.configuration.toJson shouldBe Wire.parse("""{
        "comments": { "lineComment": "//" },
        "brackets": [["(", ")"], ["[", "]"], ["{", "}"]],
        "autoClosingPairs": [{ "open": "(", "close": ")" }, { "open": "[", "close": "]" }, { "open": "{", "close": "}" },
          { "open": "\"", "close": "\"", "notIn": ["string"] }],
        "surroundingPairs": [{ "open": "(", "close": ")" }, { "open": "[", "close": "]" }, { "open": "{", "close": "}" },
          { "open": "\"", "close": "\"" }],
        "indentationRules": { "increaseIndentPattern": "\\{\\s*$", "decreaseIndentPattern": "^\\s*\\}" } }""")
      val file = """{ "comments": { "blockComment": ["(*", "*)"] }, "folding": { "markers": { "start": "a", "end": "b" } } }"""
      MonacoLanguageConfiguration.fromJson(file).toJson shouldBe Wire.parse(file)
    }

    "be read by Monaco as it says, and Blood with it" in {
      val controller = fx(MonacoController(initialValue = "let a = 1", language = "blood"))
      val editor = fx {
        val e = new MonacoEditor(controller)
        e.size.width @= 600.0
        e.size.height @= 400.0
        ui.children += e
        e
      }
      withClue("Monaco loaded and the editor was made: ") {
        eventually(120.0)(controller.isAttached) shouldBe true
      }
      val bridge = fx(Monaco.live.find(_.controllers.values.exists(_ eq controller)).get)
      def tokens(language: String, text: String): List[String] = {
        val answer = fx(bridge.call("languages.tokenize", obj("languageId" -> str(language), "text" -> str(text))))
        eventually(10.0)(answer.isCompleted) shouldBe true
        val lines = text.split("\n", -1).toList
        answer.value.get.get.asVector.toList.zip(lines).flatMap { case (line, words) =>
          val starts = line.asVector.toList.map(t => t.asVector(0).asInt -> t.asVector(1).asString)
          starts.zip(starts.map(_._1).drop(1) :+ words.length).collect {
            case ((from, kind), to) if kind.nonEmpty && !kind.startsWith("source") => kind.takeWhile(_ != '.') + ":" + words.substring(from, to)
          }
        }
      }
      def coloured(text: String): List[String] = tokens("blood", text).filterNot(t =>
        t.startsWith("identifier") || t.startsWith("delimiter") || t.startsWith("operator"))
      coloured("@derive(Eq) pub fn f() -> u64 fails { E } // x") shouldBe List("annotation:@derive", "type:Eq", "keyword:pub",
        "keyword:fn", "type:u64", "keyword:fails", "type:E", "comment:// x")
      coloured("\"a ${b { 1 }} $n $$\" r#\"q\" $n\"# 2") shouldBe List("string:\"a ", "number:1", "string: ", "variable:$n",
        "string: ", "string:$$", "string:\"", "string:r#\"q\" $n\"#", "number:2")
      coloured("\"\"\"\n \"q\" \"\"\" x\n \"\"\" let") shouldBe List("string:\"\"\"", "string: \"q\" \"\"\" x",
        "string: \"\"\"", "keyword:let")
      coloured("if all { all { x.type } }") shouldBe List("keyword:if", "keyword:all")
      val added = fx(MonacoLanguages.registerLanguage(ini("on")))
      eventually(10.0)(added.isCompleted) shouldBe true
      tokens("spec-ini", "[top]\non off") shouldBe List("type:[top]", "keyword:on")
      val gone = fx(added.value.get.get.dispose())
      eventually(10.0)(gone.isCompleted) shouldBe true
      tokens("spec-ini", "on") shouldBe Nil
      // a tokenizer Monaco does not take is said so
      val wrong = fx(MonacoLanguages.registerLanguage(MonacoLanguage("spec-wrong", tokens = MonacoLanguage.monarch("{}"))))
      eventually(10.0)(wrong.isCompleted) shouldBe true
      wrong.value.get.isFailure shouldBe true
      fx(editor.dispose())
      fx(controller.dispose())
    }
  }
}
