package everyui.seam

import everyui.component.{Component, Container, Modal}
import everyui.event.Key
import everyui.focus.{Focus, FocusExit, FocusTravel}
import everyui.layout.VerticalLayout
import everyui.render.Nodes
import everyui.{FxSpec, ui}
import reactify.*

/** Focus travel as a seam (`Container.focusTravel`, `Container.defaults.focusTravel`, `FocusTravel`): what a container
  * stated (`exitFocus`, `stopFocus`, `exitAction`) is EveryUI's default travel, as before; a travel of the app's is
  * asked as the arrow comes, so an exit that follows what shows needs no setting again by hand (NaboTV's detail screen
  * re-set 17 exits as its rows came and went, its game board worked out its cards' exits for each layout); and the
  * app's travel for every container wraps the stated one. A container's last focused part is readable. */
class FocusTravelSpec extends FxSpec {
  private def press(name: String): Boolean = fx(Focus.handBack(name))
  private def on(c: Component): Boolean = fx(Focus.focused().exists(_ eq c))

  private def card(name: String): Component = {
    val c = new Component(Nodes.container()) {
      override def kind: String = name
    }
    c.focusable @= true
    c.size.width @= 100.0
    c.size.height @= 40.0
    c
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

  "A container's travel" should {
    "be what it stated by default, as before: an exit, a stop, an action" in {
      val (a, b, c) = fx((card("a"), card("b"), card("c")))
      val top = fx(new Container { children += a })
      val bottom = fx(new Container { children += b; position.top @= 100.0 })
      val box = fx(new Container { children ++= List(top, bottom, c) })
      var ran = 0
      onScreen(box) {
        fx {
          top.exitFocus(Key.ArrowDown, bottom)
          top.stopFocus(Key.ArrowUp)
          top.exitAction(Key.ArrowRight, () => ran += 1)
          a.focus()
        }
        fx(top.statedExit(Key.ArrowDown)) shouldBe Some(FocusExit.To(bottom))
        fx(top.statedExit(Key.ArrowUp)) shouldBe Some(FocusExit.Stop)
        fx(top.statedExit(Key.ArrowLeft)) shouldBe None
        press("ArrowDown") shouldBe true
        on(b) shouldBe true
        fx(a.focus())
        press("ArrowUp")
        on(a) shouldBe true
        press("ArrowRight")
        ran shouldBe 1
        on(a) shouldBe true
        // what had the focus last in it, read only
        fx(bottom.lastFocused.exists(_ eq b)) shouldBe true
        fx(top.travelsOwnWay) shouldBe false
      }
    }

    "be the app's own, asked as the arrow comes, so an exit follows what shows (NaboTV's detail screen)" in {
      // the header's Down goes to the seasons where they show, else to the cast: worked out at the arrow, never re-set
      val (play, seasons, cast) = fx((card("play"), card("seasons"), card("cast")))
      val header = fx(new Container { children += play })
      val body = fx(new Container {
        layout @= Some(VerticalLayout(0.0))
        children ++= List(seasons, cast)
        position.top @= 100.0
      })
      val screen = fx(new Container { children ++= List(header, body) })
      onScreen(screen) {
        fx(header.focusTravel @= FocusTravel((box, way, from) =>
          if (way == Key.ArrowDown) Some(FocusExit.To(if (seasons.visible()) seasons else cast))
          else FocusTravel.stated.exit(box, way, from)))
        fx(play.focus())
        press("ArrowDown") shouldBe true
        on(seasons) shouldBe true
        fx {
          seasons.visible @= false
          play.focus()
        }
        press("ArrowDown") shouldBe true
        on(cast) shouldBe true
        // what it stated still holds through `stated`
        fx {
          header.stopFocus(Key.ArrowUp)
          play.focus()
        }
        press("ArrowUp")
        on(play) shouldBe true
        fx(header.travelsOwnWay) shouldBe true
        // and back to what it stated
        fx(header.focusTravel.reset())
        fx(play.focus())
        press("ArrowDown")
        on(cast) shouldBe false
      }
    }

    "be the app's for every container, wrapping what each stated (NaboTV's game board: a placed card's arrows)" in {
      // the board's cards are placed by hand, with no layout: the app's travel sends Right to the next card in reading
      // order wherever a container states nothing, for every container at once
      val cards = fx((0 until 3).toVector.map(i => card("card" + i)))
      val board = fx(new Container {
        cards.zipWithIndex.foreach { case (c, i) => c.position.left @= i * 120.0 }
        children ++= cards
      })
      onScreen(board) {
        val was = fx(everyui.component.Container.defaults.focusTravel())
        fx(everyui.component.Container.defaults.focusTravel @= FocusTravel((box, way, from) =>
          FocusTravel.stated.exit(box, way, from).orElse {
            val i = cards.indexWhere(_ eq from)
            if (way == Key.ArrowRight && i >= 0 && i < cards.length - 1) Some(FocusExit.To(cards(i + 1))) else None
          }))
        try {
          fx(cards(0).focus())
          press("ArrowRight") shouldBe true
          on(cards(1)) shouldBe true
          press("ArrowRight") shouldBe true
          on(cards(2)) shouldBe true
        } finally fx(everyui.component.Container.defaults.focusTravel @= was)
        fx(cards(0).focus())
        press("ArrowRight")
        on(cards(1)) shouldBe false
      }
    }
  }
}
