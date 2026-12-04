package everyui.qt

import everyui.component.{Container, TextView}
import everyui.component.types.{Elide, TextOverflow, WhiteSpace}
import everyui.render.{Nodes, RenderNode}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Words cut to fit by the layer itself as it draws them (`RenderNode.setTextCut`; DESIGN.md: "Qt cuts words itself"):
  * a line held to `maxWidth` with its ellipsis at its end, start or middle, and wrapped words held to `maxLines`, cut by
  * Qt's own elision at the width they are drawn at. The words drawn, `elided`, the box they take, the same pixels as the
  * cut EveryUI measured before where the two cut alike, and a list of cut rows that has the program measure no words
  * (`eui_measure_text`), where each row's cut wrote and measured about ten tries. Offscreen, synchronous, as
  * QtLayerSpec. */
class QtTextCutSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val title = "A fairly long conversation title · 180 messages"
  private val path = "projects/open/everyui/qt/src/main/resources/scala-native/everyui_qt.cpp"
  private val synopsis = "A family trip becomes an unexpected adventure when the children find an old map in their " +
    "grandfather's attic and set out to find a treasure lost a hundred years ago."

  // the layer's counts: words laid out, the program's measures of words, and the words the layer cut
  private case class Counts(laid: Long, measured: Long, cut: Long)
  private def counts(): Counts = {
    val r = Abi.eui_text_report()
    def of(name: String): Long = (name + " ([0-9]+)").r.findFirstMatchIn(r).map(_.group(1).toLong).getOrElse(-1L)
    Counts(of("laid"), of("measured"), of("cut"))
  }

  // a line cut to `width` (none for 0), its limits set before its words, as a row's title is made
  private def made(words: String, width: Double, side: Elide = Elide.End): TextView = new TextView {
    textOverflow @= TextOverflow.Ellipsis
    elide @= side
    if (width > 0.0) maxWidth @= width
    font.family @= "Open Sans"
    font.size @= 13.0
    content @= words
  }
  // and in the app
  private def line(words: String, width: Double, side: Elide = Elide.End): TextView = {
    val view = made(words, width, side)
    everyui.ui.children += view
    view
  }
  private def gone(views: TextView*): Unit = views.foreach { v =>
    everyui.ui.children -= v
    v.dispose()
  }

  // the cut as EveryUI measured it before (TextView's `measureTo`): the most letters that fit with the ellipsis, each
  // try written and measured
  private def measuredCut(words: String, width: Double, side: Elide): String = {
    val n = Nodes.text()
    n.setFont("Open Sans", 400, 13.0)
    n.setText(words)
    val cut =
      if (n.getWidth() <= width) words
      else {
        var fewest = 0
        var most = words.length
        while (fewest < most) {
          val half = (fewest + most + 1) / 2
          n.setText(TextView.kept(words, half, side))
          if (n.getWidth() <= width) fewest = half else most = half - 1
        }
        TextView.kept(words, fewest, side)
      }
    n.dispose()
    cut
  }

  // `words` drawn by a node of their own in a white box, cut by the layer to `width` where it is above 0: the box's pixels
  private def drawn(words: String, width: Double): Array[Int] = {
    val box = Nodes.container()
    box.setWidth(320.0)
    box.setHeight(24.0)
    box.setBackgroundColor("#ffffff")
    val n: RenderNode = Nodes.text()
    n.setFont("Open Sans", 400, 13.0)
    n.setColor("#202020")
    n.setText(words)
    if (width > 0.0) n.setTextCut(width, 0, "end")
    box.append(n)
    var shot: Option[everyui.capture.SnapshotImage] = None
    everyui.render.SnapshotAccess.node(box, 1.0, s => shot = s)
    val size = new Array[Int](2)
    val pixels = Abi.eui_decode(shot.get.png, size)
    n.dispose()
    box.dispose()
    pixels
  }

  "A line held to its width" should {
    "be cut by the layer at its end, with the ellipsis, and say it was" in {
      val view = line(title, 120.0)
      try {
        view.elided() shouldBe true
        val words = view.node.drawnText()
        words should endWith("…")
        title should startWith(words.dropRight(1))
        view.node.getText() shouldBe title
        view.node.getWidth() should be <= 120.5
        view.node.getWidth() should be > 60.0
        // as EveryUI cut it before, to a letter (Qt measures the ellipsis apart from the letters before it)
        val before = measuredCut(title, 120.0, Elide.End)
        if (before != words) info("measured before: \"" + before + "\", the layer's: \"" + words + "\"")
        math.abs(before.length - words.length) should be <= 1
      } finally gone(view)
    }

    "be cut at its start, keeping its end, and in its middle, keeping both" in {
      val start = line(path, 160.0, Elide.Start)
      val middle = line(path, 160.0, Elide.Middle)
      try {
        start.elided() shouldBe true
        val s = start.node.drawnText()
        s should startWith("…")
        path should endWith(s.drop(1))
        start.node.getWidth() should be <= 160.5
        math.abs(measuredCut(path, 160.0, Elide.Start).length - s.length) should be <= 1
        middle.elided() shouldBe true
        val m = middle.node.drawnText()
        val at = m.indexOf('…')
        at should be > 0
        path should startWith(m.substring(0, at))
        path should endWith(m.substring(at + 1))
        middle.node.getWidth() should be <= 160.5
      } finally gone(start, middle)
    }

    "be drawn whole, and not elided, where it fits; and cut again as its limit changes" in {
      val view = line("Inbox", 200.0)
      try {
        view.elided() shouldBe false
        view.node.drawnText() shouldBe "Inbox"
        val whole = view.node.getWidth()
        view.maxWidth @= 20.0
        view.elided() shouldBe true
        view.node.drawnText() should endWith("…")
        view.node.getWidth() should be < whole
        view.maxWidth @= 300.0
        view.elided() shouldBe false
        view.node.drawnText() shouldBe "Inbox"
        view.node.getWidth() shouldBe whole
      } finally gone(view)
    }

    "be cut again as its words change" in {
      val view = line("Short", 120.0)
      try {
        view.elided() shouldBe false
        view.content @= title
        view.elided() shouldBe true
        title should startWith(view.node.drawnText().dropRight(1))
        view.content @= "Short again"
        view.elided() shouldBe false
        view.node.drawnText() shouldBe "Short again"
      } finally gone(view)
    }

    "draw the same pixels as the words EveryUI measured and cut before, where the two cut alike" in {
      val before = measuredCut(title, 120.0, Elide.End)
      val probe = Nodes.text()
      probe.setFont("Open Sans", 400, 13.0)
      probe.setText(title)
      probe.setTextCut(120.0, 0, "end")
      val layer = probe.drawnText()
      probe.dispose()
      if (layer == before) drawn(title, 120.0).sameElements(drawn(before, 0.0)) shouldBe true
      else info("cut apart: measured \"" + before + "\", the layer's \"" + layer + "\"")
    }
  }

  "Words that wrap, held to their lines" should {
    "be cut by the layer at the last line kept, back to a whole word, with the ellipsis" in {
      val view = new TextView {
        whiteSpace @= WhiteSpace.Normal
        maxLines @= 2
        font.family @= "Open Sans"
        font.size @= 14.0
        size.width @= 220.0
        content @= synopsis
      }
      everyui.ui.children += view
      // two lines of the same face at the same width, and the synopsis whole
      val two = Nodes.text()
      two.setFont("Open Sans", 400, 14.0)
      two.setWhiteSpace("normal")
      two.setWidth(220.0)
      two.setText("One\nTwo")
      val all = Nodes.text()
      all.setFont("Open Sans", 400, 14.0)
      all.setWhiteSpace("normal")
      all.setWidth(220.0)
      all.setText(synopsis)
      try {
        view.elided() shouldBe true
        val words = view.node.drawnText()
        words should endWith("…")
        synopsis should startWith(words.dropRight(1))
        synopsis.charAt(words.length - 1) shouldBe ' '   // (back to a whole word)
        view.node.getHeight() shouldBe two.getHeight() +- 1.0
        all.getHeight() should be > two.getHeight() + 10.0
      } finally {
        two.dispose()
        all.dispose()
        gone(view)
      }
    }
  }

  "A list of cut rows" should {
    "cost the program no measure of words to cut them: no more than the same rows drawn whole" in {
      // 60 rows drawn whole, then the same 60 cut to 120: what the program measures for each list as it is made, put
      // on the screen and read
      def list(width: Double): (Container, Seq[TextView], Counts) = {
        val before = counts()
        val rows = (1 to 60).map(i => made(title + " " + i.toString, width))
        val box = new Container {
          children ++= rows
        }
        everyui.ui.children += box
        rows.foreach(r => (r.elided(), r.node.getWidth(), r.node.getHeight()))
        val after = counts()
        (box, rows, Counts(after.laid - before.laid, after.measured - before.measured, after.cut - before.cut))
      }
      val (wholeBox, _, whole) = list(0.0)
      val (cutBox, cutRows, cut) = list(120.0)
      try {
        cutRows.foreach(_.elided() shouldBe true)
        cutRows.foreach(_.node.getWidth() should be <= 120.5)
        // the same 10 rows cut as EveryUI cut them before, each try written and measured
        val measuring = counts().measured
        cutRows.take(10).foreach(r => measuredCut(r.content(), 120.0, Elide.End))
        val tenMeasured = counts().measured - measuring
        info("60 rows whole: " + whole.measured + " measures, " + whole.laid + " layouts; cut: " + cut.measured +
          " measures, " + cut.laid + " layouts, " + cut.cut + " cut by the layer; 10 rows cut as before took " +
          tenMeasured + " measures")
        cut.measured should be <= whole.measured
        cut.cut should be >= 60L
        tenMeasured should be >= 50L
      } finally {
        List(wholeBox, cutBox).foreach { b =>
          everyui.ui.children -= b
          b.dispose()
        }
      }
    }
  }
}
