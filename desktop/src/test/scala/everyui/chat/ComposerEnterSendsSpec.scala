package everyui.chat

import everyui.event.KeyEvent
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Enter with `enterSends` off: a new line, Primary+Enter still sending, everything else as it was; and in a rich
  * composer's list, quote or code block, Enter sending as anywhere and Shift+Enter going on with it (0.1.106). */
class ComposerEnterSendsSpec extends AnyWordSpec with Matchers {
  private def key(name: String, ctrl: Boolean = false, shift: Boolean = false, meta: Boolean = false): KeyEvent =
    KeyEvent(everyui.event.Keys.of(name), name, ctrl = ctrl, meta = meta, shift = shift, alt = false)

  // as the platform's primary is told, Ctrl here: the platform not a Mac
  private def notMac[T](f: => T): T = {
    val was = System.getProperty("os.name")
    System.setProperty("os.name", "Linux")
    try f finally System.setProperty("os.name", was)
  }

  private val ready = ComposerState(sendable = true)

  "Enter with enterSends off" should {
    "start a new line, and Primary+Enter send" in notMac {
      val off = ready.copy(enterSends = false)
      ComposerKeys.action(key("Enter"), off) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", shift = true), off) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", ctrl = true), off) shouldBe ComposerAction.Send
    }
    "still be kept while a reply comes, Primary+Enter too" in notMac {
      val off = ready.copy(enterSends = false, busy = true)
      ComposerKeys.action(key("Enter", ctrl = true), off) shouldBe ComposerAction.Hold
    }
    "send as before with it on" in notMac {
      ComposerKeys.action(key("Enter"), ready) shouldBe ComposerAction.Send
      ComposerKeys.action(key("Enter", ctrl = true), ready) shouldBe ComposerAction.Send
    }
  }

  "Enter in a list, a quote or a code block" should {
    "send, as it does anywhere, and Primary+Enter too (0.1.106)" in notMac {
      val in = ready.copy(inBlock = true)
      ComposerKeys.action(key("Enter"), in) shouldBe ComposerAction.Send
      ComposerKeys.action(key("Enter", ctrl = true), in) shouldBe ComposerAction.Send
    }
    "be kept while a reply comes, and queue where the composer queues" in notMac {
      ComposerKeys.action(key("Enter"), ready.copy(inBlock = true, busy = true)) shouldBe ComposerAction.Hold
      ComposerKeys.action(key("Enter"), ready.copy(inBlock = true, busy = true, queueing = true)) shouldBe
        ComposerAction.Send
    }
    "take the lit completion, and be the input method's while it composes" in notMac {
      ComposerKeys.action(key("Enter"), ready.copy(inBlock = true, completing = true)) shouldBe ComposerAction.Complete
      ComposerKeys.action(key("Enter"), ready.copy(inBlock = true), composing = true) shouldBe ComposerAction.Pass
    }
  }

  "Shift+Enter" should {
    "go on with a list, a quote or a code block where Enter sends (0.1.106)" in notMac {
      val in = ready.copy(inBlock = true)
      ComposerKeys.action(key("Enter", shift = true), in) shouldBe ComposerAction.GoOn
      // while a reply comes too: the field is still written in
      ComposerKeys.action(key("Enter", shift = true), in.copy(busy = true)) shouldBe ComposerAction.GoOn
    }
    "stay a new line outside one" in notMac {
      ComposerKeys.action(key("Enter", shift = true), ready) shouldBe ComposerAction.Pass
    }
    "stay the field's where Enter does not send: enterSends off, or a keyboard on the screen" in notMac {
      val off = ready.copy(inBlock = true, enterSends = false)
      ComposerKeys.action(key("Enter"), off) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", shift = true), off) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", ctrl = true), off) shouldBe ComposerAction.Send
      val touch = ready.copy(inBlock = true, touch = true)
      ComposerKeys.action(key("Enter"), touch) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", shift = true), touch) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", ctrl = true), touch) shouldBe ComposerAction.Send
    }
    "be the input method's while it composes" in notMac {
      ComposerKeys.action(key("Enter", shift = true), ready.copy(inBlock = true), composing = true) shouldBe
        ComposerAction.Pass
    }
  }
}
