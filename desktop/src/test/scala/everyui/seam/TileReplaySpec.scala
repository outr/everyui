package everyui.seam

import everyui.component.*
import everyui.focus.Focus
import everyui.theme.{FocusLook, Theme}
import everyui.{Color, FxSpec, Shadow, ui}
import reactify.*

/** NaboTV's `Tile` (nabo/ui/component/Tile.scala: 121 tiles, 15 kinds built on it) done app-side through the focus
  * look, so the app can retire it: while focused, the navy behind it, a cyan ring over what it holds and a cyan glow
  * about it, all following its corner; `ring = false` keeps only the navy (a row of a menu), `glow = false` the ring
  * without the light (a portrait), and `grow` draws it larger under the focus (an avatar's 1.15). The navy, the ring
  * and the glow are one `FocusLook` the app sets as it starts, which EveryUI's own buttons take too; a tile is
  * `Focus.decorate(tile, over = true)`. */
class TileReplaySpec extends FxSpec {
  private val navy = Color.fromHex("1a2a4f")
  private val cyan = Color.fromHex("00e5ff")
  private val glow = Shadow(0.0, 0.0, 16.0, cyan.withAlpha(0.45))
  // NaboTV's look, as its app sets it as it starts
  private val nabo = FocusLook(ring = Some(cyan), ringWidth = Some(2.5), fill = Some(navy), glow = Some(glow))

  private def onScreen[T](test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      Theme.focusLook @= nabo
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

  // what NaboTV's `new Tile(corner, pressed, ring, glow, grow)` with a poster in it (`hold`) is now: its own container,
  // what it holds, then the look
  private def tile(box: Container, corner: Double, ring: Boolean = true, glows: Boolean = true,
                   grow: Option[Double] = None): (Container, Container) = fx {
    val t = new Container
    t.focusable @= true
    t.size.width @= 160.0
    t.size.height @= 90.0
    t.radius @= corner
    val poster = new Container
    poster.size.width @= 160.0
    poster.size.height @= 90.0
    poster.backgroundColor := Color.fromHex("336699")
    t.children += poster
    box.children += t
    (Focus.decorate(t, rings = ring, glows = glows, grow = grow, over = true), poster)
  }

  // the layer `over` rings: the last thing in the tile, its size and corner
  private def edge(t: Container): Container = fx(t.children().last.asInstanceOf[Container])

  "NaboTV's Tile (the navy, a cyan ring over what it holds and a cyan glow)" should {
    "be drawn by Focus.decorate over the tile's poster, following its corner" in onScreen { box =>
      val (t, poster) = tile(box, 10.0)
      val ring = edge(t)
      ring should not be theSameInstanceAs(poster)
      focusOn(t)
      fx((t.backgroundColor(), t.shadow(), t.scale())) shouldBe ((navy, Some(glow), 1.0))
      fx((ring.borderColor(), ring.borderWidth(), ring.radius())) shouldBe ((cyan, 2.5, 10.0))
      fx((ring.size.width(), ring.size.height())) shouldBe ((160.0, 90.0))
      // its poster under the ring, never ringed itself
      fx(poster.borderWidth()) shouldBe 0.0
      // at rest, nothing
      focusOn(box)
      fx((t.backgroundColor(), t.shadow(), ring.borderWidth())) shouldBe ((Color.Clear, None, 0.0))
    }
    "keep the ring over what the tile is given later (Tile.hold)" in onScreen { box =>
      val (t, _) = tile(box, 12.0)
      val ring = edge(t)
      val title = fx {
        val c = new Container
        c.size.width @= 160.0
        c.size.height @= 20.0
        t.children += c
        c
      }
      fx(t.children().last) should be theSameInstanceAs ring
      fx(t.children().contains(title)) shouldBe true
    }
    "keep only the navy without a ring (ring = false), and the ring without the light (glow = false)" in onScreen {
      box =>
        val (row, _) = tile(box, 8.0, ring = false)
        val (portrait, _) = tile(box, 20.0, glows = false)
        val (rowRing, portraitRing) = (edge(row), edge(portrait))
        focusOn(row)
        fx((row.backgroundColor(), rowRing.borderWidth(), row.shadow())) shouldBe ((navy, 0.0, None))
        focusOn(portrait)
        fx((portrait.backgroundColor(), portraitRing.borderWidth(), portrait.shadow())) shouldBe ((navy, 2.5, None))
    }
    "grow under the focus where it asks (an avatar's 1.15), or as the look says for every card" in onScreen { box =>
      val (avatar, _) = tile(box, 40.0, grow = Some(1.15))
      val (plain, _) = tile(box, 10.0)
      focusOn(avatar)
      fx((avatar.scale(), plain.scale())) shouldBe ((1.15, 1.0))
      focusOn(plain)
      fx((avatar.scale(), plain.scale())) shouldBe ((1.0, 1.0))
      fx(Theme.focusLook @= nabo.copy(grow = Some(1.08)))
      val (card, _) = tile(box, 10.0)
      focusOn(card)
      fx(card.scale()) shouldBe 1.08
    }
    "light EveryUI's own buttons in the same look, the glow about them" in onScreen { box =>
      val b = fx {
        val b = new Button("Play")
        box.children += b
        b
      }
      focusOn(b)
      fx((b.backgroundColor(), b.borderColor(), b.borderWidth(), b.shadow())) shouldBe ((navy, cyan, 2.5, Some(glow)))
      focusOn(box)
      fx(b.shadow()) shouldBe None
    }
  }

  "EveryUI's own look (no glow, no growing)" should {
    "add nothing to a decorated tile or a button" in onScreen { box =>
      fx(Theme.focusLook.reset())
      val (t, _) = tile(box, 10.0)
      val b = fx {
        val b = new Button("Play")
        box.children += b
        b
      }
      focusOn(t)
      fx((t.shadow(), t.scale())) shouldBe ((None, 1.0))
      focusOn(b)
      fx(b.shadow()) shouldBe None
    }
  }
}
