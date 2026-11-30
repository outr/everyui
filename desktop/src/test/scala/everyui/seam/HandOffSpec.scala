package everyui.seam

import everyui.component.*
import everyui.dialog.{DialogAction, DialogPanel}
import everyui.focus.{FocusSuccessor, Focus, ReturnFocus}
import everyui.layout.HorizontalLayout
import everyui.render.Nodes
import everyui.{FxSpec, ui}

/** Where the focus goes when what had it is rebuilt or what was put up closes, and when it has come to rest, done
  * app-side as NaboTV does it by hand today (76 `Platform.later(... focus())` calls, the Roku-stack deferrals): a
  * rail's `focusSuccessor` (its first card, or the same card again), a dialog's `returnFocus`, and `Focus.settled`.
  * EveryUI's own hand-offs are the defaults, which FocusFallbackSpec and the dialog specs hold them to. */
class HandOffSpec extends FxSpec {
  private final class Card(val key: String) extends Component(Nodes.container()) {
    focusable @= true
    size.width @= 100.0
    size.height @= 150.0
  }

  private def cards(keys: String*): Vector[Component] = keys.toVector.map(k => new Card(k))

  private def onScreen[T](test: Container => T): T = {
    val rail = fx {
      ui.children.clear()
      val r = new Container
      r.layout @= Some(HorizontalLayout(12.0))
      r.children ++= cards("a", "b", "c", "d")
      // (in a screen of its own: what is straight under the root is a screen, whose start says where the focus goes)
      val screen = new Container
      screen.children += r
      ui.children += screen
      // the keys move the focus, as on a remote: it moves on to what takes the place of what it was on
      Focus.visible @= true
      r
    }
    try test(rail) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Focus.visible @= false
      Container.defaults.focusSuccessor.reset()
      Container.defaults.returnFocus.reset()
    }
  }

  private def keyOf(c: Option[Component]): String = c match {
    case Some(card: Card) => card.key
    case _ => ""
  }

  "A container's focusSuccessor" should {
    "hand the focus to what took its place by default, to its first or to the same card once the app says so" in
      onScreen { rail =>
        def rebuilt(): Unit = fx {
          rail.children()(2).focus()
          rail.children @= cards("x", "c", "y", "z")
        }
        rebuilt()
        eventually(keyOf(Focus.focused()) == "y") shouldBe true
        fx(rail.focusSuccessor @= FocusSuccessor.first)
        rebuilt()
        eventually(keyOf(Focus.focused()) == "x") shouldBe true
        // the same card again, by the app's key: NaboTV's "same logical row"
        fx(rail.focusSuccessor @= FocusSuccessor((box, gone) => box.children().find(c =>
          keyOf(Some(c)) == keyOf(Some(gone)))))
        fx {
          rail.children @= cards("w", "y", "z", "q")
          rail.children()(1).focus()
        }
        fx(rail.children @= cards("q", "x", "y", "w"))
        eventually(keyOf(Focus.focused()) == "y") shouldBe true
        // and back to EveryUI's own
        fx(rail.focusSuccessor.reset())
        fx(rail.focusSuccessor()) should be theSameInstanceAs FocusSuccessor.nearest
      }
  }

  "A dialog's returnFocus" should {
    "give the focus back where it was by default, and where the app says once it says so" in onScreen { rail =>
      def dialog(): DialogPanel = new DialogPanel("Title", Nil, List(DialogAction("OK", () => Modal.close(),
        default = true)))
      fx(rail.children()(0).focus())
      fx(dialog().open())
      fx(Modal.close())
      eventually(keyOf(Focus.focused()) == "a") shouldBe true
      val panel = fx(dialog())
      fx(panel.returnFocus @= ReturnFocus(_ => Some(rail.children()(3))))
      fx(panel.open())
      fx(Modal.close())
      eventually(keyOf(Focus.focused()) == "d") shouldBe true
      // every dialog, the app's
      fx(Container.defaults.returnFocus @= ReturnFocus(_ => Some(rail.children()(1))))
      fx(dialog().open())
      fx(Modal.close())
      eventually(keyOf(Focus.focused()) == "b") shouldBe true
    }
  }

  "Focus.settled" should {
    "tell where the focus came to rest, once, a turn after the moves that brought it" in onScreen { rail =>
      var heard: List[String] = Nil
      val listening = fx(Focus.settled.attach(c => heard = heard :+ keyOf(Some(c))))
      try {
        fx {
          rail.children()(0).focus()
          rail.children()(1).focus()
          rail.children()(2).focus()
          // not yet: on a turn of its own
          heard shouldBe Nil
        }
        eventually(heard == List("c")) shouldBe true
        fx(rail.children()(3).focus())
        eventually(heard == List("c", "d")) shouldBe true
      } finally fx(Focus.settled.reactions -= listening)
    }
  }
}
