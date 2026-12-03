package everyui.seam

import everyui.chat.*
import everyui.component.{Button, Component, Container, ScrollContainer}
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.markdown.{BlockActionButton, Markdown, MarkdownView}
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}
import reactify.*

/** One rule for where an action shows, on every list of them (`Placement`, `Actions.placeOf`): where it says, else where
  * its list puts its actions (`Actions.natural`), else (a "menu." provider's) in the menu; a part without that place
  * offers it in the nearest it has. Before, `Actions.menu` and the composer's "+" filtered by placement, so an action
  * made with `Action.now` (whose placement was `Menu`) showed beside a message and in a block's corner all the same,
  * and the transcript routed its menu by the provider's id alone, so an action that said `Menu` showed beside the
  * message. Each list's actions are replayed where an app put them before, and where they now say:
  *  - a message: Voidcraft's Quote by `Action.now` beside it, as CONSUMING's example has it; a Pin that says `Menu`
  *    in its context menu; a "menu." provider's action that says `Hover` beside it; EveryUI's own where they were;
  *  - a Markdown block: the app's Run by `Action.now` in a code block's corner, and one that says `Menu` there too (a
  *    block has no menu);
  *  - the composer: the "+" holding the app's `plusItems` and one that says `Hover` (dropped before); a paused queue's
  *    line with the app's `queueActions` on it and one that says `Menu` in its ⋮ alone, the ⋮ shown for it however
  *    wide the line; a queued message's chip with the app's action, and one that says `Menu`, as buttons (a chip has no
  *    menu). */
class PlacementSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")

  private def under(c: Component): Vector[Component] = c +: (c match {
    case s: ScrollContainer => s.childComponents.toVector.flatMap(under) ++ under(s.content)
    case _ => c.childComponents.toVector.flatMap(under)
  })

  private def press(code: KeyCode): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false))
  }

  private def click(c: Component): Unit = fx(c.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))

  private def labelOf(c: Component): String = c match {
    case b: Button => b.label()
    case other => other.semantics().label
  }

  private def menuLabels(items: List[everyui.menu.MenuItem]): List[String] =
    items.map(i => if (i.separator) "-" else i.label)

  "A message's actions" should {
    "show beside it or in its menu as each says, and as its provider's id says where it says nothing" in {
      val m = ChatEntry.message("m1", ada, self = false, "Hi")
      val t = fx {
        val t = new Transcript(Var(Vector[ChatEntry](m)))
        t.size.width @= 800.0
        t.size.height @= 600.0
        t
      }
      try {
        val menuBefore = fx(menuLabels(t.menuFor(m)))
        val besideBefore = fx(t.actionsFor(m).map(_.label))
        fx {
          // Voidcraft's Quote, as CONSUMING has it: made with `Action.now`, beside the message as before
          t.entryActions.add(ActionProvider("quote", c => c.message.toList.map(_ =>
            Action.now("quote", "Quote", MaterialIcon.FormatQuote)(() => ()))))
          // a Pin that says it goes in the menu: there, not beside it
          t.entryActions.add(ActionProvider("pin", _ => List(Action.now("pin", "Pin", MaterialIcon.PushPin,
            placement = Placement.Menu)(() => ()))))
          // a "menu." provider's action that says it is shown: beside it, and its other one in the menu
          t.entryActions.add(ActionProvider("menu.star", _ => List(
            Action.now("star", "Star", MaterialIcon.Star, placement = Placement.Hover)(() => ()),
            Action.now("report", "Report")(() => ()))))
        }
        fx(t.actionsFor(m).map(_.label)) shouldBe besideBefore ++ List("Quote", "Star")
        fx(menuLabels(t.menuFor(m))) shouldBe menuBefore ++ List("-", "Pin", "-", "Report")
        // the list's own sides say the same
        fx(t.entryActions.shown(new MessageCtx(m, false, Some(t), () => 800.0)).map(_.id)) should contain allOf
          ("quote", "star")
        // the app's function, the older way, as it was: its buttons beside the message, the menu still the list's
        fx(t.messageActions @= (_ => List(MessageAction(MaterialIcon.Reply, "Reply", () => ()))))
        fx(t.actionsFor(m).map(_.label)) shouldBe besideBefore ++ List("Quote", "Star")
        fx(menuLabels(t.menu()(m))) shouldBe menuBefore ++ List("-", "Pin", "-", "Report")
        // every other transcript as EveryUI made it
        val other = fx(new Transcript(Var(Vector[ChatEntry](m))))
        fx(menuLabels(other.menuFor(m))) shouldBe menuBefore
        fx(other.actionsFor(m).map(_.label)) shouldBe besideBefore
        fx(other.dispose())
      } finally fx(t.dispose())
    }
  }

  "A Markdown block's actions" should {
    "all be buttons in its corner, a block having no menu, whatever they say" in {
      val made = fx {
        Markdown.blockActions.add(ActionProvider("run", b => if (b.kind != everyui.markdown.BlockKind.Code) Nil else
          List(Action.now("run", "Run", MaterialIcon.PlayArrow)(() => ()),
            Action.now("explain", "Explain", MaterialIcon.Info, placement = Placement.Menu)(() => ()))))
        val v = MarkdownView("```scala\nprintln(1)\n```", 600.0)
        ui.children.clear()
        ui.children += v
        v
      }
      try {
        def labels: List[String] = under(made).collect { case b: BlockActionButton => b.action.label }.toList
        eventually(labels.contains("Run")) shouldBe true
        fx(labels).filter(_ != everyui.i18n.Words("markdown.copy")) shouldBe List("Run", "Explain")
      } finally fx {
        ui.children.clear()
        made.dispose()
        Markdown.blockActions.providers.reset()
      }
    }
  }

  // ---- the composer ----
  private var made: Option[Composer] = None

  private def composer(): Composer = fx {
    made.foreach(_.dispose())
    var c: Composer = null
    c = new Composer(_ => (), touch = false)
    made = Some(c)
    c.queueWhileBusy @= true
    c.queueSettle @= 0.05
    c.queueStartWait @= 5.0
    ui.children.clear()
    Focus.focused @= None
    ui.children += c
    c.focusField()
    c
  }

  private def restored[T](test: => T): T =
    try test finally fx {
      Composer.addActions.providers.reset()
      Composer.pausedActions.providers.reset()
      Composer.draftActions.providers.reset()
      made.foreach(_.dispose())
      made = None
      ui.children.clear()
      Focus.focused @= None
      var n = 0
      while (everyui.component.Modal.showing && n < 5) {
        everyui.component.Modal.close()
        n += 1
      }
    }

  private def write(c: Composer, words: String): Unit = {
    fx(c.text @= words)
    press(KeyCode.ENTER)
  }

  // (on the FX thread)
  private def lineOf(c: Composer): DraftQueue = under(c).collect { case q: DraftQueue => q }.head
  private def line(c: Composer): DraftQueue = fx(lineOf(c))

  // A and B queued, then paused by Stop, the reply over
  private def paused(): Composer = {
    val c = composer()
    fx(c.busy @= true)
    List("A", "B").foreach(w => write(c, w))
    fx(c.stop())
    fx(c.busy @= false)
    c
  }

  "A composer's actions" should {
    "all be entries of the \"+\" menu, the app's as before and one that says it is shown no longer dropped" in
      restored {
        val c = composer()
        fx(c.plusItems @= List(ComposerItem("Import a chat")))
        val before = fx(menuLabels(c.plusEntries))
        before.last shouldBe "Import a chat"
        fx(c.addActions.add(ActionProvider("poll", (_: Composer) =>
          List(Action.now("poll", "Start a poll", placement = Placement.Hover)(() => ())))))
        fx(menuLabels(c.plusEntries)) shouldBe before ++ List("-", "Start a poll")
      }

    "show a paused queue's own on its line, the app's after them, and one that says Menu in its ⋮ alone" in restored {
      val c = paused()
      var tools = 0
      fx(c.queueActions @= List(QueueAction("Stop tools", () => tools += 1)))
      fx(c.size.width @= 900.0)
      val q = line(c)
      fx(q.shown.map(labelOf)) shouldBe List("Resume", "Send next", "Clear queue", "Stop tools")
      // the app's Export, said to go in the menu: the ⋮ comes for it, wide as the line is, and holds it alone
      var exported = 0
      fx(c.pausedActions.add(ActionProvider("export", (_: Composer) =>
        List(Action.now("export", "Export queue", placement = Placement.Menu)(() => exported += 1)))))
      eventually(q.shown.lastOption.exists(_ eq q.moreButton)) shouldBe true
      fx(q.shown.dropRight(1).map(labelOf)) shouldBe List("Resume", "Send next", "Clear queue", "Stop tools")
      click(fx(q.moreButton))
      val menu = fx(everyui.component.Modal.top.collect { case m: everyui.menu.Menu => m }).get
      fx(menu.rows.map(_.item.label)) shouldBe List("Export queue")
      fx(menu.rows.head.chosen @= (()))
      exported shouldBe 1
      // narrow: what does not fit before it, in order
      fx(c.size.width @= 360.0)
      val kept = fx(q.shown.drop(1).dropRight(1).map(labelOf))
      click(fx(q.moreButton))
      val again = fx(everyui.component.Modal.top.collect { case m: everyui.menu.Menu => m }).get
      fx(again.rows.map(_.item.label)) shouldBe
        List("Send next", "Clear queue", "Stop tools").drop(kept.length) :+ "Export queue"
    }

    "show a queued message's actions on its chip, one that says Menu too, a chip having no menu" in restored {
      val c = composer()
      fx(c.busy @= true)
      write(c, "A")
      fx(c.queuedActions @= (_ => List(QueuedAction(MaterialIcon.Send, "Send now", () => false))))
      fx(c.draftActions.add(ActionProvider("pin", (_: QueuedCtx) =>
        List(Action.now("pin", "Pin", MaterialIcon.PushPin, placement = Placement.Menu)(() => ()))), before = "queue"))
      eventually(lineOf(c).all.headOption.exists(_.actionButtons.map(_.tooltip()).toList == List("Send now", "Pin"))) shouldBe
        true
      fx(c.busy @= false)
    }
  }
}
