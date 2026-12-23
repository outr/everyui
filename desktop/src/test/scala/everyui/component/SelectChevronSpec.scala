package everyui.component

import everyui.component.types.{Semantics, TextOverflow}
import everyui.event.{Pointer, PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.menu.Menu
import everyui.render.{Host, Platform}
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent}

/** A select's down chevron (`Select.chevron`), on the desktop's real nodes: drawn at its trailing edge where a press
  * puts its choices up, by default; not where it steps in place (`Select.inPlace`) nor with the
  * setting off; the words kept to the room before it, long ones wrapped there; at the leading edge right to left;
  * passed by by a screen reader, the select named as before; a press on it putting the choices up as a press on the
  * box does; faded with the select out of use. And EveryUI's own presentation off the web (`Select.ownWay`): a click
  * puts the choices up as a menu on the desktop and where a remote drives the app. */
class SelectChevronSpec extends FxSpec {
  private val three = List("Low", "Medium", "High")

  // a select on the screen, on a platform as `args` say (remote=true: a television), made after they are set
  private def onScreen[T](args: (String, String)*)(make: => Select)(test: Select => T): T = {
    val was = fx(Host.args)
    val select = fx {
      Host.args = was ++ args
      ui.children.clear()
      val box = new Container
      box.size.width @= 600.0
      box.size.height @= 400.0
      box.position.left @= 40.0
      box.position.top @= 20.0
      ui.children += box
      val s = make
      s.size.width @= 180.0
      s.size.height @= 36.0
      s.position.left @= 20.0
      s.position.top @= 20.0
      box.children += s
      s
    }
    try test(select) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Pointer.finger = false
      Pointer.usedAt = -1.0e9
      Direction.rtl @= false
      Select.defaults.presentation.reset()
      Select.defaults.chevron.reset()
      Host.args = was
    }
  }

  private def plain: Select = new Select(three)

  private def mouse(): Unit = {
    Pointer.usedAt = Platform.ticks()
    Pointer.finger = false
  }

  // the chosen option's words: the select's words, not its chevron
  private def words(s: Select): TextView = fx(s.children().collectFirst {
    case t: TextView if !t.isInstanceOf[MaterialIconView] => t
  }.get)

  private def drawn(s: Select): Boolean = fx(s.chevronView.visible())

  private def inset: Double = fx(Theme.density().of(Select.inset))

  private def menuUp: Option[Menu] = fx(Modal.top.collect { case m: Menu => m })

  // a mouse's press and release on the chevron's own node, as JavaFX sends them to what is under the pointer
  private def pressOnChevron(s: Select): Unit = fx {
    mouse()
    val node = s.chevronView.node.fx
    for (kind <- List(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED))
      javafx.event.Event.fireEvent(node, new MouseEvent(kind, 4.0, 4.0, 4.0, 4.0, MouseButton.PRIMARY, 1, false,
        false, false, false, kind == MouseEvent.MOUSE_PRESSED, false, false, true, false,
        kind == MouseEvent.MOUSE_CLICKED, null))
  }

  "A select's chevron" should {
    "be drawn at its trailing edge by default, where a press puts its choices up" in onScreen()(plain) { s =>
      fx(Select.defaults.chevron()) shouldBe true
      drawn(s) shouldBe true
      fx(s.chevronView.icon()) shouldBe everyui.font.MaterialIcon.ExpandMore
      val (left, width, right) =
        fx((s.chevronView.absoluteLeft, s.chevronView.size.width(), s.absoluteLeft + s.size.width()))
      left + width shouldBe (right - inset) +- 0.01
      fx(s.chevronView.absoluteTop + s.chevronView.size.height() / 2.0) shouldBe
        fx(s.absoluteTop + s.size.height() / 2.0) +- 0.01
    }
    "not be drawn where it steps in place" in onScreen()(plain) { s =>
      fx(s.presentation @= Select.inPlace)
      drawn(s) shouldBe false
      // the words have the whole box again
      fx(words(s).size.width()) shouldBe fx(s.size.width() - inset * 2.0) +- 0.01
      fx(s.presentation.reset())
      drawn(s) shouldBe true
    }
    "not be drawn with the setting off, for one select or for every one" in onScreen()(plain) { s =>
      fx(s.chevron @= false)
      drawn(s) shouldBe false
      fx(words(s).size.width()) shouldBe fx(s.size.width() - inset * 2.0) +- 0.01
      fx(s.chevron.reset())
      drawn(s) shouldBe true
      fx(Select.defaults.chevron @= false)
      val other = fx {
        val o = new Select(three)
        o.size.width @= 180.0
        o.size.height @= 36.0
        s.parent().get.asContainer.get.children += o
        o
      }
      drawn(other) shouldBe false
    }
    "keep the words to the room before it, long ones wrapped inside that room" in onScreen()(
      new Select(List("A choice whose words run far past the end of the box it is drawn in", "B"))) { s =>
      val w = words(s)
      // the words wrap as words do by default (Matt's ruling, 2026-10-27), never cut to one line by the chevron
      fx(w.textOverflow()) shouldBe fx(TextOverflow.default())
      fx(w.absoluteLeft) shouldBe fx(s.absoluteLeft + inset) +- 0.01
      fx(w.absoluteLeft + w.size.width()) should be <= fx(s.chevronView.absoluteLeft)
      fx(w.size.width()) should be < fx(s.size.width() - inset * 2.0)
      // the long option takes more lines than the short one, in the same room
      var long = 0.0
      eventually {
        long = w.size.height()
        long > w.font.size() * 1.5
      } shouldBe true
      fx(s.selected @= 1)
      eventually(w.size.height() < long) shouldBe true
      fx(w.absoluteLeft + w.size.width()) should be <= fx(s.chevronView.absoluteLeft)
    }
    "stand at the leading edge right to left, the words after it" in onScreen()(plain) { s =>
      fx(Direction.rtl @= true)
      fx(s.chevronView.absoluteLeft) shouldBe fx(s.absoluteLeft + inset) +- 0.01
      val w = words(s)
      fx(w.absoluteLeft) should be >= fx(s.chevronView.absoluteLeft + s.chevronView.size.width())
      fx(w.absoluteLeft + w.size.width()) shouldBe fx(s.absoluteLeft + s.size.width() - inset) +- 0.01
      fx(Direction.rtl @= false)
      fx(s.chevronView.absoluteLeft + s.chevronView.size.width()) shouldBe
        fx(s.absoluteLeft + s.size.width() - inset) +- 0.01
    }
    "be passed by by a screen reader, the select named as before" in onScreen()(plain) { s =>
      fx(s.chevronView.readerHidden()) shouldBe true
      fx(s.chevronView.focusable()) shouldBe false
      fx(s.semantics()) shouldBe Semantics.button("")
      fx(s.label @= "Priority")
      fx(s.semantics()) shouldBe Semantics.button("Priority, Low")
      fx(s.chevron @= false)
      fx(s.semantics()) shouldBe Semantics.button("Priority, Low")
    }
    "put the choices up when pressed, as a press on the box does" in onScreen()(plain) { s =>
      pressOnChevron(s)
      val menu = menuUp.get
      fx(menu.rows.map(r => (r.item.label, r.item.active))) shouldBe
        List(("Low", true), ("Medium", false), ("High", false))
      fx(s.selected()) shouldBe 0
      fx(Modal.close())
      fx {
        mouse()
        s.event.click @= PointerEvent(PointerKind.Click, s.absoluteLeft + 5.0, s.absoluteTop + 5.0)
      }
      menuUp.isDefined shouldBe true
      fx(menuUp.get.rows(2).chosen @= (()))
      fx(s.selected()) shouldBe 2
      fx(words(s).content()) shouldBe "High"
    }
    "fade with the select out of use, in the theme's muted words" in onScreen()(plain) { s =>
      fx(s.chevronView.color()) shouldBe fx(Theme.muted())
      fx(s.chevronView.opacity()) shouldBe 1.0
      fx(s.disabled @= true)
      fx(s.chevronView.opacity()) shouldBe fx(Theme.dim().of(Theme.dim().disabled, 0.38)) +- 0.001
      fx(s.chevronView.opacity()) should be < 1.0
      fx(s.disabled @= false)
      fx(s.chevronView.opacity()) shouldBe 1.0
    }
  }

  "A select's own presentation off the web (Select.ownWay)" should {
    "put its choices up as a menu on the desktop" in onScreen()(plain) { s =>
      fx(Select.defaults.presentation() eq Select.ownWay) shouldBe true
      fx {
        mouse()
        s.event.click @= PointerEvent(PointerKind.Click, s.absoluteLeft + 5.0, s.absoluteTop + 5.0)
      }
      val menu = menuUp.get
      fx(menu.isSheet) shouldBe false
      fx(menu.rows.map(_.item.label)) shouldBe three
      fx(s.selected()) shouldBe 0
      fx(menu.rows(1).chosen @= (()))
      fx(s.selected()) shouldBe 1
    }
    "put its choices up as a menu where a remote drives the app too, its chevron drawn" in
      onScreen("remote" -> "true")(plain) { s =>
        drawn(s) shouldBe true
        fx(s.event.click @= PointerEvent(PointerKind.Click, s.absoluteLeft + 5.0, s.absoluteTop + 5.0))
        menuUp.isDefined shouldBe true
        fx(s.selected()) shouldBe 0
      }
  }
}
