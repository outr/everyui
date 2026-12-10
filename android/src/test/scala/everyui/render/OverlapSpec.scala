package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Whether a node seen through is faded a draw at a time, straight onto the screen at its own pixels, or in a layer of
  * its own size that the scaled root stretches (`Overlap`): a `MarkdownView` at 0.72 in Voidcraft's transcript drew its
  * words soft on a Pixel Fold, in a layer a third of the pixels it was shown at, while the words beside it at full
  * opacity were sharp. Words, and a column of them, say they do not overlap; what truly overlaps still does. */
class OverlapSpec extends AnyWordSpec with Matchers {
  import Overlap.{Ground, Overlaps}

  // boxes as (left, top, right, bottom), four to a box
  private def boxes(all: (Float, Float, Float, Float)*): Array[Float] =
    all.flatMap(b => List(b._1, b._2, b._3, b._4)).toArray

  "A text node" should {
    "not overlap itself, its code spans' wash under its letters and all, so it is faded without a layer" in {
      Overlap.overlaps(Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = false)) shouldBe false
      // words on a ground of their own are taken as words on a wash
      Overlap.overlaps(Overlap.text(grounded = true, outlined = false, shadowed = false, blurred = false)) shouldBe false
    }

    "overlap where its letters are drawn over an edge or a shadow of their own" in {
      Overlap.overlaps(Overlap.text(grounded = false, outlined = true, shadowed = false, blurred = false)) shouldBe true
      Overlap.overlaps(Overlap.text(grounded = false, outlined = false, shadowed = true, blurred = false)) shouldBe true
      Overlap.overlaps(Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = true)) shouldBe true
    }
  }

  "A group of words seen through" should {
    "not overlap: a Markdown column of paragraphs, each a column of lines, at 0.72" in {
      val words = Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = false)
      // a paragraph's three lines, each 20 tall, one under the other
      val lineBoxes = boxes((0f, 0f, 300f, 20f), (0f, 20f, 300f, 40f), (0f, 40f, 280f, 60f))
      val lines = Array(words, words, words)
      val paragraph = Overlap.group(ownGround = false, lines, 3, Overlap.crosses(lineBoxes, lines, 3, 1f))
      Overlap.overlaps(paragraph) shouldBe false
      // the view's paragraphs, 12 apart
      val blocks = Array(paragraph, paragraph)
      val blockBoxes = boxes((0f, 0f, 300f, 60f), (0f, 72f, 300f, 132f))
      Overlap.overlaps(Overlap.group(ownGround = false, blocks, 2, Overlap.crosses(blockBoxes, blocks, 2, 1f))) shouldBe false
    }

    "not overlap where one line's box reaches into the next, its font taller than its line" in {
      val words = Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = false)
      val kinds = Array(words, words)
      Overlap.crosses(boxes((0f, 0f, 300f, 24f), (0f, 20f, 300f, 44f)), kinds, 2, 1f) shouldBe false
    }

    "not overlap on a ground of its own: a code block's wash under its words" in {
      val words = Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = false)
      val kinds = Array(words, words)
      val crossed = Overlap.crosses(boxes((12f, 4f, 100f, 24f), (12f, 36f, 300f, 56f)), kinds, 2, 1f)
      Overlap.group(ownGround = true, kinds, 2, crossed) shouldBe Ground
    }
  }

  "A group that truly overlaps" should {
    "say so where a ground lies under another: a card on a panel, a picture on a fill" in {
      val card = Overlap.group(ownGround = true, Array.empty[Int], 0, crosses = false)
      card shouldBe Ground
      Overlap.overlaps(Overlap.group(ownGround = true, Array(card), 1, crosses = false)) shouldBe true
      Overlap.overlaps(Overlap.group(ownGround = true, Array(Overlap.picture(grounded = false, blurred = false)), 1,
        crosses = false)) shouldBe true
    }

    "say so where boxes with a ground cross: words over a picture" in {
      val words = Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = false)
      val kinds = Array(Overlap.picture(grounded = false, blurred = false), words)
      val crossed = Overlap.crosses(boxes((0f, 0f, 200f, 200f), (10f, 160f, 190f, 190f)), kinds, 2, 1f)
      crossed shouldBe true
      Overlap.overlaps(Overlap.group(ownGround = false, kinds, 2, crossed)) shouldBe true
    }

    "say so where anything it holds overlaps itself" in {
      val words = Overlap.text(grounded = false, outlined = false, shadowed = false, blurred = false)
      Overlap.overlaps(Overlap.group(ownGround = false, Array(words, Overlaps), 2, crosses = false)) shouldBe true
    }
  }

  "Crossing boxes" should {
    "be found out of order, and not where they only meet" in {
      val ground = Array(Ground, Ground, Ground)
      // the third starts above the second and runs into the first
      Overlap.crosses(boxes((0f, 0f, 100f, 50f), (0f, 200f, 100f, 250f), (50f, 40f, 150f, 90f)), ground, 3, 1f) shouldBe true
      // side by side, and one under the other, meeting at their edges
      Overlap.crosses(boxes((0f, 0f, 100f, 50f), (100f, 0f, 200f, 50f), (0f, 50f, 200f, 100f)), ground, 3, 1f) shouldBe false
      // a box with no room crosses nothing
      Overlap.crosses(boxes((0f, 0f, 100f, 50f), (10f, 10f, 10f, 40f)), ground.take(2), 2, 1f) shouldBe false
    }
  }
}
