package everyui.seam

import everyui.component.*
import everyui.focus.Focus
import everyui.theme.{FocusLook, Theme}
import everyui.{Color, FxSpec, ui}
import reactify.*

/** The ring set off from what it rings (`FocusLook.ringOffset`), drawn by EveryUI's own kinds and not only by the
  * platform's ring round an app's component: an app whose design rings its focus 2 px out from a control (a web design
  * system's ring offset), as TheStreams' cards are ringed, sets it once and every button, switch, field and decorated
  * card is ringed so, the part's own edge left at rest. EveryUI's own look (None) rings each kind's edge as before. */
class RingOffsetSpec extends FxSpec {
  private val cyan = Color.fromHex("00e5ff")

  private def onScreen[T](look: FocusLook)(test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      Theme.focusLook @= look
      val c = new Container
      c.size.width @= 800.0
      c.size.height @= 600.0
      ui.children += c
      c
    }
    try test(box) finally fx {
      ui.children.clear()
      Focus.focused @= None
      Focus.visible @= false
      Theme.focusLook.reset()
    }
  }

  private def focusOn(c: Component): Unit = fx {
    Focus.visible @= true
    c.focus()
  }

  // the ring a part holds of its own: the container in it that the pointer goes through, outside its box
  private def ringOf(part: Container): Option[Container] = fx(part.children().collectFirst {
    case r: Container if r.position.left() < 0.0 && r.position.top() < 0.0 => r
  })

  "A ring set off from the part (ringOffset 2, a ring 3 wide)" should {
    "ring a button outside its box, its corner grown with it, its own edge at rest" in
      onScreen(FocusLook(ring = Some(cyan), ringWidth = Some(3.0), ringOffset = Some(2.0))) { box =>
        val b = fx {
          val b = new Button("Save")
          box.children += b
          b
        }
        val ring = ringOf(b).get
        fx((ring.position.left(), ring.position.top())) shouldBe ((-5.0, -5.0))
        fx((ring.size.width(), ring.size.height())) shouldBe fx((b.size.width() + 10.0, b.size.height() + 10.0))
        fx(ring.radius()) shouldBe fx(if (b.radius() > 0.0) b.radius() + 5.0 else 0.0)
        fx(ring.borderWidth()) shouldBe 0.0
        focusOn(b)
        fx((ring.borderColor(), ring.borderWidth())) shouldBe ((cyan, 3.0))
        // its own edge as at rest, under the ring outside it
        fx(b.borderWidth()) shouldBe 0.0
        // what it holds may hang out of it, as the ring does
        fx(b.clipsToBox()) shouldBe Some(false)
        focusOn(box)
        fx(ring.borderWidth()) shouldBe 0.0
      }
    "ring a switch, a select and a card the app decorates in the same way" in
      onScreen(FocusLook(ringWidth = Some(3.0), ringOffset = Some(2.0))) { box =>
        val (switch, select, card) = fx {
          val s = new Switch("Wi-Fi")
          val sel = new Select(List("A", "B"))
          sel.size.width @= 120.0
          sel.size.height @= 36.0
          val c = new Container
          c.focusable @= true
          c.size.width @= 120.0
          c.size.height @= 180.0
          c.radius @= 8.0
          box.children ++= List(s, sel, c)
          (s, sel, Focus.decorate(c))
        }
        List[Container](switch, select, card).foreach { part =>
          val ring = ringOf(part).get
          focusOn(part)
          fx((ring.borderColor(), ring.borderWidth())) shouldBe fx((Theme.accent(), 3.0))
          fx(ring.position.left()) shouldBe -5.0
        }
        // the select's edge at rest while ringed outside: its 1 px box
        focusOn(select)
        fx(select.borderWidth()) shouldBe 1.0
        fx(card.borderWidth()) shouldBe 0.0
        val cardRing = ringOf(card).get
        fx(cardRing.radius()) shouldBe 13.0
      }
  }

  "EveryUI's own look (no offset)" should {
    "ring each kind's edge, adding no ring of its own" in onScreen(FocusLook()) { box =>
      val b = fx {
        val b = new Button("Save")
        box.children += b
        b
      }
      ringOf(b) shouldBe None
      focusOn(b)
      fx(b.borderWidth()) shouldBe 2.5
    }
  }
}
