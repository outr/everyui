package everyui.markdown

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A paragraph's pieces (`MdBlock.Paragraph.pieces`, an `MdPieces`) as a growing paragraph streams in: the pieces up to
  * its last settled line end shared from one token to the next, in a store each settled line goes on the end of in
  * place; the pieces a token before handed out as they were; and a paragraph still matched and read as a `List` where
  * an app does so (`Paragraph(content)`, `content`, deprecated). */
@scala.annotation.nowarn("cat=deprecation")
class MdPiecesSpec extends AnyWordSpec with Matchers {
  private val long = (1 to 40).map(i => "Line " + i + " of the answer goes on with *some* words and `code` here.")
    .mkString("\n")

  private def paragraph(b: MdBlock): MdBlock.Paragraph = b match {
    case p: MdBlock.Paragraph => p
    case other => fail("not a paragraph: " + other)
  }

  "A streaming paragraph's pieces" should {
    "share what was settled before from one token to the next, and parse as the whole does" in {
      val stream = new MarkdownStream
      var before: MdBlock.Paragraph = null
      var shared = 0
      var k = 6
      while (k <= long.length) {
        stream.update(long.substring(0, k))
        val now = paragraph(stream.blocks.last)
        if (before != null && before.pieces.stored > 0 && (now.pieces.store eq before.pieces.store)) shared += 1
        now shouldBe paragraph(Markdown.parse(long.substring(0, k)).last)
        before = now
        k += 6
      }
      stream.update(long)
      paragraph(stream.blocks.last) shouldBe Markdown.parse(long).last
      // nearly every token: all but those before the first line settled and where a line end settles it
      shared should be > (long.length / 6) * 8 / 10
    }

    "leave the pieces a token before handed out as they were as more settle" in {
      val stream = new MarkdownStream
      stream.update(long.substring(0, long.indexOf("Line 10 ") + 8))
      val earlier = paragraph(stream.blocks.last)
      val listed = earlier.pieces.toList
      val size = earlier.pieces.size
      stream.update(long)
      earlier.pieces.size shouldBe size
      earlier.pieces.toList shouldBe listed
      (0 until size).map(i => earlier.pieces(i)).toList shouldBe listed
      earlier shouldBe paragraph(Markdown.parse(long.substring(0, long.indexOf("Line 10 ") + 8)).last)
    }

    "be read alike by index, in a walk, in slices and as a list" in {
      val stream = new MarkdownStream
      stream.update(long.substring(0, 300))
      stream.update(long.substring(0, long.length - 9))
      val p = paragraph(stream.blocks.last).pieces
      p.stored should be > 0
      p.tail should not be empty
      val all = p.toList
      all.size shouldBe p.size
      (0 until p.size).map(p(_)).toList shouldBe all
      val w = p.walk(0)
      val walked = List.newBuilder[MdInline]
      while (w.more) walked += w.next()
      walked.result() shouldBe all
      for (a <- List(0, 3, p.stored - 1, p.stored, p.stored + 1, p.size - 1); b <- List(a, a + 1, p.size, p.size + 3))
        withClue(s"$a until $b")(p.slice(a, b) shouldBe all.slice(a, b))
      val more = List(MdInline.Text(" more"))
      (p ++ more).toList shouldBe all ::: more
      p.toList shouldBe all
      // one settled from pieces that are not the store's newest gets a store of its own
      val first = p.settled(more)
      val second = p.settled(List(MdInline.Text(" other")))
      first.toList shouldBe all ::: more
      second.toList shouldBe all ::: List(MdInline.Text(" other"))
      (second.store eq first.store) shouldBe false
    }

    "be equal to a paragraph of the same pieces however it holds them" in {
      val stream = new MarkdownStream
      stream.update(long.substring(0, 200))
      stream.update(long)
      val streamed = paragraph(stream.blocks.last)
      val whole = MdBlock.Paragraph(streamed.pieces.toList)
      streamed shouldBe whole
      whole shouldBe streamed
      streamed.hashCode shouldBe whole.hashCode
      streamed should not be MdBlock.Paragraph(streamed.pieces.toList.init)
    }
  }

  "A paragraph matched as a List" should {
    "still give its pieces, and print as it did" in {
      val pieces = List(MdInline.Text("Some "), MdInline.Emphasis(List(MdInline.Text("words"))), MdInline.Text("."))
      val block: MdBlock = MdBlock.Paragraph(pieces)
      val got = block match {
        case MdBlock.Paragraph(content) => content
        case _ => Nil
      }
      got shouldBe pieces
      block.asInstanceOf[MdBlock.Paragraph].content shouldBe pieces
      block.toString shouldBe "Paragraph(" + pieces.toString + ")"
      Markdown.parse("Some *words*.") shouldBe List(block)
      (Markdown.parse("Some *words*.") match {
        case List(MdBlock.Paragraph(MdInline.Text(t) :: _)) => t
        case _ => ""
      }) shouldBe "Some "
    }
  }
}
