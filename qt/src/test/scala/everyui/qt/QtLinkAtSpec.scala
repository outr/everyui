package everyui.qt

import everyui.component.RichText
import everyui.markdown.MarkdownView
import everyui.render.{Nodes, RenderNode}
import everyui.text.{TextLink, TextRun}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** The link under the pointer on the Qt backend (`RichText.linkAt`, `MarkdownView.linkAt`, through the layer's
  * `eui_run_at`): each link along a line and none between them, a link wrapped over lines found on each with all its
  * words, and a Markdown view's links found where they are drawn. */
class QtLinkAtSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val docs = "https://docs.example.com/guide"
  private val site = "https://b.example.com"

  // a white page in the window, what `fill` puts on it, and the page let go after `check`
  private def page[T](fill: RenderNode => T)(check: T => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val p = Nodes.container()
    p.setWidth(800.0)
    p.setHeight(600.0)
    p.setBackgroundColor("#ffffff")
    val made = fill(p)
    QtLayerSpec.rootNode.append(p)
    Abi.eui_test_pump(50.0)
    try check(made)
    finally p.dispose()
  }

  // the links found at every point of a box `w` by `h`, `step` apart: (x, y, link)
  private def scan(w: Double, h: Double, step: Int)(at: (Double, Double) => Option[TextLink]): Vector[(Double, Double, TextLink)] =
    (for {
      y <- 0 until h.toInt by step
      x <- 0 until w.toInt by step
      l <- at(x.toDouble, y.toDouble)
    } yield (x.toDouble, y.toDouble, l)).toVector

  // `xs` with each run of the same value taken as one
  private def runsOf[T](xs: Seq[T]): List[T] = xs.foldLeft(List.empty[T])((out, x) =>
    if (out.nonEmpty && out.last == x) out else out :+ x)

  private def paragraph(p: RenderNode, width: Double, runs: List[TextRun]): RichText = {
    val text = RichText(runs, width)
    text.position.left @= 20.0
    text.position.top @= 20.0
    p.append(text.node)
    text
  }

  "A RichText on Qt" should {
    "find each link along its line, and none before, between or after them" in page(p =>
      paragraph(p, 600.0, List(TextRun("See "), TextRun("the docs", href = docs), TextRun(" and "),
        TextRun("the site", href = site), TextRun(" today.")))) { text =>
      val middle = text.size.height() / 2.0
      val along = (0 until 600 by 2).map(x => text.linkAt(x.toDouble, middle).map(_.href))
      runsOf(along) shouldBe List(None, Some(docs), None, Some(site), None)
      (0 until 600 by 2).flatMap(x => text.linkAt(x.toDouble, middle)).distinct shouldBe
        Vector(TextLink(docs, "the docs"), TextLink(site, "the site"))
      text.linkAt(100.0, text.size.height() + 10.0) shouldBe None
    }
    "find a link wrapped over lines on each of them, all its words at once" in {
      val words = "a link long enough to wrap over several lines of this paragraph"
      page(p => paragraph(p, 140.0, List(TextRun("Go "), TextRun(words, href = docs)))) { text =>
        val found = scan(text.size.width(), text.size.height(), 3)(text.linkAt)
        found.map(_._3).distinct shouldBe Vector(TextLink(docs, words))
        (found.map(_._2).max - found.map(_._2).min) should be > 16.0
        text.linkAt(2.0, found.map(_._2).min) shouldBe None
      }
    }
  }

  "A MarkdownView on Qt" should {
    "find the links of its paragraphs and lists, and nothing in words with none" in page { p =>
      val md = new MarkdownView("Read [the docs](" + docs + ") now.\n\n- item [one](https://one.example.com)\n\n" +
        "No links in these words at all.")
      md.position.left @= 20.0
      md.position.top @= 20.0
      md.size.width @= 500.0
      p.append(md.node)
      md
    } { md =>
      Abi.eui_test_pump(50.0)
      val found = scan(md.size.width(), md.size.height(), 3)(md.linkAt)
      found.map(_._3.href).toSet shouldBe Set(docs, "https://one.example.com")
      found.find(_._3.href == docs).map(_._3.text) shouldBe Some("the docs")
      found.exists(_._2 > md.size.height() - 12.0) shouldBe false
    }
  }
}
