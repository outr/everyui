package everyui.qt

import everyui.component.TextView
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Words reach the layer as the UTF-8 `getBytes` makes of them, encoded straight into the call's room (`Abi`'s C strings
  * on Scala Native, `Frame.str` on the JVM) rather than through `getBytes`, whose encoder cost 4.8 KB of Scala Native's
  * heap a call: ASCII, two-, three- and four-byte letters, right-to-left words, an emoji with a joiner, and an unpaired
  * surrogate as "?", as `getBytes` has it, read back from the node as they were sent. On both editions. */
class QtWordsSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  "Words sent to the layer" should {
    "come back as UTF-8 made them" in {
      val view = new TextView
      everyui.ui.children += view
      try {
        val samples = List("", "plain words", "café crème", "✓ done → next", "مرحبا بكم", "שלום", "日本語の文",
          "😀 and 👨‍💻", "x" * 5000)
        samples.foreach { s =>
          view.content @= s
          view.node.getText() shouldBe s
        }
        // an unpaired surrogate, as getBytes writes it
        val lone = "a\ud83db\ude00c"
        view.content @= lone
        view.node.getText() shouldBe new String(lone.getBytes("UTF-8"), "UTF-8")
      } finally {
        everyui.ui.children -= view
        view.dispose()
      }
    }
  }
}
