package everyui.seam

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Component, Container, Modal}
import everyui.event.{Key, KeyEvent, Keys as KeyNames}
import everyui.focus.Focus
import everyui.keymap.{Chord, Keymap}
import everyui.list.VirtualList
import everyui.net.URLPath
import everyui.render.{Host, Nodes}
import everyui.task.Frames
import everyui.tree.{Tree, TreeModel}
import everyui.{FxSpec, ui}
import reactify.*

/** The apps' key requests and workarounds done app-side through the kinds' keys (`Keys`), as they would be now, EveryUI
  * changing no code: Voidcraft's mail list, which re-implemented a list's arrows to change two of them, its file tree's
  * Delete, and its three `keepsKey` copies; NaboTV's screen hooks (Back stepping out of Home, Play playing the hero),
  * each guarded by "is this the screen showing", and its components' doubled `keepsKey` and `key.down`. */
class KeysReplaySpec extends FxSpec {
  private def press(name: String, shift: Boolean = false): Boolean = fx {
    Focus.handBack(name, shift = shift)
  }

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      Focus.focused @= None
      ui.children += c
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
  }

  "Voidcraft's mail list (EmailPanel, 2026-10-29)" should {
    "step past its header and footer by the arrows, j and k, and take Gmail's letters, changing only those" in {
      // the header and the footer are rows the cursor never rests on
      val rows = Var(Vector("header") ++ (1 to 6).map("mail " + _) :+ "footer")
      val l = fx {
        val l = VirtualList.text(rows, identity[String], identity[String])
        l.size.width @= 300.0
        l.size.height @= 400.0
        l
      }
      var archived = List.empty[String]
      def step(by: Int): Unit = {
        val at = l.current().map(l.indexOf).getOrElse(-1)
        l.moveTo(math.max(1, math.min(l.count - 2, if (at < 1) 1 else at + by)), keep = true)
      }
      fx {
        // the list's own Down and Up, on this list, are the app's step; j and k step too
        l.keys.add(new KeyCommand[VirtualList.KeyCtx]("mail.down", () => "Next message",
          List(Chord("ArrowDown"), Chord("J")), _ => Some(() => step(1))))
        l.keys.add(new KeyCommand[VirtualList.KeyCtx]("mail.up", () => "Previous message",
          List(Chord("ArrowUp"), Chord("K")), _ => Some(() => step(-1))))
        // e archives the message under the cursor
        l.keys.add(new KeyCommand[VirtualList.KeyCtx]("mail.archive", () => "Archive", List(Chord("E")),
          c => c.list.current().map(k => () => archived :+= k)))
      }
      onScreen(l) {
        fx(l.focus())
        press("ArrowDown") shouldBe true
        fx(l.current()) shouldBe Some("mail 1")
        press("j") shouldBe true
        press("j") shouldBe true
        fx(l.current()) shouldBe Some("mail 3")
        press("k") shouldBe true
        press("ArrowUp") shouldBe true
        press("ArrowUp") shouldBe true
        fx(l.current()) shouldBe Some("mail 1")
        // to the end and no further: never the footer
        (1 to 9).foreach(_ => press("ArrowDown"))
        fx(l.current()) shouldBe Some("mail 6")
        press("e") shouldBe true
        archived shouldBe List("mail 6")
        // what the app did not change is the list's as ever: Shift+Up extends the choice, Home goes to the first row
        press("ArrowUp", shift = true) shouldBe true
        fx(l.selection.keys()) should contain("mail 5")
        press("Home") shouldBe true
        fx(l.current()) shouldBe Some("header")
        // and every other list is untouched
        fx(VirtualList.keys.all.map(_.id)) should not contain "mail.down"
      }
    }
  }

  "Voidcraft's file tree (FileTree, 2026-11-07)" should {
    "delete what is chosen with Delete, the tree's own keys going on as they were, without wrapping its keys" in {
      val model = new TreeModel[String](identity)
      var deleted = List.empty[String]
      val tree = fx {
        val t = new Tree(model, identity[String])
        model.setChildren(None, Vector("src", "README"))
        model.setChildren(Some("src"), Vector("Main.scala"))
        t.size.width @= 300.0
        t.size.height @= 300.0
        t.keys.add(new KeyCommand[VirtualList.KeyCtx]("files.delete", () => "Delete", List(Chord("Delete")),
          c => c.list.current().map(k => () => deleted :+= k)))
        t
      }
      onScreen(tree) {
        fx(tree.list.focus())
        press("ArrowRight") shouldBe true
        fx(tree.expanded()) should contain("src")
        press("ArrowDown")
        press("Delete") shouldBe true
        deleted shouldBe List("Main.scala")
        // Shift+Delete is not the app's
        press("Delete", shift = true) shouldBe false
      }
    }
  }

  /** Voidcraft's mail card, mail thread block and group pin each kept keys so the focus layer would not move the focus a
    * second time (EmailRow.scala:143, EmailThread.scala:256, GroupPins.scala:163), stating each key twice: once in
    * `keepsKey`, again in `key.down`. As keys, each is said once and taken, and the app may rebind it. */
  private object Card {
    val keys: Keys[Card] = Keys[Card](
      new KeyCommand[Card]("card.down", () => "Next card", List(Chord("ArrowDown")), c => c.onward(1)),
      new KeyCommand[Card]("card.up", () => "Previous card", List(Chord("ArrowUp")), c => c.onward(-1)),
      new KeyCommand[Card]("card.open", () => "Open", List(Chord("Enter")), c => Some(() => c.opened += 1)))
  }
  private class Card(val actions: Boolean) extends Container {
    focusable @= true
    size.width @= 200.0
    size.height @= 100.0
    var moved = 0
    var opened = 0
    val keys: Keys[Card] = Card.keys.derive()
    // only with its actions showing: otherwise the arrows are the focus layer's
    def onward(by: Int): Option[() => Unit] = if (actions) Some(() => moved += by) else None
    override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  }

  "Voidcraft's cards (keepsKey copies)" should {
    "take their arrows and Enter once, said once, the focus staying, and pass them on where they do not apply" in {
      val below = fx(new Container { focusable @= true; size.width @= 200.0; size.height @= 50.0; position.top @= 300.0 })
      val card = fx(new Card(actions = true))
      val plain = fx(new Card(actions = false))
      val box = fx(new Container {
        layout @= Some(everyui.layout.VerticalLayout(10.0))
        children ++= List(card, plain, below)
      })
      onScreen(box) {
        fx(card.focus())
        press("ArrowDown") shouldBe true
        press("Enter") shouldBe true
        (card.moved, card.opened) shouldBe (1, 1)
        fx(Focus.focused().exists(_ eq card)) shouldBe true
        // without its actions, Down is the focus layer's
        fx(plain.focus())
        press("ArrowDown") shouldBe true
        plain.moved shouldBe 0
        fx(Focus.focused().exists(_ eq plain)) shouldBe false
        // j for every card
        fx(Card.keys.rebind("card.down", Chord("ArrowDown"), Chord("J")))
        try {
          fx(card.focus())
          press("j") shouldBe true
          card.moved shouldBe 2
        } finally fx(Card.keys.reset("card.down"))
      }
    }
  }

  // ---- NaboTV's screens ----

  private class Home(val manager: ScreenManager) extends UIScreen {
    override def title: String = "Home"
    override def path: URLPath = URLPath("/keys/home")
    var played = 0
    var steppedOut = 0
    val hero: Component = card(0.0)
    val rail: Component = card(200.0)
    override def defaultFocus(): Component = rail
    // Back on Home walks the focus back out to the hero before it lets the app go; Play plays what the hero shows
    keys.add(new KeyCommand[UIScreen]("home.back", () => "Back", List(Chord("Back")), _ =>
      if (Focus.focused().exists(_ eq hero)) None else Some(() => {
        steppedOut += 1
        hero.focus()
      })))
    keys.add(new KeyCommand[UIScreen]("home.play", () => "Play", List(Chord("MediaPlay"), Chord("MediaPlayPause")),
      _ => Some(() => played += 1)))
    override def createUI(): Task[Unit] = Task {
      container.children ++= List(hero, rail)
    }
  }

  private class Other(val manager: ScreenManager) extends UIScreen {
    override def title: String = "Other"
    override def path: URLPath = URLPath("/keys/other")
    val button: Component = card(0.0)
    override def defaultFocus(): Component = button
    override def createUI(): Task[Unit] = Task {
      container.children += button
    }
  }

  private def card(top: Double): Component = {
    val c = new Component(Nodes.container())
    c.focusable @= true
    c.size.width @= 100.0
    c.size.height @= 100.0
    c.position.top @= top
    c
  }

  private object Manager extends ScreenManager

  "NaboTV's screen hooks (HomeScreen, PlayerScreen: 16 onBack, 6 onKey)" should {
    "be the screen's keys, heard only while it is the one with the focus, no 'is it showing' test, a dialog's Back first" in {
      val was = fx(Host.args)
      fx(Host.args = was + ("remote" -> "true"))
      try {
        val home = fx(new Home(Manager))
        val other = fx(new Other(Manager))
        fx {
          ui.children.clear()
          Focus.focused @= None
          everyui.render.Platform.pushPath("/keys/home")
          Manager.run(home, other)
        }
        eventually(Manager.active().exists(_ eq home) && Focus.focused().exists(_ eq home.rail)) shouldBe true
        // Play plays wherever the focus is on Home
        press("MediaPlay") shouldBe true
        home.played shouldBe 1
        // Back steps out to the hero, and from there is the app's (the screen manager's) as before
        press("Back") shouldBe true
        home.steppedOut shouldBe 1
        fx(Focus.focused().exists(_ eq home.hero)) shouldBe true
        // a dialog up over Home: Back closes it, and Home hears nothing
        val dialog = fx(new Container { focusable @= true; size.width @= 50.0; size.height @= 50.0 })
        fx(home.rail.focus())
        fx(Modal.over(dialog, dialog))
        press("Back") shouldBe true
        fx(Modal.showing) shouldBe false
        home.steppedOut shouldBe 1
        // another screen showing: Home's keys are not heard, with nothing taken off
        fx(Manager.show(other).startUnit())
        eventually(Focus.focused().exists(_ eq other.button)) shouldBe true
        press("MediaPlay")
        home.played shouldBe 1
        // every screen's keys, the app's for all of them, under each screen's own
        var anywhere = 0
        fx(UIScreen.keys.add(new KeyCommand[UIScreen]("app.search", () => "Search", List(Chord("F3")),
          _ => Some(() => anywhere += 1))))
        try {
          press("F3") shouldBe true
          anywhere shouldBe 1
        } finally fx(UIScreen.keys.remove("app.search"))
      }
      finally fx {
        while (Modal.showing) Modal.close()
        // (its Back, which the screen manager hears for as long as it runs, leading nowhere for the specs after)
        Manager.clearHistory()
        Frames.drive(_ => (), () => false, () => (), _ => ())
        ui.children.clear()
        Focus.focused @= None
        Focus.home @= (() => None)
        Focus.page @= (() => None)
        Keymap.shown @= (() => None)
        ScreenManager.running = None
        Host.args = was
      }
    }
  }

  "NaboTV's carousel (Carousel.scala:80, one of 22 keepsKey and key.down pairs)" should {
    "step through its titles by Left and Right while there is one that way, leaving the ends to the focus layer" in {
      object Carousel {
        val keys: Keys[Carousel] = Keys[Carousel](
          new KeyCommand[Carousel]("carousel.next", () => "Next", List(Chord("Onward")), c => c.step(1)),
          new KeyCommand[Carousel]("carousel.previous", () => "Previous", List(Chord("Backward")), c => c.step(-1)))
      }
      class Carousel(count: Int) extends Container {
        focusable @= true
        size.width @= 300.0
        size.height @= 100.0
        val index: Var[Int] = Var(0)
        def step(by: Int): Option[() => Unit] =
          if (index() + by < 0 || index() + by >= count) None else Some(() => index @= index() + by)
        override def keysFor(e: KeyEvent): Option[() => Unit] = Carousel.keys.find(e, this)
      }
      val c = fx(new Carousel(2))
      val beside = fx(new Container { focusable @= true; size.width @= 50.0; size.height @= 100.0; position.left @= 400.0 })
      val box = fx(new Container {
        layout @= Some(everyui.layout.HorizontalLayout(10.0))
        children ++= List(c, beside)
      })
      onScreen(box) {
        fx(c.focus())
        press("ArrowRight") shouldBe true
        fx(c.index()) shouldBe 1
        fx(Focus.focused().exists(_ eq c)) shouldBe true
        // at the end, Right is the focus layer's
        press("ArrowRight")
        fx(c.index()) shouldBe 1
        fx(Focus.focused().exists(_ eq beside)) shouldBe true
      }
    }
  }
}
