package everyui.motion

import everyui.FxSpec
import everyui.access.Access
import everyui.component.TextView
import everyui.component.types.Semantics
import everyui.text.TextRun

/** Words scrambled in (`Reveal`): its letters settle from the first to the last, each scrambled one of its own script,
  * case and about its width, spaces and line breaks where they were, the same step giving the same letters; code and
  * marked runs stay; a cue is played once, by the first view that takes it; with less motion asked for the words show
  * at once; and whatever reads the screen has the real words throughout, the scramble only on the node, which shows
  * the real words again once it has settled. */
class RevealSpec extends FxSpec {
  private val words = "Hello there, World 42"

  // every scrambled letter of `real` over a few steps, beside the letter it stands for
  private def scrambles(real: String): List[(Char, Char)] = {
    var out: List[(Char, Char)] = Nil
    var step = 0
    while (step < 40) {
      val s = Reveal.scrambled(real, 0, step, 7)
      var i = 0
      while (i < real.length) {
        out = (real.charAt(i), s.charAt(i)) :: out
        i += 1
      }
      step += 1
    }
    out
  }

  "Reveal's letters" should {
    "settle from none at the start to all at the end, in order" in {
      Reveal.settledAt(10, 0.0) shouldBe 0
      Reveal.settledAt(10, -1.0) shouldBe 0
      Reveal.settledAt(10, 0.5) shouldBe 5
      Reveal.settledAt(10, 1.0) shouldBe 10
      Reveal.settledAt(10, 2.0) shouldBe 10
      val seen = (0 to 100).map(p => Reveal.settledAt(37, p / 100.0))
      seen.zip(seen.tail).forall(p => p._1 <= p._2) shouldBe true
    }
    "keep the settled letters real and scramble the rest, letter for letter" in {
      var settled = 0
      while (settled <= words.length) {
        val s = Reveal.scrambled(words, settled, 3, 11)
        s.length shouldBe words.length
        s.substring(0, settled) shouldBe words.substring(0, settled)
        settled += 1
      }
      Reveal.scrambled(words, words.length, 3, 11) shouldBe words
      (0 until 10).map(step => Reveal.scrambled("abcdefgh", 0, step, 1)).exists(_ != "abcdefgh") shouldBe true
    }
    "be the same for the same step, and change from step to step" in {
      Reveal.scrambled(words, 2, 5, 9) shouldBe Reveal.scrambled(words, 2, 5, 9)
      (1 until 10).map(step => Reveal.scrambled(words, 0, step, 9)).distinct.size should be > 1
    }
    "keep spaces, line breaks, punctuation and emoji where they are" in {
      val real = "one two\nthree,\tfour! 🙂 — «ok»"
      val s = Reveal.scrambled(real, 0, 4, 2)
      s.length shouldBe real.length
      var i = 0
      while (i < real.length) {
        val c = real.charAt(i)
        if (!c.isLetterOrDigit) s.charAt(i) shouldBe c
        i += 1
      }
    }
    "keep each letter to its script, its case and about its width" in {
      def in(from: String)(c: Char): Boolean = from.indexOf(c) >= 0
      scrambles("abcdeghknopqsuvxyz").foreach(p => in("abcdeghknopqsuvxyz")(p._2) shouldBe true)
      scrambles("fijlrt").foreach(p => in("fijlrt")(p._2) shouldBe true)
      scrambles("mw").foreach(p => in("mw")(p._2) shouldBe true)
      scrambles("ABCDEFGHKLNOPQRSTUVXYZ").foreach(p => in("ABCDEFGHKLNOPQRSTUVXYZ")(p._2) shouldBe true)
      scrambles("IJMW").foreach { p =>
        if (p._1 == 'I' || p._1 == 'J') in("IJ")(p._2) shouldBe true else in("MW")(p._2) shouldBe true
      }
      scrambles("0123456789").foreach(p => p._2.isDigit shouldBe true)
      scrambles("éÉłŁ").foreach(p => (p._2.isUpper == p._1.isUpper && p._2.isLetter) shouldBe true)
      scrambles("Привет МИР").foreach { p =>
        if (p._1 == ' ') p._2 shouldBe ' '
        else if (p._1.isUpper) (p._2 >= 'А' && p._2 <= 'Я') shouldBe true
        else (p._2 >= 'а' && p._2 <= 'я') shouldBe true
      }
      scrambles("Ωμέγα").foreach(p => Character.UnicodeScript.of(p._2.toInt) shouldBe Character.UnicodeScript.GREEK)
      scrambles("שלום").foreach(p => Character.UnicodeScript.of(p._2.toInt) shouldBe Character.UnicodeScript.HEBREW)
      scrambles("ひらがなカタカナ").foreach(p =>
        Character.UnicodeScript.of(p._2.toInt) shouldBe Character.UnicodeScript.of(p._1.toInt))
      scrambles("한국어").foreach(p => (p._2 >= '가' && p._2 <= '힣') shouldBe true)
      scrambles("漢字").foreach(p => Character.UnicodeScript.of(p._2.toInt) shouldBe Character.UnicodeScript.HAN)
      // Greek capitals never land in the gap at U+03A2
      scrambles("ΑΒΓΔ").foreach(p => p._2 should not be '΢')
    }
    "scramble runs' words across them, but not code, marks or pictures" in {
      val runs = List(TextRun("Read "), TextRun("the docs", href = "https://everyui.com"),
        TextRun(" or "), TextRun("run()", background = "#eee"), TextRun(" now"))
      Reveal.lengthOf(runs) shouldBe runs.map(_.text.length).sum
      val s = Reveal.scrambledRuns(runs, 2, 6, 3)
      s.map(_.text.length) shouldBe runs.map(_.text.length)
      s.map(_.href) shouldBe runs.map(_.href)
      s(3) shouldBe runs(3)
      s.head.text.substring(0, 2) shouldBe "Re"
      // settled past a run, it is as it was; all settled, all are
      Reveal.scrambledRuns(runs, 6, 6, 3).head shouldBe runs.head
      Reveal.scrambledRuns(runs, Reveal.lengthOf(runs), 6, 3) shouldBe runs
    }
  }

  "A RevealCue" should {
    "be taken once it is played, and only once" in {
      val cue = new RevealCue
      cue.take() shouldBe None
      cue.played shouldBe false
      cue.play(0.8)
      cue.take() shouldBe Some(0.8)
      cue.played shouldBe true
      cue.take() shouldBe None
      cue.play()
      cue.take() shouldBe None
    }
    "play nothing once skipped" in {
      val cue = new RevealCue
      cue.skip()
      cue.play()
      cue.take() shouldBe None
      cue.played shouldBe true
    }
    "tell what draws it as it is played" in {
      val cue = new RevealCue
      var told = 0
      cue.heard = Some(() => told += 1)
      cue.play()
      told shouldBe 1
    }
  }

  "Words scrambled in" should {
    "show at once with less motion asked for" in {
      onStage()
      try {
        val shown = fx {
          ReduceMotion.on @= true
          val v = disposedAfter(TextView(words))
          Reveal.scramble(v)
          (v.node.getText(), v.semantics())
        }
        shown shouldBe ((words, Semantics.Plain))
      } finally {
        fx(ReduceMotion.on @= false)
        offStage()
      }
    }
    "draw a scramble with the real words for whatever reads them, then settle to the real words" in {
      onStage()
      try {
        fx(ReduceMotion.on @= false)
        val v = fx(disposedAfter(TextView(words)))
        val first = fx {
          v.scrambleIn(2.0)
          (v.node.getText(), v.content(), Access.nameOf(v), v.semantics().label)
        }
        first._1.length shouldBe words.length
        first._1 should not be words
        first._2 shouldBe words
        first._3 shouldBe words
        first._4 shouldBe words
        // measured as the real words, the scramble drawn again after the read
        val measured = fx {
          v.measured.readNow()
          (v.node.getText() != words, v.measured.width() > 0.0)
        }
        measured._1 shouldBe true
        eventually(v.node.getText() == words && v.semantics() == Semantics.Plain) shouldBe true
        fx(v.revealedBy) shouldBe null
      } finally offStage()
    }
    "play a cue once: a view made again for the same data shows the words as they are" in {
      onStage()
      try {
        fx(ReduceMotion.on @= false)
        val cue = new RevealCue
        val texts = fx {
          cue.play(0.3)
          val a = disposedAfter(TextView(words))
          Reveal.scrambleOnce(a, cue)
          val b = disposedAfter(TextView(words))
          Reveal.scrambleOnce(b, cue)
          (a.node.getText(), b.node.getText())
        }
        texts._1 should not be words
        texts._2 shouldBe words
        cue.played shouldBe true
      } finally offStage()
    }
    "stop when taken apart as it plays" in {
      onStage()
      try {
        fx(ReduceMotion.on @= false)
        val v = fx(TextView(words))
        fx {
          v.scrambleIn(0.3)
          v.dispose()
        }
        // its frames end with nothing left to draw: nothing fails, nothing is settled on what was taken apart
        waiting(600L, 50L)(false) shouldBe false
        fx(v.revealedBy) should not be null
      } finally offStage()
    }
  }
}
