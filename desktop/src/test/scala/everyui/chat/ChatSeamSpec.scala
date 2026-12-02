package everyui.chat

import everyui.Color
import everyui.component.{Button, Component, Container, Row, TextView}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.seam.{Action, ActionProvider, StackItem}
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}
import reactify.*

/** A transcript's seams, done app-side on the desktop's real nodes, each a past request replayed with no change to
  * EveryUI: Voidcraft's actions under the person's waiting message at its bubble's end edge (its `QueuedPlacement`,
  * drawn as an entry of its own and placed by copying the transcript's metrics) as a place under the bubble
  * (`MessageView.under`), reached by the forward arrow in its place; a message decorated, its rail and its highlights
  * EveryUI's own decorators to take away (`Transcript.parts`); a bubble's tone the app's (`bubbleTone`, which
  * attention and direction each took a release for, a9e3d7fb and 77ce95f4); the buttons beside a message an
  * `Actions` with Copy as "copy" (`Transcript.messageActions`); and the turn header drawn the app's way
  * (`parts.turnHeader`). EveryUI's own come back after each. */
class ChatSeamSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val me = Participant("u-me", "Me")
  private val red = Color.fromHex("#e5484d")
  private val blue = Color.fromHex("#0090ff")

  private def press(code: KeyCode): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false))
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
      Transcript.parts.message.reset()
      Transcript.parts.turnHeader.reset()
      MessageView.under.items.reset()
      Transcript.bubbleTone.reset()
      Transcript.messageActions.providers.reset()
    }
  }

  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))

  private def transcript(entries: Var[Vector[ChatEntry]], width: Double = 800.0, height: Double = 600.0): Transcript = {
    val t = fx(new Transcript(entries))
    fx {
      t.dayMarkers @= false
      t.size.width @= width
      t.size.height @= height
    }
    t
  }

  // (on the FX thread, or from it)
  private def onFx[T](f: => T): T = if (javafx.application.Platform.isFxApplicationThread) f else fx(f)

  private def row(t: Transcript, key: String): ChatRow =
    onFx(t.list.rowAt(t.list.indexOf(key)).get.asInstanceOf[ChatRow])

  private def all(c: Component): List[Component] = c :: (c match {
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })

  private def words(c: Component): List[String] = onFx(all(c).collect { case v: TextView => v.content() })

  "The places under a message's bubble (MessageView.under)" should {
    "take Voidcraft's actions under the person's waiting message, at its bubble's end edge, the arrow reaching them" in {
      var pressed: List[String] = Nil
      val waiting = Set("m1")
      val entries = Var(Vector[ChatEntry](
        ChatEntry.message("m0", ada, self = false, "Building now."),
        ChatEntry.message("m1", me, self = true, "Also fix the flaky test.", meta = Some("Waiting for the next step"))))
      // Voidcraft's QueuedPlacement and interruptRow, app-side: a place of its own under the bubble, before the meta line
      fx(MessageView.under.add(StackItem("waiting", ctx =>
        if (!waiting.contains(ctx.entry.id)) None
        else Some(Row(4.0, middle = true)(
          new Button("Edit", () => pressed = pressed :+ "edit " + ctx.entry.id),
          new Button("Interrupt and send", () => pressed = pressed :+ "interrupt " + ctx.entry.id)))),
        before = "meta"))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        val v = row(t, "m1").message.get
        val b = fx(v.bubble)
        val place = onFx(all(v).collectFirst { case r: Container if words(r) == List("Edit", "Interrupt and send") =>
          r }.get)
        // at the bubble's end edge, under it, the meta line under them
        fx(place.absoluteLeft + place.size.width()) shouldBe (fx(b.absoluteLeft + b.size.width()) +- 0.5)
        fx(place.absoluteTop) should be >= fx(b.absoluteTop + b.size.height() + 3.5)
        val meta = onFx(all(v).collectFirst { case w: TextView if w.content() == "Waiting for the next step" => w }.get)
        fx(meta.absoluteTop) should be >= fx(place.absoluteTop + place.size.height())
        // the view as tall as all of it
        fx(v.size.height()) should be >= fx(meta.position.top() + meta.size.height())
        // another message has none
        onFx(all(row(t, "m0").message.get).exists(c => words(c) == List("Edit", "Interrupt and send"))) shouldBe false
        // the forward arrow on the message goes onto them, in their place among the rest
        fx {
          t.list.focus()
          t.list.current @= Some("m1")
        }
        press(KeyCode.RIGHT)
        eventually(Focus.focused().exists(f => f.isInstanceOf[Button] && words(f) == List("Edit"))) shouldBe true
        fx(Focus.focused().get.event.click @= everyui.event.PointerEvent(everyui.event.PointerKind.Click, 0.0, 0.0))
        pressed shouldBe List("edit m1")
      }
    }

    "draw a message as before with EveryUI's places taken away, and put them back" in {
      val entries = Var(Vector[ChatEntry](ChatEntry.message("m0", ada, self = false, "Hello", meta = Some("gpt"))))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        words(row(t, "m0").message.get) should contain("gpt")
        fx(t.under.remove("meta"))
        settle(t)
        words(row(t, "m0").message.get) should not contain "gpt"
        fx(t.under.items.reset())
        settle(t)
        words(row(t, "m0").message.get) should contain("gpt")
      }
    }
  }

  "A message's part (Transcript.parts.message)" should {
    "be decorated by the app, EveryUI's view and its buttons beside the bubble kept" in {
      val entries = Var(Vector[ChatEntry](ChatEntry.message("m0", ada, self = false, "Pinned words.")))
      fx(Transcript.parts.message.decorate("pin") { (ctx, drawn) =>
        val box = new Container
        val mark = TextView("Pinned " + ctx.entry.id, 11.0)
        box.size.width := drawn.size.width()
        box.size.height := drawn.size.height() + 16.0
        drawn.position.top @= 16.0
        box.children ++= List(mark, drawn)
        box
      })
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        val r = row(t, "m0")
        words(r) should contain("Pinned m0")
        // EveryUI's view within it, its bubble where the buttons beside it find it
        val v = r.message.get
        fx(v.parent().exists(p => !(p eq r))) shouldBe true
        fx(v.bubble.absoluteTop - r.absoluteTop) should be >= 16.0
      }
    }

    "draw no rail for a message of a transcript whose part gives 'rail' another drawing, a tool call's still drawn" in {
      val entries = Var(Vector[ChatEntry](
        ChatEntry.message("m0", ada, self = false, "In a thread.", rail = Some(red)),
        ChatEntry.activity("a1", "Ran the tests", ActivityStatus.Succeeded, rail = Some(red))))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        fx(row(t, "m0").rail.exists(_.visible())) shouldBe true
        fx(t.parts.message.decorate("rail")((_, drawn) => drawn))
        settle(t)
        fx(row(t, "m0").rail.exists(_.visible())) shouldBe false
        fx(row(t, "a1").rail.exists(_.visible())) shouldBe true
        // and back with EveryUI's own
        fx(t.parts.message.reset())
        settle(t)
        fx(row(t, "m0").rail.exists(_.visible())) shouldBe true
      }
    }

    "mark no highlights where the app takes them away" in {
      val m = ChatEntry.message("m0", ada, self = false, "Which branch? And which tag?")
      fx(m.highlights @= Vector(MessageHighlight("Which branch?")))
      val t = transcript(Var(Vector[ChatEntry](m)))
      onScreen(t) {
        settle(t)
        def marked: Vector[String] = onFx(row(t, "m0").message.flatMap(v =>
          MessageWords.markdownOf(v.bubble.children().head)).map(_.passages().map(_.text)).getOrElse(Vector.empty))
        marked shouldBe Vector("Which branch?")
        fx(Transcript.parts.message.remove("highlights"))
        settle(t)
        marked shouldBe Vector.empty
      }
    }
  }

  "A bubble's tone (bubbleTone)" should {
    "be the app's for the messages it says, EveryUI's for the rest" in {
      val entries = Var(Vector[ChatEntry](
        ChatEntry.message("m0", ada, self = false, "Pinned."),
        ChatEntry.message("m1", ada, self = false, "Not.")))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        fx(row(t, "m0").message.get.bubble.backgroundColor()) shouldBe fx(MessageView.fill(false))
        fx(Transcript.bubbleTone @= (m => if (m.id == "m0") BubbleTone(red, blue, 2.0) else MessageView.toneOf(m)))
        settle(t)
        val b = fx(row(t, "m0").message.get.bubble)
        fx((b.backgroundColor(), b.borderColor(), b.borderWidth())) shouldBe (red, blue, 2.0)
        fx(row(t, "m1").message.get.bubble.backgroundColor()) shouldBe fx(MessageView.fill(false))
        // one transcript's own, over the app's
        fx(t.bubbleTone @= (_ => BubbleTone(blue)))
        settle(t)
        fx(row(t, "m1").message.get.bubble.backgroundColor()) shouldBe blue
      }
    }
  }

  "The buttons beside a message (Transcript.messageActions)" should {
    "offer the app's action after Copy, and none of Copy once the app takes it away" in {
      val m = ChatEntry.message("m0", ada, self = false, "Quote me.")
      val t = transcript(Var(Vector[ChatEntry](m)))
      onScreen(t) {
        var quoted = ""
        fx(t.actionsFor(m).map(_.label)) shouldBe List(ChatWords.copyMessage)
        fx(Transcript.messageActions.add(ActionProvider("quote", ctx => ctx.message.toList.map(x =>
          Action.now("quote", "Quote", MaterialIcon.FormatQuote)(() => quoted = x.text())))))
        fx(t.actionsFor(m).map(_.label)) shouldBe List(ChatWords.copyMessage, "Quote")
        fx(Transcript.messageActions.remove("copy"))
        val offered = fx(t.actionsFor(m))
        offered.map(_.label) shouldBe List("Quote")
        fx(offered.head.action())
        quoted shouldBe "Quote me."
      }
    }
  }

  "The turn header's part (parts.turnHeader)" should {
    "draw the turn the app's way in the header's place, and EveryUI's again once given back" in {
      val long = "Long enough to be taller than the view it is in, over and over. " * 40
      val entries = Var(Vector[ChatEntry](
        ChatEntry.message("q0", me, self = true, "First question"),
        ChatEntry.message("a0", ada, self = false, long)))
      val t = transcript(entries, width = 400.0, height = 300.0)
      fx {
        t.turnHeader @= Some((e: ChatEntry) => e match {
          case m: ChatEntry.Message if m.self => Some(TurnHeader(m.text))
          case _ => None
        })
        t.parts.turnHeader.render @= (ctx => TextView("Turn of " + ctx.entry.id, 12.0))
      }
      onScreen(t) {
        settle(t)
        (1 to 2).foreach { _ =>
          fx(t.list.scrollTop(t.list.top(t.list.indexOf("a0")) + 200.0))
          settle(t)
        }
        eventually(t.children().exists(c => words(c) == List("Turn of q0"))) shouldBe true
        fx(t.children().exists(_ eq t.header)) shouldBe false
        fx(t.parts.turnHeader.reset())
        fx(t.children().exists(_ eq t.header)) shouldBe true
        fx(t.children().exists(c => words(c) == List("Turn of q0"))) shouldBe false
        fx(t.header.visible()) shouldBe true
      }
    }
  }
}
