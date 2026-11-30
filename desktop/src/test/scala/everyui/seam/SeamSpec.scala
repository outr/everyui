package everyui.seam

import everyui.component.*
import everyui.event.{Key, KeyEvent}
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.keymap.{Chord, Keymap}
import everyui.render.Nodes
import everyui.theme.{Icons, Lighting, Shape, Theme}
import everyui.{FxSpec, ui}
import reactify.*

/** The seams' kernel (`everyui.seam`), each kind's semantics: a default followed until set and again after a reset,
  * an instance's over the app's, a decorator over a replacement and in order, places and providers in order and taken
  * away by id, keys rebound and unbound app-wide and per instance and dispatched in order, a signal's intercept, and
  * nothing kept listening once the component that owns a seam is disposed. */
class SeamSpec extends FxSpec {
  private def words(text: String): TextView = {
    val t = new TextView
    t.content @= text
    t
  }

  private def said(c: Component): String = c match {
    case t: TextView => t.content()
    case box: Container => box.children().map(said).mkString("[", ",", "]")
    case _ => "?"
  }

  // around `drawn`, marked by `mark`
  private def wrapped(mark: String, drawn: Component): Component = {
    val box = new Container
    box.children ++= Vector(words(mark), drawn)
    box
  }

  private def reactionsOf(v: Reactive[?]): Int = v.reactions().size

  "A Policy" should {
    "follow its default until set, keep what it was set to, and follow again after a reset" in fx {
      val app = Var(2.0)
      val p = Policy.follow(app)
      p() shouldBe 2.0
      app @= 3.0
      p() shouldBe 3.0
      p @= 5.0
      app @= 4.0
      p() shouldBe 5.0
      p.reset()
      p() shouldBe 4.0
      app @= 6.0
      p() shouldBe 6.0
    }
    "stop following once the component that owns it is disposed" in fx {
      val app = Var(1)
      val before = reactionsOf(app)
      val box = new Container
      val p = box.own(Policy.follow(app))
      reactionsOf(app) shouldBe before + 1
      box.dispose()
      reactionsOf(app) shouldBe before
      app @= 2
      p() shouldBe 1
    }
  }

  "A Token" should {
    "hold EveryUI's value until the app sets its own, and go back to it on a reset" in fx {
      Theme.shape() shouldBe Shape()
      Theme.shape().corner(None, 8.0) shouldBe 8.0
      Theme.shape @= Shape(card = Some(10.0), scale = 0.5)
      Theme.shape().corner(Theme.shape().card, 12.0) shouldBe 10.0
      Theme.shape().corner(Theme.shape().menu, 8.0) shouldBe 4.0
      Theme.shape.reset()
      Theme.shape() shouldBe Shape()
      Icons.close() shouldBe MaterialIcon.Close
      Theme.lighting() shouldBe Lighting.keys
      Theme.monoFamily() shouldBe "Roboto Mono"
    }
    "be followed by a kind's Policy worked out from it" in fx {
      val radius = new Policy(Theme.shape().corner(Theme.shape().dialog, 12.0))
      radius() shouldBe 12.0
      Theme.shape @= Shape(dialog = Some(10.0))
      radius() shouldBe 10.0
      Theme.shape.reset()
      radius() shouldBe 12.0
    }
  }

  "A Presenter" should {
    "do it EveryUI's way until the app gives its own, and EveryUI's again once it is taken away" in fx {
      val shown = new Presenter[String, String](s => "own " + s)
      shown.present("a") shouldBe "own a"
      shown @= Some(s => "app " + s + " after " + shown.fallback(s))
      shown.present("b") shouldBe "app b after own b"
      shown @= None
      shown.present("c") shouldBe "own c"
    }
  }

  "A Registry" should {
    "find EveryUI's own, let the app's replace one, and put it back when the app's is taken away" in fx {
      val languages = new Registry[String](List("scala" -> "own scala"))
      languages("scala") shouldBe Some("own scala")
      languages("ansi") shouldBe None
      val undo = languages.register("scala")("app scala")
      val added = languages.register("ansi")("app ansi")
      languages("scala") shouldBe Some("app scala")
      undo()
      languages("scala") shouldBe Some("own scala")
      // an undo after something newer was registered leaves the newer
      languages.register("ansi")("newer ansi")
      added()
      languages("ansi") shouldBe Some("newer ansi")
      languages.reset()
      languages("ansi") shouldBe None
    }
  }

  "A Part" should {
    "draw its default, the app's replacement, and decorators over either in order, each taken away by its undo" in fx {
      val part = new Part[String](s => words(s))
      said(part("hi")) shouldBe "hi"
      val outer = part.decorate("outer")((_, d) => wrapped("o", d))
      part.decorate("inner")((_, d) => wrapped("i", d))
      said(part("hi")) shouldBe "[i,[o,hi]]"
      part.render @= (s => words(s.toUpperCase))
      said(part("hi")) shouldBe "[i,[o,HI]]"
      // a decorator given again under its id keeps its place
      part.decorate("outer")((_, d) => wrapped("O", d))
      said(part("hi")) shouldBe "[i,[O,HI]]"
      outer()
      said(part("hi")) shouldBe "[i,[O,HI]]"
      part.remove("outer")
      said(part("hi")) shouldBe "[i,HI]"
      part.reset()
      said(part("hi")) shouldBe "hi"
    }
    "derive an instance's that follows the app's drawing until set, its own decorators after the app's" in fx {
      val app = new Part[String](s => words(s))
      val owner = new Container
      val mine = app.derive(owner)
      app.decorate("app")((_, d) => wrapped("a", d))
      mine.decorate("mine")((_, d) => wrapped("m", d))
      said(mine("x")) shouldBe "[m,[a,x]]"
      said(app("x")) shouldBe "[a,x]"
      app.render @= (s => words(s + "!"))
      said(mine("x")) shouldBe "[m,[a,x!]]"
      mine.render @= (s => words(s + "?"))
      app.render @= (s => words(s + "."))
      said(mine("x")) shouldBe "[m,[a,x?]]"
      mine.render.reset()
      said(mine("x")) shouldBe "[m,[a,x.]]"
      val listening = reactionsOf(app.render)
      owner.dispose()
      reactionsOf(app.render) shouldBe listening - 1
    }
  }

  "A Slot" should {
    "hold nothing, or EveryUI's default, until filled, an instance's over the app's" in fx {
      val app = Slot.empty[String]
      val mine = Slot.follow(app)
      mine.view("a") shouldBe None
      app @= (s => Some(words("app " + s)))
      mine.view("a").map(said) shouldBe Some("app a")
      mine @= (s => Some(words("mine " + s)))
      mine.view("a").map(said) shouldBe Some("mine a")
      mine.reset()
      mine.view("a").map(said) shouldBe Some("app a")
    }
  }

  "A Stack" should {
    "show its places in order, put one before another, and take one away by id or undo" in fx {
      val stack = new Stack[String](List(StackItem("one", s => Some(words("1" + s))),
        StackItem("two", s => Some(words("2" + s))), StackItem("none", _ => None)))
      stack.views("x").map(said) shouldBe List("1x", "2x")
      val undo = stack.add(StackItem("half", s => Some(words("h" + s))), before = "two")
      stack.views("x").map(said) shouldBe List("1x", "hx", "2x")
      stack.remove("one")
      stack.views("x").map(said) shouldBe List("hx", "2x")
      undo()
      stack.views("x").map(said) shouldBe List("2x")
      stack.add(StackItem("end", s => Some(words("e" + s))))
      stack.items().map(_.id) shouldBe List("two", "none", "end")
    }
    "derive an instance's that follows the app's until changed, and lets go once its owner is disposed" in fx {
      val app = new Stack[String](List(StackItem("one", s => Some(words(s)))))
      val owner = new Container
      val mine = app.derive(owner)
      app.add(StackItem("two", s => Some(words(s))))
      mine.items().map(_.id) shouldBe List("one", "two")
      mine.remove("one")
      app.add(StackItem("three", s => Some(words(s))))
      mine.items().map(_.id) shouldBe List("two")
      mine.items.reset()
      mine.items().map(_.id) shouldBe List("one", "two", "three")
      val listening = reactionsOf(app.items)
      owner.dispose()
      reactionsOf(app.items) shouldBe listening - 1
    }
  }

  "Actions" should {
    "give each provider's actions in order, put one first, take one away, and make a menu ruled between providers" in {
      fx {
        val copy = ActionProvider[String]("copy", s => List(Action.now("copy", "Copy " + s)(() => ())))
        val edits = ActionProvider[String]("edit", s => List(
          Action.now("edit", "Edit")(() => ()),
          Action.now("pin", "Pin", placement = Placement.Hover)(() => ())))
        val actions = new Actions[String](List(copy, edits))
        actions("a").map(_.id) shouldBe List("copy", "edit", "pin")
        actions.menu("a").map(i => if (i.separator) "-" else i.label) shouldBe List("Copy a", "-", "Edit")
        var shared = ""
        val undo = actions.add(ActionProvider("share", s => List(Action.now("share", "Share")(() => shared = s))),
          before = "copy")
        actions("a").map(_.id) shouldBe List("share", "copy", "edit", "pin")
        actions("b").head.perform()
        shared shouldBe "b"
        actions.remove("copy")
        actions("a").map(_.id) shouldBe List("share", "edit", "pin")
        undo()
        actions("a").map(_.id) shouldBe List("edit", "pin")
        actions.providers.reset()
        actions("a").map(_.id) shouldBe List("copy", "edit", "pin")
      }
    }
    "say whether one finished, at once or later" in fx {
      var finishing: Boolean => Unit = _ => ()
      val later = Action("save", "Save", done => finishing = done, done = "Saved")
      var heard: List[Boolean] = Nil
      later.run(ok => heard = heard :+ ok)
      heard shouldBe Nil
      finishing(true)
      heard shouldBe List(true)
      Action.now("now", "Now")(() => ()).run(ok => heard = heard :+ ok)
      heard shouldBe List(true, true)
    }
    "derive an instance's that follows the app's until changed" in fx {
      val app = new Actions[String](List(ActionProvider("copy", _ => List(Action.now("copy", "Copy")(() => ())))))
      val owner = new Container
      val mine = app.derive(owner)
      app.add(ActionProvider("share", _ => List(Action.now("share", "Share")(() => ()))))
      mine("a").map(_.id) shouldBe List("copy", "share")
      mine.remove("share")
      mine("a").map(_.id) shouldBe List("copy")
      app("a").map(_.id) shouldBe List("copy", "share")
      owner.dispose()
    }
  }

  // an app's own component with keys as commands, as a kind of EveryUI's has them
  private class Board extends Container {
    var did: List[String] = Nil
    val keys: Keys[Board] = Board.keys.derive()
    focusable @= true
    size.width @= 100.0
    size.height @= 100.0
    override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  }

  private object Board {
    val keys: Keys[Board] = Keys(
      new KeyCommand[Board]("board.flip", () => "Flip", List(Chord("F")), b => Some(() => b.did = b.did :+ "flip")),
      // applies only while something has been done: else the key passes on
      new KeyCommand[Board]("board.undo", () => "Undo", List(Chord("U")),
        b => if (b.did.isEmpty) None else Some(() => b.did = b.did.dropRight(1))),
      new KeyCommand[Board]("board.on", () => "On", List(Chord("Onward")), b => Some(() => b.did = b.did :+ "on")))
  }

  private def key(name: String, ctrl: Boolean = false): KeyEvent =
    KeyEvent(everyui.event.Keys.of(name), name, ctrl = ctrl)

  "Keys" should {
    "find a command by its chord, pass a key on where the command does not apply, rebound app-wide and per instance" in {
      fx {
        val a = new Board
        val b = new Board
        a.keys.find(key("F"), a).nonEmpty shouldBe true
        a.keys.find(key("U"), a) shouldBe None
        Board.keys.rebind("board.flip", Chord("R"))
        a.keys.find(key("F"), a) shouldBe None
        b.keys.find(key("R"), b).nonEmpty shouldBe true
        // this one's own chord, over the app's
        a.keys.rebind("board.flip", Chord("X"))
        a.keys.chords("board.flip") shouldBe List(Chord("X"))
        b.keys.chords("board.flip") shouldBe List(Chord("R"))
        a.keys.unbind("board.flip")
        a.keys.find(key("X"), a) shouldBe None
        a.keys.find(key("R"), a) shouldBe None
        a.keys.reset("board.flip")
        a.keys.chords("board.flip") shouldBe List(Chord("R"))
        Board.keys.reset("board.flip")
        b.keys.chords("board.flip") shouldBe List(Chord("F"))
        // an instance's own command comes before the kind's of the same id
        a.keys.add(new KeyCommand[Board]("board.flip", () => "Spin", List(Chord("F")), x => Some(() => x.did = List("spin"))))
        a.keys.find(key("F"), a).foreach(_())
        a.did shouldBe List("spin")
        b.keys.find(key("F"), b).foreach(_())
        b.did shouldBe List("flip")
      }
    }
    "mirror a direction-relative chord right to left" in fx {
      val a = new Board
      a.keys.find(key("ArrowRight"), a).nonEmpty shouldBe true
      Direction.rtl @= true
      try {
        a.keys.find(key("ArrowRight"), a) shouldBe None
        a.keys.find(key("ArrowLeft"), a).nonEmpty shouldBe true
        Chord("Onward", shift = true).label shouldBe "Shift+ArrowLeft"
      } finally Direction.rtl @= false
    }
  }

  private def press(name: String): Unit = fx {
    everyui.focus.Focus.key(name, true)
    everyui.focus.Focus.key(name, false)
  }

  "A key on what has the focus" should {
    "go to its keys, then to the keys of what it is in, the app's shortcuts and a layer before them all" in {
      val (board, inner) = fx {
        ui.children.clear()
        val board = new Board
        // a part of the board that keeps one key itself (as a field keeps its own)
        val inner = new Container {
          focusable @= true
          size.width @= 20.0
          size.height @= 20.0
          override def keepsKey(key: Key): Boolean = key == Key.Other
        }
        board.children += inner
        ui.children += board
        inner.focus()
        (board, inner)
      }
      try {
        // F on the part goes to it, which keeps it: the board's keys do not hear it
        press("F")
        fx(board.did) shouldBe Nil
        fx(inner.focusable @= false)
        val plain = fx(new Container {
          focusable @= true
          size.width @= 20.0
          size.height @= 20.0
        })
        fx {
          board.children += plain
          plain.focus()
        }
        press("F")
        fx(board.did) shouldBe List("flip")
        // the app's shortcut beats the board's key; a layer beats the app's
        var heard: List[String] = Nil
        fx(Keymap.global.add("app.f", "F", Chord("F")){ heard = heard :+ "global" })
        press("F")
        heard shouldBe List("global")
        val layer = new Keymap
        layer.add("layer.f", "F", Chord("F")){ heard = heard :+ "layer" }
        val off = fx(Keymap.layer(layer))
        press("F")
        heard shouldBe List("global", "layer")
        fx(off())
        fx(Keymap.global.remove("app.f"))
        press("F")
        fx(board.did) shouldBe List("flip", "flip")
        // where the command does not apply, the key passes on as though unbound
        fx(board.did = Nil)
        var down = 0
        fx(plain.event.key.down.attach(_ => down += 1))
        fx(everyui.focus.Focus.key("U", true)) shouldBe false
        fx(everyui.focus.Focus.key("U", false))
        down shouldBe 1
        fx(board.did) shouldBe Nil
      } finally fx {
        ui.children.clear()
        everyui.focus.Focus.focused @= None
      }
    }
  }

  "A Signal" should {
    "run EveryUI's handling and then tell its listeners, unless the app's intercept takes it" in fx {
      val opened = new Signal[String]
      var own: List[String] = Nil
      var heard: List[String] = Nil
      opened.attach(s => heard = heard :+ s)
      opened.emit("a")(s => own = own :+ s) shouldBe Handled.No
      opened.intercept @= Some(s => if (s == "mine") Handled.Yes else Handled.No)
      opened.emit("mine")(s => own = own :+ s) shouldBe Handled.Yes
      opened.emit("b")(s => own = own :+ s) shouldBe Handled.No
      own shouldBe List("a", "b")
      heard shouldBe List("a", "mine", "b")
    }
  }
}
