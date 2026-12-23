package everyui.markdown

import everyui.component.{Component, Container, RichText}
import everyui.component.types.TextDirection
import everyui.focus.Focus
import everyui.render.RichFlow
import everyui.spatial.Rect
import everyui.text.TextLink
import everyui.theme.Tone
import everyui.{FxSpec, ui}
import javafx.scene.shape.Rectangle
import javafx.scene.text.Text
import reactify.*

/** Where a Markdown view's passages are drawn and which is under a point, by their places in `passages`
  * (`MarkdownView.passageBoxes`, `passageAt`), on the desktop's real nodes: a box for each line, in the view's own
  * coordinates, across code, lines, list items and table cells; as the width changes; which wins where two overlap; right
  * to left, where the wash is drawn too; nothing for a passage that is not there or a view hidden; a link still a link;
  * and a table's cell keeping what draws it as its passage's wash changes. */
class PassagePlaceSpec extends FxSpec {
  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
    }
  }

  // a view of `text` `width` wide at 40, 30 of the window, `passages` marked in it
  private def view(text: String, width: Double, passages: String*): MarkdownView = fx {
    val v = new MarkdownView(text, MarkdownStyle.compact, direction = TextDirection.Auto)
    v.size.width @= width
    v.position.left @= 40.0
    v.position.top @= 30.0
    v.passages @= passages.toVector.map(Passage(_))
    v
  }

  // every RichText under `c`, in order
  private def texts(c: Component): Vector[RichText] = c match {
    case r: RichText => Vector(r)
    case k: Container => k.children().flatMap(texts)
    case _ => Vector.empty
  }
  private def flow(r: RichText): RichFlow = r.node.fx.asInstanceOf[RichFlow]
  // what draws the marked words under `v`, the letters' own nodes
  private def markedNodes(v: Component): Vector[Text] = texts(v).flatMap { r =>
    val letters = flow(r).getChildren.toArray(Array.empty[javafx.scene.Node]).toVector.collect { case t: Text => t }
    flow(r).laid.map(_._1).zip(letters).filter(_._1.mark.nonEmpty).map(_._2)
  }
  // the washes drawn under `v`, behind the marked words (a wash is taller than the line under it)
  private def washes(v: Component): Vector[Rectangle] = texts(v).flatMap(r =>
    flow(r).getChildren.toArray(Array.empty[javafx.scene.Node]).toVector.collect { case g: javafx.scene.Group => g }
      .flatMap(_.getChildren.toArray(Array.empty[javafx.scene.Node]).toVector)
      .collect { case w: Rectangle if w.getHeight > 4.0 => w })
  // where `n` is drawn, from `v`'s corner
  private def place(n: javafx.scene.Node, v: Component): Rect = {
    val b = v.node.fx.sceneToLocal(n.localToScene(n.getBoundsInLocal))
    Rect(b.getMinX, b.getMinY, b.getWidth, b.getHeight)
  }
  private def laidOut(): Unit = {
    window.getRoot.applyCss()
    window.getRoot.layout()
  }
  private def near(a: Rect, b: Rect): Boolean = math.abs(a.x - b.x) < 1.0 && math.abs(a.right - b.right) < 1.0 &&
    math.abs(a.y - b.y) < 2.0 && math.abs(a.bottom - b.bottom) < 2.0

  // every point of `v`, `step` apart, is found in a passage where it is in one of its boxes, and only there
  private def agrees(v: MarkdownView, step: Int): Unit = {
    val boxes = v.passages().indices.map(i => v.passageBoxes(i))
    val wrong = for {
      y <- 0 until v.size.height().toInt by step
      x <- 0 until v.size.width().toInt by step
      in = boxes.indices.filter(i => boxes(i).exists(b => x >= b.x && x < b.x + b.width && y >= b.y && y < b.y + b.height))
      found = v.passageAt(x.toDouble, y.toDouble)
      // (a code span's letters are less tall than its line's box, so a point may be in the box over or under them)
      if found.exists(i => !in.contains(i)) || (found.isEmpty && in.nonEmpty && !boxes(in.head).exists(b =>
        y < b.y + 5.0 || y > b.y + b.height - 5.0))
    } yield (x, y, in, found)
    wrong shouldBe Vector.empty
  }

  "A Markdown view's passages" should {
    "have a box for each line they take, across code and emphasis, and be found under a point there alone" in {
      val v = view("Before it. Shall I move the *old* rows with `migrate --all` before the release goes out to everyone " +
        "who has asked for it? After it.\n\nA paragraph with none.", 350.0,
        "Shall I move the *old* rows with `migrate --all` before the release goes out to everyone who has asked for it?")
      onScreen(v) {
        eventually(v.passageBoxes(0).size > 1) shouldBe true
        fx {
          laidOut()
          val boxes = v.passageBoxes(0)
          boxes.zip(boxes.drop(1)).foreach { case (a, b) => b.y should be >= (a.y + a.height - 1.0) }
          // the first starts after "Before it. ", the rest at the lines' start, none past the view
          boxes.head.x should be > 20.0
          boxes.tail.foreach(_.x shouldBe 0.0 +- 1.0)
          boxes.foreach(b => b.x + b.width should be <= 351.0)
          boxes.foreach(b => b.rightToLeft shouldBe false)
          // the end is after "it?", before "After it.": the lowest wash's (letters' own bounds cover every line they are on)
          boxes.last.end shouldBe washes(v).map(place(_, v)).maxBy(_.bottom).right +- 2.0
          // all the washes, and only they, are in them
          washes(v).map(place(_, v)).foreach(w => boxes.exists(b => b.rect.grow(1.0).contains(w.x, w.y) &&
            b.rect.grow(1.0).contains(w.right, w.bottom)) shouldBe true)
          agrees(v, 4)
          v.passageAt(2.0, 4.0) shouldBe None
          v.passageAt(5.0, v.size.height() - 6.0) shouldBe None
        }
      }
    }
    "run through list items, each with boxes of its own, in the order they read" in {
      val v = view("Two things:\n\n- Keep the flag\n- Drop the table\n\nThat is all.", 350.0,
        "Keep the flag\n- Drop the table")
      onScreen(v) {
        eventually(v.passageBoxes(0).size == 2) shouldBe true
        fx {
          laidOut()
          v.passageBoxes(0).map(_.rect).zip(markedNodes(v).map(place(_, v))).foreach(p => near(p._1, p._2) shouldBe true)
          agrees(v, 3)
        }
      }
    }
    "be where the words are as the width changes, asked before the window has laid them out again" in {
      val v = view("One passage long enough to wrap where there is little room for it, and one line where there is.",
        900.0, "long enough to wrap where there is little room for it")
      onScreen(v) {
        eventually(v.passageBoxes(0).size == 1) shouldBe true
        fx {
          v.size.width @= 160.0
          val narrow = v.passageBoxes(0)
          narrow.size should be > 2
          narrow.foreach(b => b.x + b.width should be <= 161.0)
          agrees(v, 5)
          v.size.width @= 900.0
          v.passageBoxes(0).size shouldBe 1
        }
      }
    }
    "answer by their places, the one starting first where two overlap, and the first given where they start together" in {
      val v = view("one two three four five", 600.0, "three four", "one two three", "one two", "nowhere")
      onScreen(v) {
        eventually(v.passageBoxes(0).nonEmpty) shouldBe true
        fx {
          laidOut()
          val (late, early, same) = (v.passageBoxes(0).head, v.passageBoxes(1).head, v.passageBoxes(2).head)
          val y = early.y + early.height / 2.0
          // each whole, though one is drawn over the other
          early.end should be > late.x
          same.end should be < late.x
          v.passageAt(early.x + 2.0, y) shouldBe Some(1)
          v.passageAt(late.x + 2.0, y) shouldBe Some(1)
          v.passageAt(late.end - 2.0, y) shouldBe Some(0)
          v.passageBoxes(3) shouldBe Vector.empty
          v.passageBoxes(9) shouldBe Vector.empty
          v.passageBoxes(-1) shouldBe Vector.empty
        }
      }
    }
    "be drawn, found and given from the right in words that read so, the end at the left" in {
      val v = view("שלום לכולם האם להתחיל עכשיו או מחר", 600.0, "האם להתחיל")
      onScreen(v) {
        eventually(v.passageBoxes(0).size == 1) shouldBe true
        fx {
          laidOut()
          val box = v.passageBoxes(0).head
          val letters = place(markedNodes(v).head, v)
          near(box.rect, letters) shouldBe true
          // (the wash was drawn as far from the left as its words are from the right)
          near(place(washes(v).head, v), letters) shouldBe true
          box.rightToLeft shouldBe true
          box.end shouldBe box.x
          box.start shouldBe box.x + box.width
          // it starts after two words from the right, in a line shorter than the view
          box.x should be > 300.0
          agrees(v, 3)
        }
      }
    }
    "have a box a line where right-to-left words wrap" in {
      val v = view("שלום לכולם האם להתחיל עכשיו או מחר בבוקר לפני שכולם מגיעים לעבודה ואין יותר זמן", 150.0,
        "האם להתחיל עכשיו או מחר בבוקר לפני שכולם")
      onScreen(v) {
        eventually(v.passageBoxes(0).size > 1) shouldBe true
        fx {
          laidOut()
          val boxes = v.passageBoxes(0)
          boxes.zip(boxes.drop(1)).foreach { case (a, b) => b.y should be > a.y }
          boxes.foreach { b =>
            b.x should be >= -1.0
            b.x + b.width should be <= 151.0
          }
          washes(v).size shouldBe boxes.size
          agrees(v, 3)
        }
      }
    }
    "have no box and be under no point while the view, or what it is in, is hidden, nor once they are taken away" in {
      val v = view("Some words to mark here.", 600.0, "words to mark")
      val holder = fx {
        val c = new Container
        c.children += v
        c
      }
      onScreen(holder) {
        eventually(v.passageBoxes(0).size == 1) shouldBe true
        fx {
          val b = v.passageBoxes(0).head
          val at = () => v.passageAt(b.x + 3.0, b.y + b.height / 2.0)
          at() shouldBe Some(0)
          holder.visible @= false
          v.passageBoxes(0) shouldBe Vector.empty
          at() shouldBe None
          holder.visible @= true
          at() shouldBe Some(0)
          v.passages @= Vector.empty
          v.passageBoxes(0) shouldBe Vector.empty
          at() shouldBe None
        }
      }
    }
    "leave a link in one the link it was" in {
      val v = view("Read [the guide](https://docs.example.com/guide) before we start.", 600.0, "Read the guide before")
      onScreen(v) {
        eventually(v.passageBoxes(0).size == 1) shouldBe true
        fx {
          val b = v.passageBoxes(0).head
          val y = b.y + b.height / 2.0
          val links = (b.x.toInt until b.end.toInt by 2).flatMap(x => v.linkAt(x.toDouble, y)).distinct
          links shouldBe Vector(TextLink("https://docs.example.com/guide", "the guide"))
          v.passageAt(b.x + b.width / 2.0, y) shouldBe Some(0)
        }
      }
    }
    "be found in a table's cells, plain and made a data table, whose words keep what draws them as the wash changes" in {
      val v = view("| Item | Status |\n| --- | --- |\n| Changelog | Should it list fixes? |\n| Flag | Kept |", 500.0,
        "Should it list fixes?")
      onScreen(v) {
        eventually(v.passageBoxes(0).size == 1) shouldBe true
        fx {
          laidOut()
          near(v.passageBoxes(0).head.rect, place(markedNodes(v).head, v)) shouldBe true
          v.children().head.asInstanceOf[MarkdownTable].engage()
        }
        eventually(v.passageBoxes(0).size == 1 && markedNodes(v).nonEmpty) shouldBe true
        fx {
          laidOut()
          near(v.passageBoxes(0).head.rect, place(markedNodes(v).head, v)) shouldBe true
          agrees(v, 5)
          val cell = texts(v).find(_.runs().exists(_.mark.nonEmpty)).get
          val was = cell.runs().find(_.mark.nonEmpty).get.mark
          v.passages @= Vector(Passage("Should it list fixes?", Tone.Success))
          val now = texts(v).find(_.runs().exists(_.mark.nonEmpty)).get
          now.runs().find(_.mark.nonEmpty).get.mark should not be was
          (now eq cell) shouldBe true
        }
      }
    }
  }

  "The place of a letter among words laid out with line breaks put in" should {
    "be past those breaks, and at a break in place of a space" in {
      RichFlow.placeOf("abc def", "abc def", 4) shouldBe 4
      RichFlow.placeOf("abc def", "abc\ndef", 4) shouldBe 4
      // a word broken between its letters
      RichFlow.placeOf("abcdef gh", "abc\ndef\ngh", 2) shouldBe 2
      RichFlow.placeOf("abcdef gh", "abc\ndef\ngh", 3) shouldBe 4
      RichFlow.placeOf("abcdef gh", "abc\ndef\ngh", 7) shouldBe 8
      // the words' own break kept
      RichFlow.placeOf("ab\ncdef", "ab\ncd\nef", 5) shouldBe 6
    }
  }
}
