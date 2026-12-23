package everyui.qt

import everyui.component.{Component, RichText}
import everyui.component.types.TextDirection
import everyui.markdown.{MarkdownView, Passage}
import everyui.render.{Nodes, RenderNode}
import everyui.text.TextRun
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** Where a Markdown view's passages are drawn on the Qt backend and which is under a point (`MarkdownView.passageBoxes`,
  * `passageAt`, through the layer's `eui_run_boxes`): a box a line, agreeing with the run the layer finds under each
  * point (`RenderNode.runAt`), past a slash in words (where the layer puts a joiner in), and in words read from the
  * right. */
class QtPassageSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // a view of `text` `width` wide in the window with `passages` marked, let go after `check`
  private def page(text: String, width: Double, passages: String*)(check: MarkdownView => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val p = Nodes.container()
    p.setWidth(800.0)
    p.setHeight(600.0)
    p.setBackgroundColor("#ffffff")
    val md = new MarkdownView(text, direction = TextDirection.Auto)
    md.position.left @= 20.0
    md.position.top @= 20.0
    md.size.width @= width
    md.passages @= passages.toVector.map(Passage(_))
    p.append(md.node)
    QtLayerSpec.rootNode.append(p)
    Abi.eui_test_pump(50.0)
    try check(md)
    finally {
      p.dispose()
      md.dispose()
    }
  }

  private def texts(c: Component): Vector[RichText] = c match {
    case r: RichText => Vector(r)
    case _ => c.childComponents.flatMap(texts)
  }
  // the run drawn at `x`, `y` of `md`, as the layer finds it under a point
  private def runAt(md: MarkdownView, x: Double, y: Double): Option[TextRun] = texts(md).flatMap(t =>
    t.node.runAt(x - (t.absoluteLeft - md.absoluteLeft), y - (t.absoluteTop - md.absoluteTop))).headOption

  // at every point `step` apart, a passage is found where the layer finds a marked run, in one of its boxes, and only
  // there (a point at the very edge of a letter aside)
  private def agrees(md: MarkdownView, step: Int): Unit = {
    val boxes = md.passageBoxes(0)
    val wrong = for {
      y <- 1 until md.size.height().toInt by step
      x <- 1 until md.size.width().toInt by step
      if !boxes.exists(b => math.abs(x - b.x) < 1.5 || math.abs(x - b.x - b.width) < 1.5 || math.abs(y - b.y) < 1.5 ||
        math.abs(y - b.y - b.height) < 1.5)
      marked = runAt(md, x.toDouble, y.toDouble).exists(_.mark.nonEmpty)
      in = boxes.exists(b => x >= b.x && x < b.x + b.width && y >= b.y && y < b.y + b.height)
      found = md.passageAt(x.toDouble, y.toDouble).contains(0)
      if marked != in || marked != found
    } yield (x, y, marked, in, found)
    wrong shouldBe Vector.empty
  }

  "A MarkdownView's passages on Qt" should {
    "have a box for each line they take, where the layer finds their letters" in page("Before it. Shall I move the *old* " +
      "rows with `migrate --all` before the release goes out to everyone? After it.\n\n- One more thing", 300.0,
      "Shall I move the old rows with `migrate --all` before the release goes out to everyone?") { md =>
      val boxes = md.passageBoxes(0)
      boxes.size should be > 1
      boxes.zip(boxes.drop(1)).foreach { case (a, b) => b.y should be > (a.y + a.height / 2.0) }
      boxes.head.x should be > 20.0
      boxes.foreach(b => b.x + b.width should be <= 301.0)
      agrees(md, 4)
      // and where they are at once as the width changes
      md.size.width @= 700.0
      md.passageBoxes(0).size should be < boxes.size
    }
    "be where their letters are past slashes, which the layer joins to what is after them" in page(
      "See ~/projects/open/everyui/shared/src and then these words here.", 700.0, "these words") { md =>
      md.passageBoxes(0).size shouldBe 1
      agrees(md, 2)
    }
    "end at the left where the words read from the right" in page("שלום לכולם האם להתחיל עכשיו או מחר", 600.0,
      "האם להתחיל") { md =>
      val boxes = md.passageBoxes(0)
      boxes.size shouldBe 1
      boxes.head.rightToLeft shouldBe true
      boxes.head.end shouldBe boxes.head.x
      boxes.head.x should be > 300.0
      agrees(md, 2)
    }
    "be none for a passage that is not there" in page("Some words.", 600.0, "Other words") { md =>
      md.passageBoxes(0) shouldBe Vector.empty
      md.passageAt(5.0, 8.0) shouldBe None
    }
  }
}
