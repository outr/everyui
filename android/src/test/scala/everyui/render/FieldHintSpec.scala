package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The colour an empty field's hint has: its words', fainter. */
class FieldHintSpec extends AnyWordSpec with Matchers {
  "A field's hint" should {
    "be in the colour of its words, 55% as opaque" in {
      RenderNode.fainter(0xff1c1b1f) shouldBe 0x8c1c1b1f
      RenderNode.fainter(0x80ffffff) shouldBe 0x46ffffff
      RenderNode.fainter(0x00ffffff) shouldBe 0x00ffffff
    }
  }
}
