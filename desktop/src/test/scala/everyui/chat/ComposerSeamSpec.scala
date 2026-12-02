package everyui.chat

import everyui.component.{Button, Component, Container, TextView}
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.seam.{Action, ActionProvider, StackItem}
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}
import reactify.*

/** A composer's seams, done app-side on the desktop's real nodes, each a past request replayed with no change to
  * EveryUI: Voidcraft's messages held by its server for a coding agent shown in the composer's own queue (its
  * `CodingAgentQueue`, a strip drawn "in the look of the composer's queue", asked 2026-11-25) as `held` messages, never
  * sent and never moved, with the app's Edit and Cancel that wait on the server, its author and its line of words; a
  * queued message's chip decorated (`queueChip`); the queue's actions with the app's first (`pausedActions`, 3b48393e)
  * and a message's without EveryUI's Edit and Remove (`draftActions`, a9e3d7fb); the row of chips with a place of the
  * app's (`chips`, `extraChips` its "app", 29b91939); and the "+" menu as `addActions`. EveryUI's own come back after
  * each. */
class ComposerSeamSpec extends FxSpec {
  private var sent: List[String] = Nil
  private var made: Option[Composer] = None

  private def make(queueing: Boolean = true): Composer = fx {
    sent = Nil
    made.foreach(_.dispose())
    var c: Composer = null
    c = new Composer(d => if (made.exists(_ eq c)) sent = sent :+ d.text, touch = false)
    made = Some(c)
    c.queueWhileBusy @= queueing
    c.queueSettle @= 0.05
    c.queueStartWait @= 5.0
    ui.children.clear()
    Focus.focused @= None
    ui.children += c
    c.focusField()
    c
  }

  // EveryUI's own back, whatever a test did
  private def restored[T](test: => T): T =
    try test finally fx {
      Composer.chips.items.reset()
      Composer.addActions.providers.reset()
      Composer.pausedActions.providers.reset()
      Composer.draftActions.providers.reset()
      Composer.queueChip.reset()
      made.foreach(_.dispose())
      made = None
      ui.children.clear()
      Focus.focused @= None
    }

  private def press(code: KeyCode, text: String = ""): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, text, text, code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, text, text, code, false, false, false,
      false))
  }

  private def write(c: Composer, words: String): Unit = {
    fx(c.text @= words)
    press(KeyCode.ENTER)
  }

  // every `T` under `c`, in tree order
  private def under[T](c: Component)(using t: scala.reflect.ClassTag[T]): Vector[T] = {
    var found = Vector.empty[T]
    var pending = List(c)
    while (pending.nonEmpty) {
      val at = pending.head
      pending = at.childComponents.toList ::: pending.tail
      at match {
        case x: T => found = found :+ x
        case _ => ()
      }
    }
    found
  }

  private def words(c: Component): Vector[String] =
    under[TextView](c).filter(v => v.visible() && !v.isInstanceOf[everyui.component.MaterialIconView]).map(_.content())
  private def line(c: Composer): DraftQueue = under[DraftQueue](c).head
  private def click(c: Component): Unit = fx(c.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
  private def labelOf(c: Component): String = c match {
    case b: Button => b.label()
    case other => other.semantics().label
  }

  "A composer's queue" should {
    "show the app's held messages before its own, never sent or moved, the app's Edit and Cancel waiting on it" in
      restored {
        val c = make()
        val where = Var("Queued: Claude Code takes it in at its next step")
        var asked: List[String] = Nil
        var answer: Option[Boolean => Unit] = None
        // Voidcraft's CodingAgentQueue, app-side: Edit and Cancel go to the server, which may refuse
        fx(c.draftActions.add(ActionProvider("held", q => q.held.toList.flatMap(h => List(
          Action("queue.edit", "Edit", done => {
            asked = asked :+ "withdraw " + h.id
            answer = Some(done)
          }, MaterialIcon.Edit),
          Action("queue.remove", "Cancel", done => {
            asked = asked :+ "cancel " + h.id
            answer = Some(ok => {
              if (ok) c.held @= c.held().filterNot(_.id == h.id)
              done(ok)
            })
          }, MaterialIcon.Close))))))
        fx(c.held @= List(HeldDraft("h1", Draft("Run the migration\nthen the seed", Nil), where, Some("Ann"))))
        val q = fx(line(c))
        val chip = fx(q.heldDrawn.head.asInstanceOf[QueueChip])
        fx(words(chip)) shouldBe Vector("Ann: Run the migration", "Queued: Claude Code takes it in at its next step")
        fx(chip.size.height()) shouldBe (QueueChip.height + QueueChip.lineRoom)
        fx(chip.handle.visible()) shouldBe false
        fx(where @= "Cancelling…")
        fx(words(chip).last) shouldBe "Cancelling…"
        // the composer's own come after it, as before
        fx(c.busy @= true)
        write(c, "A")
        fx(q.all.map(_.draft.text)) shouldBe List("A")
        fx(q.all.head.position.top()) should be >= fx(chip.size.height())
        // Delete: the app's Cancel, the chip dimmed while the server answers, taken off only once it says so
        fx(chip.focus())
        press(KeyCode.DELETE)
        asked shouldBe List("cancel h1")
        fx(chip.opacity()) shouldBe 0.6
        fx(c.held().map(_.id)) shouldBe List("h1")
        fx(answer.get(true))
        fx(c.held()) shouldBe Nil
        fx(q.heldDrawn) shouldBe Nil
        // and never sent by the composer: only its own message goes once the reply is over
        fx(c.busy @= false)
        eventually(sent == List("A")) shouldBe true
      }

    "show held messages while the composer queues nothing of its own" in restored {
      val c = make(queueing = false)
      fx(under[DraftQueue](c)).isEmpty shouldBe true
      fx(c.held @= List(HeldDraft("h1", Draft("Waiting", Nil))))
      fx(line(c).heldDrawn.length) shouldBe 1
      fx(c.held @= Nil)
      fx(under[DraftQueue](c)).isEmpty shouldBe true
    }

    "draw a queued message's chip decorated, and its own without EveryUI's Edit and Remove" in restored {
      fx(Composer.queueChip.decorate("line") { (q, chip) =>
        val box = new Container
        val note = TextView("from " + q.composer.kind, 11.0)
        note.position.top @= QueueChip.height
        box.size.width := chip.size.width()
        box.size.height := chip.size.height() + 16.0
        box.children ++= List(chip, note)
        box
      })
      val c = make()
      fx(c.busy @= true)
      List("A", "B").foreach(w => write(c, w))
      val q = fx(line(c))
      fx(q.all.map(_.draft.text)) shouldBe List("A", "B")
      // each in the box the app drew round it
      fx(q.all.map(ch => ch.parent().exists(_ eq q.list.content))) shouldBe List(false, false)
      fx(under[TextView](q).count(_.content() == "from Composer")) shouldBe 2
      fx(q.all.head.children().exists(_ eq q.all.head.editButton)) shouldBe true
      fx(c.draftActions.remove("queue"))
      eventually(q.all.forall(ch => !ch.children().exists(_ eq ch.editButton))) shouldBe true
      // E and a click edit nothing now
      click(fx(q.all.head))
      fx(c.text()) shouldBe ""
    }

    "offer the app's action first on a paused queue's line" in restored {
      val c = make()
      var stopped = 0
      fx(c.busy @= true)
      List("A", "B").foreach(w => write(c, w))
      fx(c.stop())
      fx(c.busy @= false)
      fx(c.pausedActions.add(ActionProvider("tools", (_: Composer) =>
        List(Action.now("tools", "Stop tools", MaterialIcon.Stop)(() => stopped += 1))), before = "queue"))
      fx(c.size.width @= 900.0)
      val shown = fx(line(c).shown.map(labelOf))
      shown shouldBe List("Resume", "Stop tools", "Send next", "Clear queue")
      click(fx(line(c).shown(1)))
      stopped shouldBe 1
    }
  }

  "A composer's row of chips (chips)" should {
    "hold a place of the app's before the files, and the app's chips only while their place is in it" in restored {
      val c = make(queueing = false)
      fx(c.chipsShown()) shouldBe false
      fx(c.chips.add(StackItem("model", (_: Composer) => Some(TextView("Opus", 13.0))), before = "files"))
      fx(c.chipsShown()) shouldBe true
      fx(c.extraChips @= List(ComposerChip("place", MaterialIcon.Place, "Lisbon")))
      val row = fx(under[ComposerChipView](c).head.parent().get.asInstanceOf[Container])
      fx(row.children().toList.map {
        case t: TextView => t.content()
        case v: ComposerChipView => v.chip().label
        case other => other.kind
      }) shouldBe List("Opus", "Lisbon")
      fx(c.chips.remove("app"))
      fx(row.children().toList.collect { case t: TextView => t.content() }) shouldBe List("Opus")
      fx(c.chips.remove("model"))
      fx(c.chipsShown()) shouldBe false
    }
  }

  "A composer's + menu (addActions)" should {
    "offer EveryUI's own, the app's items and an app's own provider, a rule between each" in restored {
      val c = make(queueing = false)
      fx(c.plusItems @= List(ComposerItem("Import a chat", Some(MaterialIcon.FileUpload))))
      val own = fx(c.plusEntries.map(i => if (i.separator) "-" else i.label))
      own.last shouldBe "Import a chat"
      fx(c.addActions.add(ActionProvider("poll", (_: Composer) => List(Action.now("poll", "Start a poll")(() => ())))))
      fx(c.plusEntries.map(i => if (i.separator) "-" else i.label)) shouldBe own ++ List("-", "Start a poll")
      fx(c.addActions.remove("composer"))
      fx(c.plusEntries.map(i => if (i.separator) "-" else i.label)) shouldBe List("Import a chat", "-", "Start a poll")
    }
  }
}
