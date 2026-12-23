package everyui.seam

import everyui.async.Task
import everyui.component.*
import everyui.date.{DateField, TimeField}
import everyui.dialog.{DialogAction, DialogPanel}
import everyui.event.{Pointer, PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.menu.{Menu, MenuItem}
import everyui.picker.FilterPicker
import everyui.render.{Nodes, Platform}
import everyui.{FxSpec, ui}

/** How what goes up over the screen is put up, as one Policy shared by every kind (`presentation`, an `OverlayForm`)
  * with one sheet (`OverlaySheet`), done app-side: a menu as a sheet or covering the screen where a mouse opened it, a
  * picker and a dialog as a sheet, a date's calendar in a dialog where it would drop, a time's picker dropped, and a
  * select's choices as a menu. EveryUI's own ways are the defaults, which the specs of each kind hold them to. */
class PresentationSpec extends FxSpec {
  private def onScreen[T](test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      val c = new Container
      c.size.width @= 600.0
      c.size.height @= 400.0
      c.position.left @= 40.0
      c.position.top @= 20.0
      ui.children += c
      c
    }
    try test(box) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Pointer.finger = false
      Pointer.usedAt = -1.0e9
      Menu.defaults.presentation.reset()
      FilterPicker.defaults.presentation.reset()
      DialogPanel.defaults.presentation.reset()
      DateField.defaults.presentation.reset()
      TimeField.defaults.presentation.reset()
      Select.defaults.presentation.reset()
    }
  }

  private def anchor(box: Container): Component = fx {
    val b = new Component(Nodes.container())
    b.focusable @= true
    b.size.width @= 80.0
    b.size.height @= 30.0
    box.children += b
    b.focus()
    b
  }

  private def mouse(): Unit = {
    Pointer.usedAt = Platform.ticks()
    Pointer.finger = false
  }

  private val three = List(MenuItem("One"), MenuItem("Two"), MenuItem("Three"))

  // the grip of a sheet: a button named Close, `grip` tall
  private def grips(c: Container): Int =
    fx((c :: c.parent().flatMap(_.asContainer).toList).flatMap(_.children().toList).count {
      case g: Container => g.semantics().role == "button" && g.size.height() == OverlaySheet.grip
      case _ => false
    })

  "A menu's presentation (Menu.defaults.presentation, menu.presentation)" should {
    "drop a mouse's menu by default, and put it up as a sheet once the app says so" in onScreen { box =>
      val b = anchor(box)
      val dropped = fx {
        mouse()
        Menu.below(b, three)
      }
      fx(dropped.isSheet) shouldBe false
      fx(Modal.close())
      fx(Menu.defaults.presentation @= (_ => OverlayForm.Sheet))
      val sheet = fx {
        mouse()
        Menu.below(b, three)
      }
      fx(sheet.isSheet) shouldBe true
      val (top, height, screen) = fx((sheet.position.top(), sheet.size.height(), ui.size.height()))
      top + height shouldBe screen +- 0.5
      grips(sheet) shouldBe 1
    }
    "cover the screen where the app says so, for one menu" in onScreen { box =>
      val b = anchor(box)
      val menu = fx {
        mouse()
        Menu.below(b, three, presentation = Some(_ => OverlayForm.Full))
      }
      fx((menu.position.left(), menu.position.top())) shouldBe ((0.0, 0.0))
      fx((menu.size.width(), menu.size.height())) shouldBe fx((ui.size.width(), ui.size.height()))
      fx(Menu.defaults.presentation()) should be theSameInstanceAs Menu.ownWay
    }
    "go up in the middle of the screen where the app says so, as a remote's menu does" in onScreen { box =>
      val b = anchor(box)
      fx(Menu.defaults.presentation @= (a => if (a.asked == OverlayForm.Drop) OverlayForm.Centred else a.asked))
      val menu = fx {
        mouse()
        Menu.below(b, three)
      }
      val (left, width, screen) = fx((menu.position.left(), menu.size.width(), ui.size.width()))
      left + width / 2.0 shouldBe (screen / 2.0) +- 1.0
      fx(menu.parent().get.backgroundColor().alpha) should be > 0.0
    }
  }

  "A picker's presentation (FilterPicker.defaults.presentation)" should {
    "put it a fifth of the way down by default, and up as a sheet with its grip once the app says so" in onScreen { _ =>
      val names = Vector("a", "b")
      val centred = fx(FilterPicker.show[String](_ => Task.pure(names), identity, identity)(_ => ()))
      fx(centred.position.top()) shouldBe fx(math.max(16.0, ui.size.height() * 0.12))
      fx(centred.close())
      fx(FilterPicker.defaults.presentation @= (_ => OverlayForm.Sheet))
      val sheet = fx(FilterPicker.show[String](_ => Task.pure(names), identity, identity)(_ => ()))
      eventually(sheet.matches().size == 2) shouldBe true
      fx(sheet.position.top() + sheet.size.height()) shouldBe fx(ui.size.height()) +- 0.5
      grips(sheet) shouldBe 1
      // the grip tapped closes it
      fx(sheet.parent().flatMap(_.asContainer).get.children().collect { case g: Container if g.semantics().role == "button" => g }.head
        .event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
      fx(Modal.showing) shouldBe false
    }
  }

  "A dialog's presentation (DialogPanel.defaults.presentation, panel.presentation)" should {
    "centre it by default, and put one up as a sheet or covering the screen" in onScreen { _ =>
      def made(): DialogPanel = new DialogPanel("Title", List(new TextView { content @= "Words" }),
        List(DialogAction("OK", () => Modal.close(), default = true)))
      val centred = fx {
        val p = made()
        p.open()
        p
      }
      fx(centred.position.top() + centred.size.height() / 2.0) shouldBe fx(ui.size.height() / 2.0) +- 1.0
      fx(Modal.close())
      val sheet = fx {
        val p = made()
        p.presentation @= (_ => OverlayForm.Sheet)
        p.open()
        p
      }
      fx(sheet.position.top() + sheet.size.height()) shouldBe fx(ui.size.height()) +- 0.5
      grips(sheet) shouldBe 1
      fx(Modal.close())
      fx(DialogPanel.defaults.presentation @= (_ => OverlayForm.Full))
      val full = fx {
        val p = made()
        p.open()
        p
      }
      fx(full.position.top()) shouldBe 0.0
      fx(full.parent().get.backgroundColor()) shouldBe fx(everyui.theme.Theme.background())
    }
  }

  "A date field's and a time field's presentation" should {
    "put the calendar in a dialog where it would drop, once the app says so" in onScreen { box =>
      val field = fx {
        val f = new DateField("Due")
        box.children += f
        f
      }
      fx(field.presentation @= (_ => OverlayForm.Centred))
      fx(field.open())
      fx(Modal.top.map(_.kind)) shouldBe Some("DialogPanel")
      fx(Modal.close())
      fx(field.presentation.reset())
      fx(field.open())
      fx(Modal.top.map(_.kind)) should not be Some("DialogPanel")
    }
    "drop a time's picker from the field, its wheels setting the time, once the app says so" in onScreen { box =>
      val field = fx {
        val f = new TimeField("Arrived")
        box.children += f
        f
      }
      fx(field.open())
      fx(Modal.top.map(_.kind)) shouldBe Some("DialogPanel")
      fx(Modal.close())
      fx(TimeField.defaults.presentation @= (_ => OverlayForm.Drop))
      fx(field.open())
      fx(Modal.top.map(_.kind)) should not be Some("DialogPanel")
      fx(Modal.top.exists(p => p.absoluteTop >= field.absoluteTop)) shouldBe true
    }
  }

  "A select's presentation (Select.defaults.presentation)" should {
    "put its choices up as a menu by default, step in place at inPlace, and go up as a sheet when told" in onScreen { box =>
      val select = fx {
        val s = new Select(List("Low", "Medium", "High"))
        s.size.width @= 160.0
        s.size.height @= 36.0
        box.children += s
        s
      }
      // EveryUI's own off the web (0.1.107): a mouse's menu dropped from it
      fx {
        mouse()
        select.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0)
      }
      fx(Modal.top.collect { case m: Menu => m.isSheet }) shouldBe Some(false)
      fx(Modal.close())
      fx(select.selected()) shouldBe 0
      fx(select.presentation @= Select.inPlace)
      fx(select.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
      fx(select.selected()) shouldBe 1
      fx(Modal.showing) shouldBe false
      fx(select.presentation @= (_ => OverlayForm.Sheet))
      fx(select.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
      val menu = fx(Modal.top.collect { case m: Menu => m }.get)
      fx(menu.isSheet) shouldBe true
      fx(menu.rows.map(r => (r.item.label, r.item.active))) shouldBe
        List(("Low", false), ("Medium", true), ("High", false))
      fx(menu.rows(2).chosen @= (()))
      fx(select.selected()) shouldBe 2
    }
  }
}
