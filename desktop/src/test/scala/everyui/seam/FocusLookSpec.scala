package everyui.seam

import everyui.Color
import everyui.component.*
import everyui.date.TimeWheel
import everyui.focus.Focus
import everyui.list.ListRow
import everyui.menu.MenuRow
import everyui.render.Nodes
import everyui.split.StackedPane
import everyui.table.{GridColumn, VirtualTable}
import everyui.theme.{FocusLook, Lighting, Theme}
import everyui.{FxSpec, ui}
import reactify.*

/** How the focus is drawn, as one Token every kind reads (`Theme.focusLook`), and when, as the lighting the cursor
  * kinds already read (`Theme.lighting`) now read by a button, a select, a time's wheel, a card's header, a stacked
  * pane's header and a table's headings, done app-side: NaboTV's one focus look (a navy fill and a cyan ring, which
  * kept it on its own copies of the kit) and TheStreams' six hand-drawn rings, each by setting a value and, for an
  * app's own component, `Focus.decorate`. EveryUI's own look is the default, which every other spec holds it to. */
class FocusLookSpec extends FxSpec {
  private val navy = Color.fromHex("1a2a4f")
  private val cyan = Color.fromHex("00e5ff")

  private def onScreen[T](test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      val c = new Container
      c.size.width @= 800.0
      c.size.height @= 600.0
      ui.children += c
      c
    }
    try test(box) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Focus.visible @= false
      Theme.focusLook.reset()
      Theme.lighting.reset()
    }
  }

  /** `c` focused as the keys focus it (`keys`), or as the app or a click does. */
  private def focusOn(c: Component, keys: Boolean): Unit = fx {
    Focus.visible @= keys
    c.focus()
  }

  private def button(box: Container, style: ButtonStyle = ButtonStyle.Tonal): Button = fx {
    val b = new Button("Save", () => (), style)
    box.children += b
    b
  }

  // a NaboTV tile, as its `Tile` draws one by hand, now its own component the look decorates
  private def tile(box: Container): Container = fx {
    val t = new Container
    t.focusable @= true
    t.size.width @= 160.0
    t.size.height @= 90.0
    t.radius @= 10.0
    box.children += t
    Focus.decorate(t)
  }

  "EveryUI's own focus look (FocusLook())" should {
    "draw a button, a row, a menu's entry and an app's own component as before" in onScreen { box =>
      val b = button(box)
      focusOn(b, keys = true)
      fx((b.backgroundColor(), b.borderColor(), b.borderWidth())) shouldBe fx((Theme.controlLit(), Theme.accent(), 2.5))
      fx(ListRow.fill(selected = false, current = true, active = true, into = false)) shouldBe fx(Theme.control())
      fx(MenuRow.fill(focused = true, active = false)) shouldBe fx(Theme.controlLit())
      val half = fx(MenuRow.fill(focused = false, active = true))
      half.alpha shouldBe fx(Theme.controlLit().alpha * 0.5) +- 0.005
      val t = tile(box)
      focusOn(t, keys = true)
      fx((t.borderColor(), t.borderWidth(), t.backgroundColor())) shouldBe fx((Theme.accent(), 2.5, Color.Clear))
    }
  }

  "NaboTV's focus look (a navy fill and a cyan ring, through Theme.focusLook alone)" should {
    "be drawn by EveryUI's buttons, rows and menus and by the app's own tiles" in onScreen { box =>
      fx(Theme.focusLook @= FocusLook(ring = Some(cyan), ringWidth = Some(2.5), fill = Some(navy)))
      val tonal = button(box)
      val filled = button(box, ButtonStyle.Filled)
      List(tonal, filled).foreach { b =>
        focusOn(b, keys = true)
        fx((b.backgroundColor(), b.borderColor(), b.borderWidth())) shouldBe ((navy, cyan, 2.5))
      }
      // at rest, each its own as ever
      focusOn(box, keys = true)
      fx((tonal.backgroundColor(), tonal.borderWidth())) shouldBe fx((Theme.control(), 0.0))
      fx(filled.backgroundColor()) shouldBe fx(Theme.accent())
      // a list's cursor and a menu's entry in the navy, the menu's current choice half lit in it
      fx(ListRow.fill(selected = false, current = true, active = true, into = false)) shouldBe navy
      fx(MenuRow.fill(focused = true, active = false)) shouldBe navy
      fx(MenuRow.fill(focused = false, active = true)) shouldBe navy.withAlpha(navy.alpha * 0.5)
      // the app's tile: navy and ringed in cyan under the focus, its own ground otherwise
      val t = tile(box)
      focusOn(t, keys = true)
      fx((t.backgroundColor(), t.borderColor(), t.borderWidth())) shouldBe ((navy, cyan, 2.5))
      focusOn(tonal, keys = true)
      fx((t.backgroundColor(), t.borderWidth())) shouldBe ((Color.Clear, 0.0))
    }
  }

  "TheStreams' rings (Look.ring and five drawn by hand)" should {
    "be the look's ring round its cards, its posters and its pills, drawn only for the keys" in onScreen { box =>
      fx(Theme.focusLook @= FocusLook(ringWidth = Some(3.0)))
      // a title card whose poster is ringed, a person chip's photo, a season row, and the accent pill ringed in words
      val (card, poster) = fx {
        val c = new Container
        c.focusable @= true
        val p = new Container
        p.size.width @= 120.0
        p.size.height @= 180.0
        c.children += p
        box.children += c
        (Focus.decorate(c, on = Some(p)), p)
      }
      val pill = fx {
        val p = new Container
        p.focusable @= true
        box.children += p
        Focus.decorate(p, own = () => Theme.text(), ground = () => Theme.accent())
      }
      focusOn(card, keys = true)
      fx((poster.borderColor(), poster.borderWidth())) shouldBe fx((Theme.accent(), 3.0))
      fx(card.borderWidth()) shouldBe 0.0
      // a click's focus is not drawn (Matt's ruling of 2026-10-21)
      focusOn(card, keys = false)
      fx(poster.borderWidth()) shouldBe 0.0
      focusOn(pill, keys = true)
      fx((pill.borderColor(), pill.borderWidth(), pill.backgroundColor())) shouldBe
        fx((Theme.text(), 3.0, Theme.accent()))
      // the app's look ring colour, where it gives one, is every ring's
      fx(Theme.focusLook @= FocusLook(ring = Some(cyan), ringWidth = Some(3.0)))
      fx(pill.borderColor()) shouldBe cyan
    }
  }

  "The app's lighting (Theme.lighting) on the controls" should {
    "light a button, a select, a wheel, a card's header, a pane's header and a table's heading the app focused" in
      onScreen { box =>
        val (b, select, wheel, card, pane, table) = fx {
          val b = new Button("Save")
          val s = new Select(List("A", "B"))
          s.size.width @= 120.0
          s.size.height @= 36.0
          val w = new TimeWheel("Hour", 24, _.toString, Var(3))
          val c = new SectionCard
          c.title @= "Section"
          val p = new StackedPane("Folders", new Container)
          p.size.width @= 200.0
          val t = new VirtualTable[String](Var(Vector("a")), identity, identity,
            Vector(GridColumn.text[String]("name", "Name", 200.0)(identity)))
          t.size.width @= 400.0
          t.size.height @= 200.0
          box.children ++= List(b, s, w, c, p, t)
          (b, s, w, c, p, t)
        }
        val light = fx(card.header.children()(1))
        val heading = fx(table.header.cells.head)
        // what each draws while lit
        def lit(): List[Boolean] = fx(List(b.backgroundColor() == Theme.controlLit(), select.borderWidth() == 2.5,
          wheel.borderWidth() == 2.5, light.borderWidth() == 2.0, pane.header.borderWidth() == 1.0,
          heading.backgroundColor() == Theme.controlLit()))
        val all = List[Component](b, select, wheel, card.toggle, pane.header, heading)
        // focused by the app (or a click, where it takes it), not by the keys: none lit by default
        all.zipWithIndex.foreach { case (c, i) =>
          focusOn(c, keys = false)
          lit()(i) shouldBe false
        }
        fx(Theme.lighting @= Lighting.focus)
        all.zipWithIndex.foreach { case (c, i) =>
          focusOn(c, keys = false)
          lit()(i) shouldBe true
        }
        fx(Theme.lighting.reset())
        lit().exists(identity) shouldBe false
      }
  }
}
