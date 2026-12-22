package everyui.emoji

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Emoji made as words are typed (`Emoji.convertTyped`), the converter every field shares: each face becomes its emoji
  * as a space or a new line is typed after it, and nothing else does (not `B)`); a name as its closing colon is typed;
  * only where it stands alone as a word, never in code, a link or an address; a Backspace straight after puts back what
  * was typed, and that spot is not converted again, by typing or by sending; and a change the app makes converts
  * nothing, nor does a paste, whose words are never converted, by typing after them or by sending; words put in
  * several at a time but not pasted (an input method's commit) convert as typing does. */
class EmojiTypedSpec extends AnyWordSpec with Matchers {
  // `words` typed a character at a time at the caret of `from`, each change converted as a field converts it
  private def typed(words: String, from: EmojiTyped = EmojiTyped.none): EmojiTyped = {
    var state = from
    words.foreach { c =>
      val was = state.text
      val now = was.substring(0, state.caret) + c + was.substring(state.caret)
      state = Emoji.convertTyped(was, now, state.caret + 1, state)
    }
    state
  }

  // Backspace at the caret: the character before it taken away (both halves of one past the first plane)
  private def backspace(s: EmojiTyped): EmojiTyped = {
    val n = if (s.caret >= 2 && Character.isLowSurrogate(s.text.charAt(s.caret - 1))) 2 else 1
    val now = s.text.substring(0, s.caret - n) + s.text.substring(s.caret)
    Emoji.convertTyped(s.text, now, s.caret - n, s)
  }

  // `words` put in place of what the field holds by the app, the caret after them
  private def set(s: EmojiTyped, words: String, caret: Int): EmojiTyped =
    Emoji.convertTyped(s.text, words, caret, s, typed = false)

  // `words` pasted by the person over `from` to `to` (the caret, where they are the same), the caret after them
  private def paste(s: EmojiTyped, words: String, from: Int, to: Int = -1): EmojiTyped = {
    val end = if (to < 0) from else to
    val now = s.text.substring(0, from) + words + s.text.substring(end)
    Emoji.convertTyped(s.text, now, from + words.length, s, pasted = true)
  }

  "Typing a face" should {
    "make each face its emoji as a space is typed after it, the caret after the space" in {
      val faces = List(":)" -> "🙂", ":-)" -> "🙂", ";)" -> "😉", ";-)" -> "😉", ":(" -> "🙁", ":-(" -> "🙁", ":D" -> "😃",
        ":-D" -> "😃", ":P" -> "😛", ":p" -> "😛", ":-P" -> "😛", ":-p" -> "😛", ":O" -> "😮", ":o" -> "😮", ":-O" -> "😮",
        ":-o" -> "😮", ":'(" -> "😢", "<3" -> "❤️", "</3" -> "💔", ":|" -> "😐", ":-|" -> "😐", ":/" -> "😕", ":-/" -> "😕",
        "XD" -> "😆", "xD" -> "😆")
      faces.foreach { case (face, emoji) =>
        val s = typed(face + " ")
        withClue(face) {
          s.text shouldBe emoji + " "
          s.caret shouldBe emoji.length + 1
          s.converted shouldBe Some(EmojiConversion(0, face, emoji, " "))
        }
      }
      Emoji.faces.size shouldBe faces.size
      Emoji.face(":)") shouldBe Some("🙂")
      Emoji.face("B)") shouldBe None
    }
    "make it its emoji as a new line is typed after it" in {
      typed(":D\n").text shouldBe "😃\n"
      typed("ok\n<3\n").text shouldBe "ok\n❤️\n"
    }
    "make nothing else an emoji" in {
      List("B) ", "8) ", "xd ", ":] ", ":* ", "<\\3 ", ":0 ", ":-] ", ":\\ ", "XDD ").foreach { words =>
        withClue(words)(typed(words).text shouldBe words)
      }
    }
    "wait for a space or a new line" in {
      typed(":)").text shouldBe ":)"
      typed(":),").text shouldBe ":),"
      typed(":).").text shouldBe ":)."
      typed(":)\t").text shouldBe ":)\t"
      typed(":)").converted shouldBe None
    }
    "make a face its emoji only where it stands alone as a word" in {
      typed("hi :) ").text shouldBe "hi 🙂 "
      typed("ok\n:) ").text shouldBe "ok\n🙂 "
      typed("a:) ").text shouldBe "a:) "
      typed("x:D ").text shouldBe "x:D "
      typed(":)) ").text shouldBe ":)) "
      typed("(:) ").text shouldBe "(:) "
      typed("aXD ").text shouldBe "aXD "
      typed("XDD ").text shouldBe "XDD "
      typed("http://host ").text shouldBe "http://host "
      typed("std::vector ").text shouldBe "std::vector "
      typed("a:b ").text shouldBe "a:b "
      typed("http://x.com/:) ").text shouldBe "http://x.com/:) "
      // (a face that is also the start of an address or a path: only where it stands alone, as the others)
      typed("file://a ").text shouldBe "file://a "
      typed("a:/b ").text shouldBe "a:/b "
      typed("C:/ ").text shouldBe "C:/ "
      typed("x:/ ").text shouldBe "x:/ "
      typed("xDD ").text shouldBe "xDD "
      typed("so :/ ").text shouldBe "so 😕 "
      typed("wow :o ").text shouldBe "wow 😮 "
    }
    "make one typed before other words its emoji, the words after it kept" in {
      // (the space typed between the face and the words after it)
      val s = Emoji.convertTyped("hi :)there", "hi :) there", 6)
      s.text shouldBe "hi 🙂 there"
      s.caret shouldBe 6
    }
    "leave a face be where the space is typed beside one already there" in {
      Emoji.convertTyped(":) x", ":)  x", 3).text shouldBe ":)  x"
      Emoji.convertTyped("hi :) ", "hi :)  ", 7).text shouldBe "hi :)  "
    }
    "make one at the end of a line above another its emoji" in {
      Emoji.convertTyped("hi :)\nmore", "hi :) \nmore", 6).text shouldBe "hi 🙂 \nmore"
    }
    "make a face its emoji where a few keys come at once" in {
      Emoji.convertTyped("hi", "hi :) ", 6).text shouldBe "hi 🙂 "
    }
    "never make one in code" in {
      typed("` :) ").text shouldBe "` :) "
      typed("`a :) b` ").text shouldBe "`a :) b` "
      typed("`a` :) ").text shouldBe "`a` 🙂 "
      typed("```\n:) ").text shouldBe "```\n:) "
      typed("~~~\n:) ").text shouldBe "~~~\n:) "
      typed("```scala :) ").text shouldBe "```scala :) "
      typed("```\nx\n```\n:) ").text shouldBe "```\nx\n```\n🙂 "
      Emoji.convertTyped("`x :)y`", "`x :) y`", 6).text shouldBe "`x :) y`"
    }
    "never make one in a link or an address" in {
      Emoji.convertTyped("[see :)](https://x.com)", "[see :) ](https://x.com)", 8).text shouldBe "[see :) ](https://x.com)"
      Emoji.convertTyped("[a](https://x.com/ :))", "[a](https://x.com/ :) )", 21).text shouldBe "[a](https://x.com/ :) )"
      typed("[a](b) :) ").text shouldBe "[a](b) 🙂 "
      typed("see https://x.com/ :) ").text shouldBe "see https://x.com/ 🙂 "
    }
    "make nothing where faces are off" in {
      Emoji.convertTyped("hi :)", "hi :) ", 6, emoticons = false).text shouldBe "hi :) "
      Emoji.convertTyped(":tada", ":tada:", 6, emoticons = false).text shouldBe "🎉"
    }
  }

  "Typing an emoji's name" should {
    "make it the emoji as its closing colon is typed, the caret after it" in {
      val s = typed("Shipped :tada:")
      s.text shouldBe "Shipped 🎉"
      s.caret shouldBe "Shipped 🎉".length
      s.converted shouldBe Some(EmojiConversion(8, ":tada:", "🎉"))
      typed(":+1:").text shouldBe "👍"
      typed(":tada::tada:").text shouldBe "🎉🎉"
    }
    "leave a colon that closes no name, a time and an address" in {
      typed("no :nosuchname: here").text shouldBe "no :nosuchname: here"
      typed("at 12:30:45").text shouldBe "at 12:30:45"
      typed("http://host:smile:8080").text shouldBe "http://host:smile:8080"
      typed("https://x.com/:tada:").text shouldBe "https://x.com/:tada:"
      typed("www.x.com/:tada:").text shouldBe "www.x.com/:tada:"
    }
    "never make one in code" in {
      typed("`:tada:").text shouldBe "`:tada:"
      typed("```\n:tada:").text shouldBe "```\n:tada:"
      typed("`a` :tada:").text shouldBe "`a` 🎉"
    }
    "make nothing where names are off" in {
      Emoji.convertTyped(":tada", ":tada:", 6, emojiShortcodes = false).text shouldBe ":tada:"
      Emoji.convertTyped("hi :)", "hi :) ", 6, emojiShortcodes = false).text shouldBe "hi 🙂 "
    }
  }

  "A Backspace straight after one" should {
    "put back the face as it was typed, with its space, the caret after it" in {
      val s = typed("hi :) ")
      val b = backspace(s)
      b.text shouldBe "hi :) "
      b.caret shouldBe 6
      b.converted shouldBe None
      b.undone shouldBe Vector(EmojiConversion(3, ":)", "🙂", " "))
    }
    "put back the name as it was typed, colons and all" in {
      val b = backspace(typed("Shipped :tada:"))
      b.text shouldBe "Shipped :tada:"
      b.caret shouldBe "Shipped :tada:".length
      val plus = backspace(typed(":+1:"))
      plus.text shouldBe ":+1:"
      plus.caret shouldBe 4
      backspace(typed(":TADA:")).text shouldBe ":TADA:"
    }
    "put it back where only half of the emoji is taken" in {
      val s = typed(":tada:")
      Emoji.convertTyped(s.text, s.text.substring(0, 1), 1, s).text shouldBe ":tada:"
    }
    "put back nothing once something else was typed first" in {
      val s = typed("hi :) x")
      s.text shouldBe "hi 🙂 x"
      val once = backspace(s)
      once.text shouldBe "hi 🙂 "
      backspace(once).text shouldBe "hi 🙂"
      // and once the app changed the words
      val app = set(typed("hi :) "), "hi 🙂 !", 7)
      app.converted shouldBe None
      backspace(app).text shouldBe "hi 🙂 "
    }
  }

  "A spot taken back" should {
    "not be made an emoji again by more typing" in {
      val b = backspace(typed("hi :) "))
      typed("ok ", b).text shouldBe "hi :) ok "
      typed(" ", b).text shouldBe "hi :)  "
      // its space taken away and typed again
      val bare = backspace(b)
      bare.text shouldBe "hi :)"
      typed(" ", bare).text shouldBe "hi :) "
      typed("\n", bare).text shouldBe "hi :)\n"
    }
    "not be made an emoji as the words are sent" in {
      val bare = backspace(backspace(typed("hi :) ")))
      Emoji.convertSent(bare.text, bare) shouldBe "hi :)"
      Emoji.convertSent("hi :)") shouldBe "hi 🙂"
    }
    "not be made an emoji again where a name was taken back" in {
      val b = backspace(typed(":tada:"))
      typed(" ok", b).text shouldBe ":tada: ok"
    }
    "stay itself as the words before it change" in {
      val bare = backspace(backspace(typed("hi :) ")))
      val moved = set(bare, "oh hi :)", 8)
      moved.undone.map(_.at) shouldBe Vector(6)
      typed(" ", moved).text shouldBe "oh hi :) "
      Emoji.convertSent(moved.text, moved) shouldBe "oh hi :)"
      // and typed before it too
      val typedBefore = Emoji.convertTyped(bare.text, "a hi :)", 1, bare)
      typedBefore.undone.map(_.at) shouldBe Vector(5)
    }
    "be forgotten once it is changed itself" in {
      val bare = backspace(backspace(typed("hi :) ")))
      set(bare, "hi :(", 5).undone shouldBe Vector.empty
    }
    "leave other faces to be made" in {
      val b = backspace(typed("hi :) "))
      typed(";) ", b).text shouldBe "hi :) 😉 "
    }
  }

  "A change the app makes" should {
    "never be converted" in {
      Emoji.convertTyped("", "hi :) ", 6, typed = false).text shouldBe "hi :) "
      Emoji.convertTyped("", ":tada:", 6, typed = false).text shouldBe ":tada:"
      Emoji.convertTyped("hi :)", "hi :) ", 6, typed = false).text shouldBe "hi :) "
      Emoji.convertTyped(":tada", ":tada:", 6, typed = false).converted shouldBe None
    }
    "leave the caret where it says" in {
      Emoji.convertTyped("a", "ab", 2).caret shouldBe 2
      Emoji.convertTyped("ab", "a", 1).caret shouldBe 1
      Emoji.convertTyped("", "hello", 0, typed = false).caret shouldBe 0
    }
  }

  "Sending" should {
    "make a face the words end with its emoji" in {
      Emoji.convertSent("hi :)") shouldBe "hi 🙂"
      Emoji.convertSent(":D") shouldBe "😃"
      Emoji.convertSent("hi :) ") shouldBe "hi :) "
      Emoji.convertSent("hi B)") shouldBe "hi B)"
      Emoji.convertSent("a:)") shouldBe "a:)"
      Emoji.convertSent("`x :)") shouldBe "`x :)"
      Emoji.convertSent("```\n:)") shouldBe "```\n:)"
      Emoji.convertSent("") shouldBe ""
    }
  }

  "A paste" should {
    "never be converted, a face or a name it ends with left as it was written" in {
      val face = paste(EmojiTyped.none, "log :) ", 0)
      face.text shouldBe "log :) "
      face.converted shouldBe None
      face.pasted shouldBe Vector(PastedSpan(0, 7))
      paste(EmojiTyped.none, "Shipped :tada:", 0).text shouldBe "Shipped :tada:"
      // over what was chosen: what it put in is what was pasted
      val over = paste(typed("ab"), ":tada:", 1, 2)
      over.text shouldBe "a:tada:"
      over.pasted shouldBe Vector(PastedSpan(1, 6))
    }
    "leave what it put in as it is when a space or a colon is typed after it" in {
      val s = paste(EmojiTyped.none, "log :)", 0)
      typed(" ", s).text shouldBe "log :) "
      typed("\n", s).text shouldBe "log :)\n"
      val name = paste(EmojiTyped.none, "see :tada", 0)
      typed(":", name).text shouldBe "see :tada:"
      // a name begun by typing and ended by a paste, or begun by a paste and closed by typing
      val half = paste(typed("go :ta"), "da", 6)
      typed(":", half).text shouldBe "go :tada:"
    }
    "not be made an emoji as the words are sent, where a face typed after it is" in {
      val s = paste(EmojiTyped.none, "tail -f app.log :)", 0)
      Emoji.convertSent(s.text, s) shouldBe "tail -f app.log :)"
      val more = typed(" ok :)", s)
      more.text shouldBe "tail -f app.log :) ok :)"
      Emoji.convertSent(more.text, more) shouldBe "tail -f app.log :) ok 🙂"
    }
    "leave faces typed before it and after it to be made" in {
      val s = paste(typed("hi "), "see log", 3)
      typed(" :) ", s).text shouldBe "hi see log 🙂 "
      val before = typed(":) ", EmojiTyped.none)
      before.text shouldBe "🙂 "
      paste(before, ":(", before.caret).text shouldBe "🙂 :("
    }
    "follow the words as they change around it, and lose what is changed in it" in {
      val s = paste(EmojiTyped.none, ":) x", 0)
      // typed before it: moved on, and still not sent as an emoji
      val log = paste(EmojiTyped.none, "log :)", 0)
      val moved = Emoji.convertTyped(log.text, "a log :)", 2, log)
      moved.pasted shouldBe Vector(PastedSpan(2, 6))
      Emoji.convertSent(moved.text, moved) shouldBe "a log :)"
      // typed inside it: what is typed there is not pasted, what is either side of it still is
      val inside = Emoji.convertTyped(s.text, ":)y x", 3, s)
      inside.pasted shouldBe Vector(PastedSpan(0, 2), PastedSpan(3, 2))
      // the app's change over all of it: gone
      set(s, "new words", 9).pasted shouldBe Vector.empty
      // and a Backspace after a conversion beside it keeps it where it is
      val b = backspace(typed(" :) ", s))
      b.text shouldBe ":) x :) "
      b.pasted shouldBe Vector(PastedSpan(0, 4))
    }
    "be told from a key typed after a paste that did not land" in {
      Emoji.landed("ab", "aXYb", "XY") shouldBe true
      // (put in where the change could be found in more than one place, and found elsewhere)
      Emoji.landed("ab", "abab", "ba") shouldBe true
      // a field that takes new lines out of what is pasted, or cuts it short
      Emoji.landed("", "one two", "one\ntwo") shouldBe true
      Emoji.landed("", "one", "one two") shouldBe true
      Emoji.landed("log", "logx", "log") shouldBe false
      Emoji.landed("ab", "a", "XY") shouldBe false
      Emoji.landed("ab", "ab ", "XY") shouldBe false
    }
  }

  "Words put in several at a time, not pasted" should {
    "convert as typing does: an input method's commit, autocorrect" in {
      Emoji.convertTyped("hi", "hi :) ", 6).text shouldBe "hi 🙂 "
      Emoji.convertTyped("ok", "ok :tada:", 9).text shouldBe "ok 🎉"
      Emoji.convertTyped("hi", "hi :) ", 6).pasted shouldBe Vector.empty
    }
  }

  "Plain words" should {
    "be told from code, links and addresses" in {
      Emoji.plainAt("`code` x", 7) shouldBe true
      Emoji.plainAt("`co de`", 4) shouldBe false
      Emoji.plainAt("`co de", 4) shouldBe false
      Emoji.plainAt("`co\nde", 4) shouldBe true
      Emoji.plainAt("```\nx", 4) shouldBe false
      Emoji.plainAt("```\nx\n```\ny", 10) shouldBe true
      Emoji.plainAt("[a b](c)", 3) shouldBe false
      Emoji.plainAt("[a](b c)", 5) shouldBe false
      Emoji.plainAt("[a](b) c", 7) shouldBe true
      Emoji.plainAt("[a b", 3) shouldBe true
      Emoji.plainAt("https://x/:a:", 10) shouldBe false
      Emoji.plainAt("plain words", 6) shouldBe true
    }
  }
}
