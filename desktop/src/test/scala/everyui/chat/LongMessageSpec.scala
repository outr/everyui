package everyui.chat

import everyui.component.{Component, Gradual}
import everyui.focus.Focus
import everyui.markdown.{MarkdownView, Passage}
import everyui.{FxSpec, ui}
import reactify.*

/** A very long message made over frames (`MarkdownView.slice`): what shows of it at once, the rest a block a frame here,
  * what shows kept where it is meanwhile; whole at once where it is short, where slicing is off, and for whatever needs
  * all of it. Blocks are counted as they are made, never timed. */
class LongMessageSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val me = Participant("u-me", "Me")

  // paragraphs of one to five lines or so, so that what is guessed of each and what it draws are not alike
  private def text(n: Int): String = (1 to n).map(i => (if (i % 7 == 0) "See [link " + i + "](https://example.com/" + i +
    ") in paragraph " else "This is paragraph ") + i + "." + " Wide words WWWW MMMM go on." * (i % 5 * 3))
    .mkString("\n\n")
  private def short(n: Int, from: Int = 0): Vector[ChatEntry] =
    (from until from + n).toVector.map(i => ChatEntry.message("s" + i, me, self = true, "Said " + i))
  private def long(n: Int): ChatEntry.Message = ChatEntry.message("long", ada, self = false, text(n))

  // `entries` in a transcript, `first` run in the turn it is put up in, at a block a frame
  private def shown[A, B](entries: Var[Vector[ChatEntry]], slice: Option[Double] = Some(0.0))(first: Transcript => A)(
    test: (Transcript, A) => B): B = {
    val was = fx(MarkdownView.slice.get)
    val (t, a) = fx {
      MarkdownView.slice @= slice
      ui.children.clear()
      val t = new Transcript(entries)
      t.dayMarkers @= false
      t.size.width @= 800.0
      t.size.height @= 600.0
      ui.children += t
      (t, first(t))
    }
    try test(t, a) finally fx {
      ui.children.clear()
      t.dispose()
      MarkdownView.slice @= was
      Focus.focused @= None
    }
  }

  private def viewIn(c: Component): Option[MarkdownView] = c match {
    case v: MarkdownView => Some(v)
    case _ => c.childComponents.iterator.map(viewIn).collectFirst { case Some(v) => v }
  }
  private def view(t: Transcript): MarkdownView = viewIn(t.list.rowAt(t.list.indexOf("long")).get).get
  private def gap(c: Component): Boolean = c.kind == "MarkdownGap"
  private def made(v: MarkdownView): Vector[Component] = v.children().filterNot(gap)
  private def atBottom(t: Transcript): Boolean = math.abs(t.list.total - t.list.size.height() - t.list.offset()) <= 1.0
  // the rest made, many blocks a frame, so that the spec need not wait for as many frames
  private def whole(t: Transcript): Unit = {
    fx(MarkdownView.slice @= Some(20.0))
    eventually(view(t).built) shouldBe true
  }

  "A message" should {
    "be made whole in the turn it is shown where it is short, with nothing waiting" in {
      shown(Var(short(3) :+ long(MarkdownView.atOnce)))(t => (view(t).built, made(view(t)).size, view(t).children().size,
        Gradual.count)) { (_, first) =>
        first shouldBe ((true, MarkdownView.atOnce, MarkdownView.atOnce, 0))
      }
    }

    "be made whole at once however long, where messages are not sliced" in {
      shown(Var(short(3) :+ long(150)), None)(t => (view(t).built, view(t).children().size)) { (_, first) =>
        first shouldBe ((true, 150))
      }
    }

    "be made whole at once outside a transcript" in {
      fx {
        val v = new MarkdownView(text(150))
        try (v.built, v.children().size) shouldBe ((true, 150)) finally v.dispose()
      }
    }
  }

  "A very long message" should {
    "have its end made first at the foot of a transcript, then a block a frame, the bottom held all the while" in {
      shown(Var(short(3) :+ long(150)))(t => (made(view(t)).size, gap(view(t).children().head),
        gap(view(t).children().last))) { (t, first) =>
        val (count, before, after) = first
        count should (be > 4 and be < 90)
        before shouldBe true
        after shouldBe false
        fx(atBottom(t)) shouldBe true
        // more of it as frames pass, all before what there was
        val last = fx(made(view(t)).last)
        eventually(made(view(t)).size > count + 3) shouldBe true
        fx(atBottom(t)) shouldBe true
        whole(t)
        fx(view(t).children().size) shouldBe 150
        fx(view(t).children().exists(gap)) shouldBe false
        fx(view(t).children().last) shouldBe theSameInstanceAs(last)
        fx(atBottom(t)) shouldBe true
        fx(Gradual.count) shouldBe 0
      }
    }

    "keep what is read where it is as the blocks over it are made at other heights than were guessed" in {
      shown(Var(short(3) ++ Vector[ChatEntry](long(150)) ++ short(40, 10)))(t => {
        // its end in the view, come to from under it, and none of it drawn before
        val i = t.list.indexOf("long")
        t.list.scrollTop(t.list.top(i) + t.list.heightAt(i) - 590.0)
      }) { (t, _) =>
        val (part, y, tall) = fx {
          val v = view(t)
          v.built shouldBe false
          gap(v.children().head) shouldBe true
          val p = made(v).find(c => c.absoluteTop - t.list.absoluteTop >= 100.0).get
          (p, p.absoluteTop - t.list.absoluteTop, t.list.heightAt(t.list.indexOf("long")))
        }
        y should be < 600.0
        // at any look on the way, and at the end
        var worst = 0.0
        eventually {
          worst = math.max(worst, math.abs(part.absoluteTop - t.list.absoluteTop - y))
          made(view(t)).size > 60
        } shouldBe true
        whole(t)
        fx(part.absoluteTop - t.list.absoluteTop) shouldBe y +- 1.0
        worst should be <= 1.0
        // (and there was something to keep it from)
        fx(t.list.heightAt(t.list.indexOf("long"))) should not be (tall)
      }
    }

    "be made from its start where its start is what shows" in {
      shown(Var(short(3) ++ Vector[ChatEntry](long(150)) ++ short(40, 10)))(t => t.list.scrollTop(0.0)) { (t, _) =>
        fx(gap(view(t).children().head)) shouldBe false
        fx(gap(view(t).children().last)) shouldBe true
        whole(t)
        fx(t.list.offset()) shouldBe 0.0
        fx(view(t).children().size) shouldBe 150
      }
    }

    "take the words streaming in under it, keeping what is made" in {
      val m = long(150)
      shown(Var(short(3) :+ m))(t => made(view(t))) { (t, first) =>
        val now = fx {
          m.text @= m.text() + " And more.\n\nA new paragraph."
          val v = view(t)
          v.built shouldBe false
          v.blocks.size shouldBe 151
          made(v)
        }
        now.size should be >= first.size + 1
        first.forall(c => now.exists(_ eq c)) shouldBe true
        whole(t)
        fx(view(t).children().size) shouldBe 151
      }
    }

    "be whole at once when it becomes a short one on the way" in {
      val m = long(150)
      shown(Var(short(3) :+ m))(_ => ()) { (t, _) =>
        fx {
          m.text @= "Never mind."
          val v = view(t)
          (v.built, v.children().size, Gradual.count)
        } shouldBe ((true, 1, 0))
      }
    }

    "be finished first for what needs all of it: the focus, a passage, every word selected" in {
      shown(Var(short(3) :+ long(150)))(t => {
        val v = view(t)
        val waited = !v.built
        // the first of its links is in its seventh paragraph, none of it made yet
        val stops = Focus.candidates(v).size
        (waited, stops, v.built)
      })((_, first) => first shouldBe ((true, 150 / 7, true)))
      shown(Var(short(3) :+ long(150)))(t => {
        val v = view(t)
        val waited = !v.built
        v.passages @= Vector(Passage("This is paragraph 2."))
        (waited, v.passagesFound(), v.built)
      })((_, first) => first shouldBe ((true, Vector(true), true)))
      shown(Var(short(3) :+ long(150)))(t => {
        val waited = !view(t).built
        t.list.selectText()
        (waited, view(t).built)
      })((_, first) => first shouldBe ((true, true)))
    }

    "wait while it is off the screen, go on as it is back, and stop for good as it is taken apart" in {
      shown(Var(short(3) :+ long(150)))(view) { (t, v) =>
        fx(ui.children -= t)
        eventually(Gradual.count == 0) shouldBe true
        val count = fx(made(v).size)
        fx(v.built) shouldBe false
        // (frames passing with nothing made: counted, not waited for by a clock)
        var frames = 0
        fx {
          def next(): Unit = {
            frames += 1
            if (frames < 5) everyui.render.Platform.nextFrame(() => next())
          }
          next()
        }
        eventually(frames >= 5) shouldBe true
        fx(made(v).size) shouldBe count
        fx(ui.children += t)
        whole(t)
        fx(view(t)) shouldBe theSameInstanceAs(v)
      }
      shown(Var(short(3) :+ long(150)))(view) { (t, v) =>
        fx {
          ui.children -= t
          t.dispose()
        }
        eventually(Gradual.count == 0) shouldBe true
        fx(v.takenApart) shouldBe true
      }
    }
  }
}
