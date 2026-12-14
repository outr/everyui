package everyui.chat

import everyui.event.KeyEvent
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Enter with `enterSends` off, and in a rich composer's list or code block: a new line, Primary+Enter still sending,
  * everything else as it was. */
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

  "Enter in a list or a code block" should {
    "go on with it, and Primary+Enter send" in notMac {
      val in = ready.copy(inBlock = true)
      ComposerKeys.action(key("Enter"), in) shouldBe ComposerAction.Pass
      ComposerKeys.action(key("Enter", ctrl = true), in) shouldBe ComposerAction.Send
    }
  }
}
