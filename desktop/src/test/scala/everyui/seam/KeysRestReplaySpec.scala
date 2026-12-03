package everyui.seam

import everyui.chat.{ChatEntry, Participant, QuickReplies, QuickReply, Transcript}
import everyui.component.{Component, Container, Modal, SectionCard}
import everyui.event.{KeyEvent, Keys as KeyNames}
import everyui.focus.Focus
import everyui.keymap.Chord
import everyui.slider.{RangeSlider, SliderKey}
import everyui.text.CompletionList
import everyui.{FxSpec, ui}
import reactify.*

/** The apps' requests on the rest of the kinds' keys done app-side through `Keys`, EveryUI changing no code: Voidcraft's
  * complexity panel (ComplexityMenu, a RangeSlider whose keys it worked by hand), its command field's completions (Tab
  * completes, Enter runs), its chat's answers by number, and TheStreams' season accordion (a hand-made header with
  * Enter and Space by hand, now a SectionCard with a key of the app's beside its own). */
class KeysRestReplaySpec extends FxSpec {
  private def ev(name: String): KeyEvent = KeyEvent(KeyNames.of(name), name, false, false, false, false)
  private def press(name: String): Boolean = fx(Focus.handBack(name))

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      Focus.focused @= None
      c.position.left @= 40.0
      c.position.top @= 40.0
      ui.children += c
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
  }

  "Voidcraft's complexity panel (ComplexityMenu, a RangeSlider in a panel of its own)" should {
    "close on Escape from either thumb, OK still going between them, by the range's keys alone" in {
      val (lo, hi) = (Var(1.0), Var(4.0))
      var closed = 0
      val range = fx(new RangeSlider(lo, hi, 0.0, 5.0, step = 1.0))
      fx(range.keys.add(new KeyCommand[SliderKey]("complexity.close", () => "Close", List(Chord("Escape")),
        _ => Some(() => closed += 1))))
      onScreen(range) {
        fx(range.startThumb.focus())
        press("ArrowRight") shouldBe true
        lo() shouldBe 2.0
        press("Escape") shouldBe true
        closed shouldBe 1
        press("Enter") shouldBe true
        fx(Focus.focused().exists(_ eq range.endThumb)) shouldBe true
        press("Escape") shouldBe true
        closed shouldBe 2
        // another range is as EveryUI made it
        val other = fx(new RangeSlider(Var(1.0), Var(2.0)))
        fx(other.keys.find(ev("Escape"), null)) shouldBe None
      }
    }
  }

  "Voidcraft's command field (completions: Tab completes, Enter runs the command)" should {
    "rebind its lists' Choose to Tab alone, app-wide, Enter going on to run" in {
      var did = List.empty[String]
      val list = new CompletionList {
        def lightNext(): Unit = ()
        def lightPrevious(): Unit = ()
        def chooseLit(): Unit = did = did :+ "completed"
        def close(): Unit = ()
        def removeLit: Option[() => Unit] = None
      }
      fx(CompletionList.keys.rebind("completion.choose", Chord("Tab")))
      try {
        fx(CompletionList.keys.find(ev("Enter"), list)) shouldBe None
        fx(CompletionList.keys.find(ev("Tab"), list).foreach(f => f()))
        did shouldBe List("completed")
      } finally fx(CompletionList.keys.reset("completion.choose"))
    }
  }

  "Voidcraft's chat answers by number (1 to 9 press the nth answer, in one transcript)" should {
    "be a command on the transcript's answers' keys, the chips' Space and Escape kept" in {
      val ada = Participant("u-ada", "Ada")
      var said = List.empty[String]
      val m = ChatEntry.message("m1", ada, self = false, "Which?", replies = List(
        QuickReply("One", () => said = said :+ "one"), QuickReply("Two", () => said = said :+ "two")))
      val t = fx {
        val t = new Transcript(Var(Vector[ChatEntry](m)))
        t.size.width @= 800.0
        t.size.height @= 600.0
        t
      }
      fx(t.replyKeys.add(new KeyCommand[QuickReplies.KeyCtx]("reply.second", () => "Second", List(Chord("2")),
        c => c.replies.all.lift(1).map(chip => () => chip.choose()))))
      onScreen(t) {
        def under(c: Component): Vector[Component] = c +: c.childComponents.toVector.flatMap(under)
        def chips = under(t).collect { case c: everyui.chat.QuickReplyChip => c }
        eventually(chips.nonEmpty) shouldBe true
        fx(chips.head.focus())
        press("2") shouldBe true
        said shouldBe List("two")
        press("Space") shouldBe true
        said shouldBe List("two", "one")
        press("Escape") shouldBe true
        fx(Focus.focused().exists(_ eq t.list)) shouldBe true
        // another transcript's chips take no number
        fx(QuickReplies.keys.find(ev("2"), new QuickReplies.KeyCtx(null, None, () => ()))) shouldBe None
      }
    }
  }

  "TheStreams' season accordion (TitleParts, Enter and Space by hand on a focusable header)" should {
    "be a SectionCard: Space folds it, and the app's Play on the header plays the season" in {
      var played = 0
      val card = fx {
        val c = new SectionCard(Var(false))
        c.title @= "Season 1"
        c.size.width @= 300.0
        c.keys.add(new KeyCommand[SectionCard]("season.play", () => "Play", List(Chord("MediaPlay")),
          _ => Some(() => played += 1)))
        c
      }
      onScreen(card) {
        fx(card.toggle.focus())
        press("Space")
        card.open() shouldBe true
        press("MediaPlay")
        played shouldBe 1
        press("Space")
        card.open() shouldBe false
      }
    }
  }
}
