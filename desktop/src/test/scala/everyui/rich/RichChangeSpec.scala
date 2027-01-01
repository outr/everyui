package everyui.rich

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a rich document's surface is told of a change (`RichChange`): the blocks that differ alone, and from them the
  * document it makes. */
class RichChangeSpec extends AnyWordSpec with Matchers {
  private val doc = RichDoc.fromMarkdown("# Plan\n\nOne\n\n- a\n- b\n- b\n\n> said")

  private def made(before: Vector[RichBlock], c: RichChange): Vector[RichBlock] =
    before.patch(c.from, c.blocks, c.removed)

  "A change between two documents" should {
    "be nothing where they are the same" in {
      val c = RichChange.between(doc.blocks, RichDoc.fromMarkdown(doc.markdown).blocks)
      c.removed should be(0)
      c.blocks should be(Vector.empty)
    }
    "be the one block typed in" in {
      val next = doc.typed(RichRange.at(RichPos(1, 3)), "!", Set.empty)._1
      RichChange.between(doc.blocks, next.blocks) should be(RichChange(1, 1, Vector(next.blocks(1))))
    }
    "be both halves of a block split, and the one a join leaves" in {
      val split = doc.split(RichRange.at(RichPos(1, 1)))._1
      val c = RichChange.between(doc.blocks, split.blocks)
      (c.from, c.removed, c.blocks.length) should be((1, 1, 2))
      made(doc.blocks, c) should be(split.blocks)
      val back = RichChange.between(split.blocks, doc.blocks)
      (back.from, back.removed, back.blocks.length) should be((1, 2, 1))
      made(split.blocks, back) should be(doc.blocks)
    }
    "count a block among others like it once" in {
      // one of the two items "b" gone: what is before and after it never overlap
      val fewer = RichDoc(doc.blocks.patch(3, Vector.empty, 1))
      val c = RichChange.between(doc.blocks, fewer.blocks)
      c.removed should be(1)
      c.blocks should be(Vector.empty)
      made(doc.blocks, c) should be(fewer.blocks)
      made(fewer.blocks, RichChange.between(fewer.blocks, doc.blocks)) should be(doc.blocks)
    }
    "be all of it from nothing" in {
      val c = RichChange.between(RichDoc.empty.blocks, doc.blocks)
      made(RichDoc.empty.blocks, c) should be(doc.blocks)
    }
  }
}
