package everyui.chat

import everyui.component.{Component, MaterialIconView}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.motion.{ReduceMotion, Track}
import everyui.task.Frames
import everyui.tooltip.Tooltip
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}
import reactify.*

/** A message's mark (`ChatEntry.Message.mark`), on the desktop's real nodes: after the time in a group's first
  * message's header and at the foot of the rest, alone where no time shows; moved on with its row, its view and their
  * height kept; its words in its row's name, in a tip as it is pressed, and reached by the arrows; and nothing made for
  * a message with none. */
class MessageMarkSpec extends FxSpec {
  private val me = Participant("u-me", "Me")
  private val minute = 60000L
  private val t0 = 1700000000000L
  private val long = (1 to 60).map(i => "word" + i).mkString(" ")

  private def sending: Option[MessageMark] = Some(MessageMark(MessageStage.Sending, "Sending"))
  private def sent: Option[MessageMark] = Some(MessageMark(MessageStage.Sent, "Sent, 2:12 PM"))
  private def delivered: Option[MessageMark] = Some(MessageMark(MessageStage.Delivered, "Delivered, 2:13 PM"))
  private def read: Option[MessageMark] = Some(MessageMark(MessageStage.Read, "Read, 2:14 PM"))

  private def said(id: String, text: String, at: Option[Long], mark: Option[MessageMark] = None): ChatEntry.Message =
    ChatEntry.message(id, me, self = true, text, time = at, mark = mark)

  private def transcript(entries: ChatEntry*): Transcript = fx {
    val t = new Transcript(Var[Vector[ChatEntry]](entries.toVector))
    t.dayMarkers @= false
    t.size.width @= 700.0
    t.size.height @= 1400.0
    t
  }

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      Tooltip.hide()
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
    }
  }

  private def press(code: KeyCode): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false))
  }

  /** `test` with a frame loop of its own, run on by as many frames as `test` asks for, a sixtieth of a second each. */
  private def framed[T](test: (Int => Unit) => T): T = {
    var asked = List.empty[() => Unit]
    fx(Frames.drive(_ => ui.update(1.0 / 60.0), () => ui.needsFrames, () => (), f => asked = asked :+ f))
    try test(n => (1 to n).foreach { _ =>
      fx {
        val now = asked
        asked = Nil
        now.foreach(_())
      }
    })
    finally fx(Frames.drive(_ => (), () => false, () => (), _ => ()))
  }

  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))
  private def row(t: Transcript, id: String): ChatRow = t.list.rowAt(t.list.indexOf(id)).get.asInstanceOf[ChatRow]
  private def view(t: Transcript, id: String): MessageView = fx(row(t, id).message.get)
  private def mark(t: Transcript, id: String): MessageMarkView = fx(view(t, id).markView.get)
  private def name(t: Transcript, id: String): String = fx(row(t, id).semantics().label)
  private def left(c: Component): Double = fx(c.absoluteLeft)

  "A message's mark" should {
    "be after the time, in the header of a group's first and at the foot of the rest, and heard with it" in {
      val t = transcript(said("a1", "Hello", Some(t0), sent), said("a2", "Short", Some(t0 + minute), delivered))
      onScreen(t) {
        settle(t)
        fx(view(t, "a1").foot) shouldBe None
        val first = mark(t, "a1")
        eventually(first.size.width() > 0.0) shouldBe true
        fx(first.absoluteTop) should be < fx(view(t, "a1").box.absoluteTop)
        val foot = mark(t, "a2")
        val stamp = fx(view(t, "a2").footStamp).get
        fx(Focus.within(foot, view(t, "a2").bubble)) shouldBe true
        eventually(foot.absoluteLeft >= stamp.absoluteLeft + stamp.size.width()) shouldBe true
        // as wide at one stage as at another, inside the bubble's end
        fx(foot.size.width()) shouldBe fx(first.size.width())
        left(foot) + fx(foot.size.width()) should be <= left(view(t, "a2").bubble) + fx(view(t, "a2").bubble.size.width())
        name(t, "a1") should endWith(", " + ChatTime.said(t0, Transcript.clock()) + ", Sent, 2:12 PM")
        name(t, "a2") should endWith(", Delivered, 2:13 PM")
        fx(foot.semantics().label) shouldBe "Delivered, 2:13 PM"
      }
    }

    "move on with its row, its view, its bubble's size and its height as they were" in {
      val messages = List(said("a1", "Hello", Some(t0), sending), said("a2", "Short", Some(t0 + minute), sending),
        said("a3", long, Some(t0 + 2 * minute), sending), said("a4", long + " " + long, None, sending))
      val t = transcript(messages*)
      onScreen(t) {
        settle(t)
        def sizes: List[(Double, Double, Double)] = messages.map { m =>
          val v = view(t, m.id)
          fx((row(t, m.id).size.height(), v.bubble.size.width(), v.bubble.size.height()))
        }
        val before = sizes
        val views = messages.map(m => view(t, m.id))
        val marks = messages.map(m => mark(t, m.id))
        List(sent, delivered, read, None, sent).foreach { to =>
          fx(messages.foreach(_.mark @= to))
          settle(t)
          sizes shouldBe before
          messages.map(m => view(t, m.id)).zip(views).forall((a, b) => a eq b) shouldBe true
          messages.map(m => mark(t, m.id)).zip(marks).forall((a, b) => a eq b) shouldBe true
        }
      }
    }

    "be one glyph of one width, its shape its stage's, the time beside it where it was" in framed { frames =>
      val m = said("a2", "Short", Some(t0 + minute), sending)
      val t = transcript(said("a1", "Hello", Some(t0)), m)
      onScreen(t) {
        settle(t)
        val v = mark(t, "a2")
        val stamp = fx(view(t, "a2").footStamp).get
        def at: List[Double] = List(left(v), fx(v.size.width()), left(stamp), fx(stamp.size.width()))
        val before = at
        val shapes = List(sending, sent, delivered, read).map { to =>
          fx(m.mark @= to)
          settle(t)
          at shouldBe before
          // (the glyph before it gone once the change is done)
          frames(24)
          fx((v.childComponents.size, v.drawn.scale())) shouldBe (1, 1.0)
          at shouldBe before
          // round the middle of the mark
          fx(v.drawn.position.left() + v.drawn.font.size() / 2.0) shouldBe fx(v.size.width() / 2.0) +- 0.01
          fx(v.drawn.icon())
        }
        shapes shouldBe List(MaterialIcon.Schedule, MaterialIcon.Check, MaterialIcon.CheckCircleOutline,
          MaterialIcon.CheckCircle)
      }
    }

    "grow the next stage's glyph over the last as it changes, and leave it alone at its own size" in framed { frames =>
      val m = said("a2", "Short", Some(t0 + minute), delivered)
      val t = transcript(said("a1", "Hello", Some(t0)), m)
      onScreen(t) {
        settle(t)
        val v = mark(t, "a2")
        fx(v.childComponents.size) shouldBe 1
        val under = fx {
          m.mark @= read
          (v.childComponents.toList.map { case g: MaterialIconView => g.icon() }, v.drawn.scale() < 1.0)
        }
        under shouldBe (List(MaterialIcon.CheckCircleOutline, MaterialIcon.CheckCircle), true)
        frames(6)
        fx((v.childComponents.size, v.drawn.scale() > 0.5 && v.drawn.scale() < 1.0)) shouldBe (2, true)
        // under a third of a second
        frames(18)
        fx((v.childComponents.size, v.drawn.scale())) shouldBe (1, 1.0)
        // words alone changed: no change of glyph
        fx {
          m.mark @= Some(MessageMark(MessageStage.Read, "Read by Ann"))
          v.childComponents.size
        } shouldBe 1
      }
    }

    "move while it is on its way, and only then, and not where less motion is asked for" in {
      val m = said("a2", "Short", Some(t0 + minute), sending)
      val t = transcript(said("a1", "Hello", Some(t0)), m)
      onScreen(t) {
        settle(t)
        val v = mark(t, "a2")
        def moves: List[String] = fx(v.drawn.motion().map(_.property))
        def set(to: Option[MessageMark], moving: Boolean): Unit = fx(m.mark @= to.map(_.copy(moving = moving)))
        moves shouldBe Nil
        set(sending, moving = true)
        moves shouldBe List(Track.Rotation)
        List(sent, delivered).foreach { to =>
          set(to, moving = true)
          moves shouldBe List(Track.Opacity)
          set(to, moving = false)
          moves shouldBe Nil
        }
        set(read, moving = true)
        moves shouldBe Nil
        try {
          fx(ReduceMotion.on @= true)
          set(sent, moving = true)
          moves shouldBe Nil
          // changed at once
          fx((v.childComponents.size, v.drawn.scale(), v.drawn.icon())) shouldBe (1, 1.0, MaterialIcon.Check)
        } finally fx(ReduceMotion.on @= false)
        moves shouldBe List(Track.Opacity)
      }
    }

    "take its place in a message drawn before it had one, and go from its name once cleared" in {
      val lead = said("a1", "Hello", Some(t0))
      val next = said("a2", "Short", Some(t0 + minute))
      val t = transcript(lead, next)
      onScreen(t) {
        settle(t)
        val (v1, v2) = (view(t, "a1"), view(t, "a2"))
        val tall = fx(row(t, "a2").size.height())
        fx(v1.markView) shouldBe None
        fx(v2.markView) shouldBe None
        fx(lead.markKept) shouldBe false
        fx {
          lead.mark @= sent
          next.mark @= sent
        }
        settle(t)
        (view(t, "a1") eq v1) shouldBe true
        (view(t, "a2") eq v2) shouldBe true
        fx(row(t, "a2").size.height()) shouldBe tall +- 0.5
        name(t, "a2") should endWith(", Sent, 2:12 PM")
        fx(Focus.within(mark(t, "a2"), v2.bubble)) shouldBe true
        fx(next.mark @= None)
        eventually(!row(t, "a2").semantics().label.contains("Sent")) shouldBe true
        fx(mark(t, "a2").focusable()) shouldBe false
        fx(v2.firstStop) shouldBe None
      }
    }

    "show alone where no time does" in {
      val t = transcript(said("a1", "Hello", Some(t0), read), said("a2", "Timed", Some(t0 + minute), read),
        said("a3", "Untimed", None, read))
      onScreen(t) {
        fx(t.footTimes @= false)
        settle(t)
        List("a2", "a3").foreach { id =>
          fx(view(t, id).footStamp) shouldBe None
          val v = mark(t, id)
          fx(Focus.within(v, view(t, id).bubble)) shouldBe true
          fx(v.size.width()) should be > 0.0
          fx(view(t, id).footAt()) shouldBe MessageView.FootBeside
        }
        name(t, "a3") should endWith("Untimed, Read, 2:14 PM")
      }
    }

    "show its words in a tip as it is pressed, and be reached by the arrows from its message and left again" in {
      val t = transcript(said("a1", "Hello", Some(t0)), said("a2", "Short", Some(t0 + minute), sent))
      onScreen(t) {
        settle(t)
        val v = mark(t, "a2")
        fx(view(t, "a2").firstStop.exists(_ eq v)) shouldBe true
        fx(v.focus())
        fx(Focus.focused().exists(_ eq v)) shouldBe true
        press(KeyCode.ENTER)
        eventually(Tooltip.shownFor.exists(_ eq v)) shouldBe true
        // back to the transcript
        press(KeyCode.UP)
        eventually(!Focus.focused().exists(_ eq v)) shouldBe true
        eventually(Tooltip.shownFor.isEmpty) shouldBe true
      }
    }

    "stand under the bubble's corner where it is asked to, over what else is under it, the time where it was" in {
      val lead = said("a1", "Hello", Some(t0), sent)
      val next = said("a2", "Short", Some(t0 + minute), sent)
      val bare = said("a3", "Again", Some(t0 + 2 * minute))
      next.reactions @= List(ChatReaction("👍", 1, mine = false))
      val other = ChatEntry.message("b1", Participant("u-ann", "Ann"), self = false, "Theirs", time = Some(t0 + 3 * minute),
        mark = read)
      val t = transcript(lead, next, bare, other)
      onScreen(t) {
        fx(t.reactionsEnabled @= true)
        settle(t)
        val beside = fx(row(t, "a3").size.height())
        val stamp = left(view(t, "a2").footStamp.get) - left(view(t, "a2").bubble)
        fx(t.markPlace @= MarkPlace.Under)
        settle(t)
        List("a1", "a2").foreach { id =>
          val (v, b) = (mark(t, id), view(t, id).box)
          val under = fx(v.absoluteTop - (b.absoluteTop + b.size.height()))
          under should (be >= 0.0 and be <= 4.0)
          // by the end corner, one's own side, and inside its row
          val end = left(b) + fx(b.size.width())
          end - (left(v) + fx(v.size.width())) should (be >= 0.0 and be <= 6.0)
          fx(v.absoluteTop + v.size.height()) should be <= fx(row(t, id).absoluteTop + row(t, id).size.height()) + 0.01
          fx(Focus.within(v, view(t, id).bubble)) shouldBe false
        }
        // everybody else's by the start corner
        left(mark(t, "b1")) - left(view(t, "b1").box) should (be >= 0.0 and be <= 6.0)
        // the time alone at the foot, on its trailing edge; the message with no mark as tall as it was
        val foot = fx(view(t, "a2").footStamp.get)
        left(foot) + fx(foot.size.width()) should be > left(view(t, "a2").bubble) + stamp
        fx(row(t, "a3").size.height()) shouldBe beside +- 0.5
        fx(view(t, "a3").markView) shouldBe None
        name(t, "a2") should endWith(", Sent, 2:12 PM")
        fx(view(t, "a2").firstStop.exists(_ eq mark(t, "a2"))) shouldBe true
        // the reactions under the mark: in it, nothing else over them
        val pill = fx(view(t, "a2").childComponents.collectFirst { case c: everyui.component.Container
          if c.visible() && c.position.top() > mark(t, "a2").position.top() => c.position.top() }.get)
        pill should be >= fx(mark(t, "a2").position.top() + mark(t, "a2").size.height())
      }
    }

    "take its room under a bubble only while there is a mark, and move on with nothing moved" in {
      val m = said("a2", "Short", Some(t0 + minute))
      val t = transcript(said("a1", "Hello", Some(t0)), m)
      onScreen(t) {
        fx(t.markPlace @= MarkPlace.Under)
        settle(t)
        def tall: Double = fx(row(t, "a2").size.height())
        val bare = tall
        val v = view(t, "a2")
        fx(m.mark @= sending)
        settle(t)
        val marked = tall
        marked - bare should (be > 10.0 and be <= 17.0)
        List(sent, delivered, read).foreach { to =>
          fx(m.mark @= to)
          settle(t)
          tall shouldBe marked
        }
        fx(m.mark @= None)
        settle(t)
        tall shouldBe bare
        fx(mark(t, "a2").visible()) shouldBe false
        fx(v.firstStop) shouldBe None
        (view(t, "a2") eq v) shouldBe true
      }
    }

    "come and go under a bubble with nothing moved while the rows are scrolled, its room taken once they are still" in {
      val m = said("a1", "Hello", Some(t0))
      val rest = (2 to 60).map(i => said("a" + i, "Line " + i, Some(t0 + i * minute)))
      val t = transcript(m +: rest*)
      onScreen(t) {
        fx {
          t.markPlace @= MarkPlace.Under
          t.list.scrollTop(0.0)
        }
        settle(t)
        def tall: Double = fx(row(t, "a1").size.height())
        val bare = tall
        fx {
          t.list.scrollBy(1.0)
          m.mark @= sent
          (t.list.inHand, mark(t, "a1").visible(), row(t, "a1").size.height())
        } shouldBe (true, false, bare)
        eventually(mark(t, "a1").visible()) shouldBe true
        fx(t.list.inHand) shouldBe false
        settle(t)
        tall should be > bare + 10.0
      }
    }

    "sit after the time in plain rows and in compact, the words after it where they were as it moves on" in {
      List(Transcript.looks.plainRows, Transcript.looks.compact).foreach { look =>
        val m = said("a1", "Hello", Some(t0), sending)
        val next = said("a2", "Short", Some(t0 + minute), sending)
        val t = transcript(m, next)
        fx(t.conversationLook @= look)
        onScreen(t) {
          settle(t)
          def at: List[Double] = List("a1", "a2").flatMap(id => List(left(view(t, id).bubble), fx(row(t, id).size.height())))
          val before = at
          fx {
            m.mark @= read
            next.mark @= read
          }
          settle(t)
          at shouldBe before
          fx(mark(t, "a1").size.width()) should be > 0.0
        }
      }
    }
  }
}
