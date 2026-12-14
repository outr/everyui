package everyui.chat

import everyui.access.{Announcement, LiveRegions}
import everyui.component.{Component, Container}
import everyui.component.types.Live
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.render.Platform
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import reactify.*

/** The detail on a working row (`Working.detail`, `ChatView.workingInline`): drawn under what they are doing in the
  * theme's muted tone and slanted, the words keeping their colour; cut to `Transcript.workingDetailLines` lines behind a
  * Show more of its own, which stays open as the detail changes; changed in the same view, once a frame however often
  * it comes, no row made again; read after the words in the row's name, a change read out politely at most once every
  * `WorkingView.sayEvery` seconds; and its room taken away as it is cleared. Run on a clock the spec keeps
  * (`Ticker.clock`, `Ticker.after`), so every wait is one the spec runs. */
class WorkingDetailSpec extends FxSpec {
  private val me = Participant("u-me", "Me")
  private val helix = Participant("u-helix", "Helix")
  private val start = 1790000000000L
  private val steps = (1 to 12).map(i => "Step " + i.toString + ": read the next file").mkString("\n")

  @volatile private var time = start
  @volatile private var waiting: Vector[() => Unit] = Vector.empty

  private def timed[T](test: => T): T = {
    time = start
    waiting = Vector.empty
    fx {
      Ticker.clock = () => time
      Ticker.after = (_, f) => waiting = waiting :+ f
    }
    try test finally fx {
      Ticker.clock = () => everyui.util.Clock.real()
      Ticker.after = (s, f) => Platform.after(s, f)
    }
  }

  // `ms` passed, and the waits run
  private def pass(ms: Long): Unit = fx {
    time += ms
    val now = waiting
    waiting = Vector.empty
    now.foreach(_())
  }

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

  private def click(c: Component): Unit = fx(c.event.click @= PointerEvent(PointerKind.Click, c.absoluteLeft + 4.0,
    c.absoluteTop + 4.0))

  private def chat(working: Var[Vector[Working]]): ChatView = {
    val c = fx(new ChatView(Var(Vector[ChatEntry](ChatEntry.message("m0", me, self = true, "Fix the build"))),
      working = working))
    fx {
      c.transcript.dayMarkers @= false
      c.workingInline @= true
      c.size.width @= 800.0
      c.size.height @= 600.0
    }
    c
  }

  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))
  private def keys(t: Transcript): Vector[String] = fx((0 until t.list.count).toVector.map(t.list.keyAt))

  // (on the FX thread, or from it)
  private def onFx[T](f: => T): T = if (javafx.application.Platform.isFxApplicationThread) f else fx(f)
  private def view(t: Transcript): WorkingView = onFx {
    t.list.rowAt(t.list.indexOf(Grouping.workKey("w"))).get.asInstanceOf[ChatRow].shown.get.asInstanceOf[WorkingView]
  }
  private def box(v: WorkingView): Container = onFx(v.words.parent().get.asInstanceOf[Container])

  private def work(detail: Option[String]): Working = Working("w", helix, "thinking", start - 4000L, detail = detail)

  "A working row's detail" should {
    "show under what they are doing, muted and slanted, the words keeping their colour" in timed {
      val working = Var(Vector(work(Some("Reading the build files"))))
      val c = chat(working)
      onScreen(c) {
        val t = c.transcript
        settle(t)
        val v = view(t)
        val d = fx(v.detail.get)
        fx(d.content()) shouldBe "Reading the build files"
        fx(d.visible()) shouldBe true
        fx(d.color()) shouldBe fx(Theme.muted())
        fx(d.font.italic()) shouldBe true
        fx(v.words.color()) shouldBe fx(Theme.text())
        fx(v.words.font.italic()) shouldBe false
        // in the box, under the words
        fx(d.parent().exists(_ eq box(v))) shouldBe true
        fx(d.position.top()) should be >= fx(v.words.position.top() + v.words.size.height())
        fx(d.position.top() + d.size.height()) should be <= fx(box(v).size.height())
        // short: nothing to open
        fx(v.detailMore.get.visible()) shouldBe false
      }
    }

    "fold at its own line limit behind Show more, which stays open as the detail changes" in timed {
      val working = Var(Vector(work(Some(steps))))
      val c = chat(working)
      onScreen(c) {
        val t = c.transcript
        fx(t.workingDetailLines()) shouldBe 4
        settle(t)
        val v = view(t)
        val d = fx(v.detail.get)
        val more = fx(v.detailMore.get)
        fx(d.elided()) shouldBe true
        fx(d.maxLines()) shouldBe 4
        fx(more.visible()) shouldBe true
        fx(more.label()) shouldBe ChatWords.showMore
        // what they are doing has no Show more of its own
        fx(v.more.visible()) shouldBe false
        val folded = fx(box(v).size.height())
        click(more)
        settle(t)
        eventually(!d.elided()) shouldBe true
        fx(more.label()) shouldBe ChatWords.showLess
        fx(box(v).size.height()) should be > folded
        // changed: still open, in the same view
        fx(working @= Vector(work(Some(steps + "\nStep 13: done"))))
        eventually(d.content().endsWith("Step 13: done")) shouldBe true
        settle(t)
        fx(view(t) eq v) shouldBe true
        fx(v.detail.exists(_ eq d)) shouldBe true
        fx(d.elided()) shouldBe false
        fx(more.label()) shouldBe ChatWords.showLess
        // and shut again
        click(more)
        settle(t)
        eventually(d.elided()) shouldBe true
        fx(more.label()) shouldBe ChatWords.showMore
        // a limit of the transcript's own
        fx(t.workingDetailLines @= 2)
        fx(d.maxLines()) shouldBe 2
      }
    }

    "change in place, once a frame however often it comes, no row or view made again" in timed {
      val working = Var(Vector(work(Some("Step 0"))))
      val c = chat(working)
      onScreen(c) {
        val t = c.transcript
        settle(t)
        val v = view(t)
        val d = fx(v.detail.get)
        val rows = keys(t)
        // five changes in one turn: none drawn until the next frame, and then only the last
        fx {
          (1 to 5).foreach(i => working @= Vector(work(Some("Step " + i.toString))))
          d.content()
        } shouldBe "Step 0"
        eventually(d.content() == "Step 5") shouldBe true
        settle(t)
        keys(t) shouldBe rows
        fx(view(t) eq v) shouldBe true
        fx(v.detail.exists(_ eq d)) shouldBe true
      }
    }

    "be read after what they are doing, a change said politely at most once every few seconds" in timed {
      val working = Var(Vector(work(Some("Reading the build files"))))
      val c = chat(working)
      var said: List[Announcement] = Nil
      val heard = fx(LiveRegions.announced.attach(a => if (a.words.startsWith("Helix, ")) said = said :+ a))
      try onScreen(c) {
        val t = c.transcript
        settle(t)
        val v = view(t)
        val d = fx(v.detail.get)
        fx(t.list.rowAt(t.list.indexOf(Grouping.workKey("w"))).get.semantics().label) shouldBe
          "Helix, " + ChatWords.busy + ", thinking, Reading the build files"
        // the first change said at once
        fx(working @= Vector(work(Some("Step 1"))))
        eventually(said.nonEmpty) shouldBe true
        said shouldBe List(Announcement("Helix, Step 1", Live.Polite))
        // another straight after: drawn, not said yet
        fx(working @= Vector(work(Some("Step 2"))))
        eventually(d.content() == "Step 2") shouldBe true
        fx(working @= Vector(work(Some("Step 3"))))
        eventually(d.content() == "Step 3") shouldBe true
        said.size shouldBe 1
        // once the time is up, the newest said, once
        pass((WorkingView.sayEvery * 1000.0).toLong)
        said shouldBe List(Announcement("Helix, Step 1", Live.Polite), Announcement("Helix, Step 3", Live.Polite))
        fx(t.list.rowAt(t.list.indexOf(Grouping.workKey("w"))).get.semantics().label) shouldBe
          "Helix, " + ChatWords.busy + ", thinking, Step 3"
      } finally fx(LiveRegions.announced.reactions -= heard)
    }

    "take its room away as it is cleared, and come back in the same view" in timed {
      val working = Var(Vector(work(None)))
      val c = chat(working)
      onScreen(c) {
        val t = c.transcript
        settle(t)
        val v = view(t)
        // nothing made for it until there is one
        fx(v.detail) shouldBe None
        val bare = fx(box(v).size.height())
        val row = fx(t.list.heightAt(t.list.indexOf(Grouping.workKey("w"))))
        fx(working @= Vector(work(Some("Reading the build files"))))
        eventually(v.detail.nonEmpty && box(v).size.height() > bare) shouldBe true
        val d = fx(v.detail.get)
        settle(t)
        fx(t.list.heightAt(t.list.indexOf(Grouping.workKey("w")))) should be > row
        fx(t.list.rowAt(t.list.indexOf(Grouping.workKey("w"))).get.semantics().label) shouldBe
          "Helix, " + ChatWords.busy + ", thinking, Reading the build files"
        // cleared: no room kept, and the name as it was
        fx(working @= Vector(work(None)))
        eventually(box(v).size.height() == bare) shouldBe true
        fx(d.visible()) shouldBe false
        fx(v.detailMore.get.visible()) shouldBe false
        settle(t)
        fx(t.list.heightAt(t.list.indexOf(Grouping.workKey("w")))) shouldBe row
        fx(t.list.rowAt(t.list.indexOf(Grouping.workKey("w"))).get.semantics().label) shouldBe
          "Helix, " + ChatWords.busy + ", thinking"
        // back: the same view
        fx(working @= Vector(work(Some("Writing the fix"))))
        eventually(d.visible() && d.content() == "Writing the fix") shouldBe true
        fx(v.detail.exists(_ eq d)) shouldBe true
        fx(view(t) eq v) shouldBe true
      }
    }
  }
}
