package everyui.seam

import everyui.Color
import everyui.async.Task
import everyui.component.*
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.kit.TabBar
import everyui.menu.{Menu, MenuItem, MenuRow}
import everyui.picker.FilterPicker
import everyui.render.Nodes
import everyui.table.{GridColumn, VirtualTable}
import everyui.theme.{Lighting, Theme}
import everyui.{FxSpec, ui}
import reactify.*

/** The rule for when a row is lit as one Policy (`Theme.lighting`, each kind's `lighting`), done app-side: an app that
  * wants the cursor lit wherever the focus is, a click's too (what Matt's rulings of 2026-10-21 and 2026-11-29 took
  * away), or no row shaded under a resting mouse, sets the value, for every kind at once or for one alone, and EveryUI
  * changes no code. Today's rule is the default, which every other spec of these kinds holds it to. */
class LightingSpec extends FxSpec {
  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  // a press of the pointer, as a click begins: the keys no longer move the focus (each press somewhere of its own)
  private var presses = 0
  private def pressed(): Unit = fx {
    presses += 1
    Focus.pointerDown(PointerEvent(PointerKind.Down, 1.0 + presses, 1.0))
    Focus.pointerUp()
  }

  /** A focusable card on the screen, focused, for what opens to give the focus back to; all taken away after, and the
    * app's lighting EveryUI's again. */
  private def onScreen[T](test: Component => T): T = {
    val card = fx {
      ui.children.clear()
      val c = new Component(Nodes.container())
      c.focusable @= true
      c.size.width @= 100.0
      c.size.height @= 40.0
      c.position.left @= 50.0
      c.position.top @= 50.0
      ui.children += c
      c.focus()
      c
    }
    try test(card) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Theme.lighting.reset()
    }
  }

  private val three = List(MenuItem("One"), MenuItem("Two"), MenuItem("Three"))

  private def grounds(menu: Menu): List[String] = fx(menu.rows.map { r =>
    if (r.backgroundColor() == MenuRow.fill(focused = true, active = false)) "lit" else "clear"
  })

  "The app's lighting (Theme.lighting)" should {
    "light a menu's focused entry as a click opens it, once the app says the focus is lit however it came" in onScreen {
      card =>
        pressed()
        grounds(fx(Menu.below(card, three))) shouldBe List("clear", "clear", "clear")
        fx(Modal.close())
        fx(Theme.lighting @= Lighting.focus)
        pressed()
        val menu = fx(Menu.below(card, three))
        grounds(menu) shouldBe List("lit", "clear", "clear")
        // back to EveryUI's rule, and the menu up follows it
        fx(Theme.lighting.reset())
        grounds(menu) shouldBe List("clear", "clear", "clear")
    }
    "light the cursor's row of a list a click focused, in every list" in onScreen { _ =>
      val items = Var(Vector("a", "b", "c"))
      val t = fx {
        val t = new VirtualTable[String](items, identity, identity,
          Vector(GridColumn.text[String]("name", "Name", 200.0)(identity)))
        ui.children += t
        t.size.width @= 400.0
        t.size.height @= 300.0
        t
      }
      def ground(): Color = fx(t.list.rowAt(0).get.backgroundColor())
      pressed()
      fx(t.list.focus())
      fx(t.list.current()) shouldBe Some("a")
      ground() shouldBe Color.Clear
      fx(Theme.lighting @= Lighting.focus)
      ground() should not be Color.Clear
    }
    "light a picker's cursor row as a click puts it up, and shade no row under a mouse where it says" in onScreen { _ =>
      fx(Theme.lighting @= Lighting(Lighting.focus.cursor, hover = false))
      pressed()
      val p = fx(new FilterPicker[String](q => Task.pure(Vector("Auto", "Opus").filter(_.contains(q))), identity,
        identity, debounce = 0.0))
      fx(p.open())
      fx(p.lit()) shouldBe true
      fx(p.list.hoverShades()) shouldBe false
      fx(p.close())
    }
    "light a tab a click focused" in onScreen { _ =>
      val bar = fx {
        val b = new TabBar(Var("a"), 400.0)
        b.add("a", "Alpha")
        b.add("b", "Beta")
        ui.children += b
        b
      }
      pressed()
      fx(bar("b").get.focus())
      fx(bar("b").get.lit()) shouldBe false
      fx(Theme.lighting @= Lighting.focus)
      fx(bar("b").get.lit()) shouldBe true
    }
  }

  "One component's lighting" should {
    "follow the app's until set, light that one alone once set, and follow again after a reset" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, three))
      fx(menu.lighting()) shouldBe Lighting.keys
      fx(menu.lighting @= Lighting.focus)
      grounds(menu) shouldBe List("lit", "clear", "clear")
      // the app's rule changing leaves the one given its own as it is
      fx(Theme.lighting @= Lighting(Lighting.keys.cursor, hover = false))
      fx(menu.lighting()) shouldBe Lighting.focus
      fx(menu.lighting.reset())
      fx(menu.lighting().hover) shouldBe false
      grounds(menu) shouldBe List("clear", "clear", "clear")
    }
    "reach a submenu from the menu it opened from" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, List(MenuItem.sub("More", three))))
      fx(menu.lighting @= Lighting.focus)
      press("ArrowDown")
      press("ArrowRight")
      val sub = fx {
        var at: Option[Component] = Focus.focused()
        while (at.exists(c => !c.isInstanceOf[Menu])) at = at.get.parent()
        at.collect { case m: Menu => m }.get
      }
      (sub eq menu) shouldBe false
      fx(sub.lighting()) shouldBe Lighting.focus
      grounds(sub) shouldBe List("lit", "clear", "clear")
    }
  }
}
