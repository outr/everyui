package everyui.seam

import everyui.async.Task
import everyui.component.*
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.{FirstArrow, Focus}
import everyui.menu.{Menu, MenuItem}
import everyui.picker.FilterPicker
import everyui.render.Nodes
import everyui.{FxSpec, ui}

/** What the first arrow does in a menu or a picker a click put up, its cursor unlit, as one Policy shared by both
  * (`FirstArrow`), done app-side: a menu's lights the entry the focus is on and a picker's moves on from the cursor's
  * row (Matt's rulings, 0dc62cda and 7fab2019) by default, and an app that wants either the other way sets the value,
  * for every menu or picker at once or for one alone. */
class FirstArrowSpec extends FxSpec {
  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private var presses = 0
  private def pressed(): Unit = fx {
    presses += 1
    // a mouse's press, whatever pointer a spec before used last: a finger's just now puts a picker up on its list
    everyui.event.Pointer.finger = false
    Focus.pointerDown(PointerEvent(PointerKind.Down, 1.0 + presses, 1.0))
    Focus.pointerUp()
  }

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
      Focus.visible @= false
      Menu.defaults.firstArrow.reset()
      FilterPicker.defaults.firstArrow.reset()
    }
  }

  private val three = List(MenuItem("One"), MenuItem("Two"), MenuItem("Three"))

  private def focusedLabel(menu: Menu): String =
    fx(menu.rows.find(r => Focus.focused().exists(_ eq r)).map(_.item.label).getOrElse(""))

  private val names: Vector[String] = (0 until 20).toVector.map(i => "File" + i.toString + ".scala")

  "A menu's first arrow (Menu.defaults.firstArrow, menu.firstArrow)" should {
    "light the entry the focus is on by default, and move on once the app says so" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, three))
      fx(menu.firstArrow()) shouldBe FirstArrow.Lights
      press("ArrowDown")
      focusedLabel(menu) shouldBe "One"
      fx(Modal.close())
      fx(Menu.defaults.firstArrow @= FirstArrow.MovesOn)
      pressed()
      val moving = fx(Menu.below(card, three))
      press("ArrowDown")
      focusedLabel(moving) shouldBe "Two"
    }
    "be one menu's own, its submenus following it, while the app's stays" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, List(MenuItem("More", submenu = three), MenuItem("Two"))))
      fx(menu.firstArrow @= FirstArrow.MovesOn)
      press("ArrowDown")
      focusedLabel(menu) shouldBe "Two"
      fx(Menu.defaults.firstArrow()) shouldBe FirstArrow.Lights
      fx(menu.firstArrow.reset())
      fx(menu.firstArrow()) shouldBe FirstArrow.Lights
    }
  }

  "A picker's first arrow (FilterPicker.defaults.firstArrow, picker.firstArrow)" should {
    "move on from the cursor's row by default, and only light it once the app says so" in onScreen { _ =>
      List(FirstArrow.MovesOn, FirstArrow.Lights).foreach { first =>
        pressed()
        val picker = fx(FilterPicker.show[String](_ => Task.pure(names), identity, identity)(_ => ()))
        if (first == FirstArrow.Lights) fx(picker.firstArrow @= first)
        eventually(picker.matches().size == 20) shouldBe true
        fx(picker.lit()) shouldBe false
        press("ArrowDown")
        fx(picker.lit()) shouldBe true
        fx(picker.list.currentItem) shouldBe Some(if (first == FirstArrow.MovesOn) "File1.scala" else "File0.scala")
        // and every arrow after it moves
        press("ArrowDown")
        fx(picker.list.currentItem) shouldBe Some(if (first == FirstArrow.MovesOn) "File2.scala" else "File1.scala")
        fx(picker.close())
      }
    }
    "follow the app's value for every picker" in onScreen { _ =>
      fx(FilterPicker.defaults.firstArrow @= FirstArrow.Lights)
      pressed()
      val picker = fx(FilterPicker.show[String](_ => Task.pure(names), identity, identity)(_ => ()))
      eventually(picker.matches().size == 20) shouldBe true
      press("ArrowDown")
      fx(picker.list.currentItem) shouldBe Some("File0.scala")
      fx(picker.close())
    }
  }
}
