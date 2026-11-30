package everyui.picker

import everyui.Color
import everyui.async.Task
import everyui.component.*
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.keymap.{Chord, Command, Keymap}
import everyui.list.ListRow
import everyui.render.{Host, Nodes}
import everyui.theme.Theme
import everyui.{FxSpec, ui}

/** A picker's row under the cursor drawn lit only once the keys move it, where a pointer is used (Matt's ruling of
  * 2026-11-29): one a click or a tap put up shows nothing lit, typing lighting nothing and Enter choosing the row all
  * the same, so that the row counts as current and the first arrow moves on from it, lighting the row it comes to
  * (his ruling of 2026-11-30, as a quick open does; a menu's first arrow only lights its entry); one a key
  * put up is lit at once, a mouse shades the row it rests on and a finger none, and on a television it is as ever. */
class PickerLitSpec extends FxSpec {
  private val models = Vector("Auto", "Haiku", "Sonnet", "Opus")

  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  // on a platform as `args` say (pointer=false: a phone's coarse touch; remote=true: a television)
  private def on[T](args: (String, String)*)(test: Component => T): T = {
    val was = fx(Host.args)
    val card = fx {
      Host.args = was ++ args
      ui.children.clear()
      val c = new Component(Nodes.container())
      c.focusable @= true
      c.size.width @= 100.0
      c.size.height @= 40.0
      ui.children += c
      c.focus()
      c
    }
    try test(card) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      everyui.event.Pointer.usedAt = -1.0e9
      everyui.event.Pointer.finger = false
      Host.args = was
    }
  }

  // a press of the pointer, as a click or a tap putting a picker up begins: the keys no longer move the focus (each
  // press somewhere of its own, so none is taken for the one before climbing on)
  private var presses = 0
  private def pressed(finger: Boolean = false): Unit = fx {
    presses += 1
    Focus.pointerDown(PointerEvent(PointerKind.Down, 1.0 + presses, 1.0, finger = finger))
    Focus.pointerUp()
  }

  private def make(inUse: String => Boolean = _ => false): FilterPicker[String] =
    fx(new FilterPicker[String](q => Task.pure(models.filter(_.toLowerCase.contains(q.toLowerCase))), identity,
      identity, debounce = 0.0, inUse = inUse))

  private def opened(p: FilterPicker[String], focusField: Option[Boolean] = None): FilterPicker[String] = {
    fx(focusField.fold(p.open())(f => p.open(focusField = f)))
    eventually(p.list.count == models.size) shouldBe true
    p
  }

  // each match's ground, in order: lit (the cursor's row drawn, chosen or under the drawn cursor), hover (a mouse on
  // it), in use (its faint accent) or clear
  private def grounds(p: FilterPicker[String]): List[String] = fx(p.list.rows.filter(_.item().nonEmpty)
    .sortBy(_.index()).map { r =>
      val c = r.backgroundColor()
      if (c == Theme.accent().withAlpha(0.3) || c == Theme.controlLit() || c == Theme.control()) "lit"
      else if (c == Theme.controlLit().withAlpha(0.6)) "hover"
      else if (c == Theme.accent().withAlpha(0.12)) "in use"
      else if (c == Color.Clear) "clear"
      else "other"
    }.toList)

  private def row(p: FilterPicker[String], name: String): ListRow[String] =
    fx(p.list.rows.find(_.item().contains(name)).get)

  "A picker a click puts up" should {
    "show nothing lit, the cursor on the first match and the focus in its field" in on() { _ =>
      pressed()
      val p = opened(make())
      fx(Focus.focused()) shouldBe Some(p.field)
      fx(p.list.current()) shouldBe Some("Auto")
      fx(p.lit()) shouldBe false
      grounds(p) shouldBe List("clear", "clear", "clear", "clear")
    }
    "light nothing as it is typed into, and choose the first match with Enter" in on() { _ =>
      pressed()
      val p = opened(make())
      var chose = List.empty[String]
      fx(p.chosen.attach(t => chose = chose :+ t))
      fx(p.words @= "o")
      eventually(p.list.count == 3) shouldBe true
      fx(p.list.current()) shouldBe Some("Auto")
      grounds(p) shouldBe List("clear", "clear", "clear")
      press("Enter")
      chose shouldBe List("Auto")
    }
    "move on from the cursor's row at the first arrow, lighting the row it comes to" in on() { _ =>
      pressed()
      val p = opened(make())
      press("ArrowDown")
      fx(p.list.current()) shouldBe Some("Haiku")
      fx(p.lit()) shouldBe true
      grounds(p) shouldBe List("clear", "lit", "clear", "clear")
      press("ArrowDown")
      fx(p.list.current()) shouldBe Some("Sonnet")
      grounds(p) shouldBe List("clear", "clear", "lit", "clear")
      press("ArrowUp")
      fx(p.list.current()) shouldBe Some("Haiku")
      fx(p.close())
      // Up from the first match stays on it, and lights it
      pressed()
      val again = opened(make())
      press("ArrowUp")
      fx(again.list.current()) shouldBe Some("Auto")
      grounds(again) shouldBe List("lit", "clear", "clear", "clear")
      fx(again.close())
      pressed()
      val paged = opened(make())
      press("PageDown")
      fx(paged.list.current()) shouldBe Some("Opus")
      grounds(paged) shouldBe List("clear", "clear", "clear", "lit")
    }
    "choose the second match with one arrow and Enter" in on() { _ =>
      // Voidcraft's release check: the field focused, the rows listed, one ArrowDown, then Enter opens the second
      pressed()
      val p = opened(make())
      var chose = List.empty[String]
      fx(p.chosen.attach(t => chose = chose :+ t))
      fx(Focus.focused()) shouldBe Some(p.field)
      press("ArrowDown")
      press("Enter")
      chose shouldBe List("Haiku")
      fx(Modal.showing) shouldBe false
    }
    "keep the one in use apart, in its ring, and move on from it at the first arrow" in on() { _ =>
      pressed()
      val p = opened(make(_ == "Sonnet"))
      fx(p.list.current()) shouldBe Some("Sonnet")
      grounds(p) shouldBe List("clear", "clear", "in use", "clear")
      val sonnet = row(p, "Sonnet")
      fx(sonnet.borderWidth()) shouldBe ListRow.inUseRing
      press("ArrowDown")
      fx(p.list.current()) shouldBe Some("Opus")
      grounds(p) shouldBe List("clear", "clear", "in use", "lit")
      press("ArrowUp")
      fx(p.list.current()) shouldBe Some("Sonnet")
      grounds(p) shouldBe List("clear", "clear", "lit", "clear")
    }
    "shade the row a mouse rests on, and none a finger touched" in on() { _ =>
      pressed()
      val p = opened(make())
      // the pointer over the list, at a row's middle (in the root's coordinates)
      def at(name: String): Double = fx {
        val r = p.list.rows.find(_.item().contains(name)).get
        r.absoluteTop + r.size.height() / 2.0
      }
      def over(name: String, finger: Boolean = false): Unit = {
        val y = at(name)
        fx(p.list.event.pointer.move @= PointerEvent(PointerKind.Move, p.list.absoluteLeft + 20.0, y, finger = finger))
      }
      over("Haiku")
      grounds(p) shouldBe List("clear", "hover", "clear", "clear")
      fx(p.list.current()) shouldBe Some("Auto")
      fx(p.list.event.pointer.leave @= PointerEvent(PointerKind.Leave, 0.0, 0.0))
      grounds(p) shouldBe List("clear", "clear", "clear", "clear")
      over("Sonnet")
      grounds(p) shouldBe List("clear", "clear", "hover", "clear")
      // a finger put down, and one moving, shade nothing
      val opus = at("Opus")
      fx(p.list.event.pointer.down @= PointerEvent(PointerKind.Down, p.list.absoluteLeft + 20.0, opus, finger = true))
      grounds(p) shouldBe List("clear", "clear", "clear", "clear")
      over("Opus", finger = true)
      grounds(p) shouldBe List("clear", "clear", "clear", "clear")
    }
  }

  "A picker a finger puts up on a phone" should {
    "show nothing lit on its list, and move on at a keyboard's first arrow" in on("pointer" -> "false") { _ =>
      pressed(finger = true)
      val p = opened(make())
      fx(Focus.focused()) shouldBe Some(p.list)
      fx(p.list.current()) shouldBe Some("Auto")
      grounds(p) shouldBe List("clear", "clear", "clear", "clear")
      press("ArrowDown")
      fx(p.list.current()) shouldBe Some("Haiku")
      grounds(p) shouldBe List("clear", "lit", "clear", "clear")
      press("ArrowDown")
      fx(p.list.current()) shouldBe Some("Sonnet")
      grounds(p) shouldBe List("clear", "clear", "lit", "clear")
      press("Enter")
      fx(Modal.showing) shouldBe false
    }
  }

  "A picker a key puts up" should {
    "light the first match at once, Enter on a button or a shortcut" in on() { card =>
      // Enter on what has the focus, a click having hidden it
      pressed()
      fx(card.focus())
      val p = make()
      fx(card.event.click.attach(_ => p.open()))
      press("Enter")
      eventually(p.list.count == models.size) shouldBe true
      fx(Focus.focused()) shouldBe Some(p.field)
      grounds(p) shouldBe List("lit", "clear", "clear", "clear")
      press("ArrowDown")
      fx(p.list.current()) shouldBe Some("Haiku")
      fx(p.close())
      // a shortcut, the focus moved into the field by it
      pressed()
      val q = make()
      val command = new Command("go.to", "Go to", List(Chord("P", primary = true)), () => q.open())
      fx(Keymap.global.commands @= command :: Keymap.global.commands())
      try {
        fx {
          import javafx.scene.input.{KeyCode, KeyEvent}
          val ctrl = !everyui.render.Platform.commandKey()
          javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "p", "p", KeyCode.P, false, ctrl,
            false, !ctrl))
          javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "p", "p", KeyCode.P, false, ctrl,
            false, !ctrl))
        }
        eventually(q.list.count == models.size) shouldBe true
        fx(Focus.focused()) shouldBe Some(q.field)
        grounds(q) shouldBe List("lit", "clear", "clear", "clear")
      } finally fx(Keymap.global.commands @= Keymap.global.commands().filterNot(_ eq command))
    }
  }

  "A picker on a television" should {
    "open with the first match lit, the arrows moving on from it at once" in
      on("pointer" -> "false", "remote" -> "true") { _ =>
        pressed()
        val p = opened(make())
        grounds(p) shouldBe List("lit", "clear", "clear", "clear")
        fx(p.list.focus())
        press("ArrowDown")
        fx(p.list.current()) shouldBe Some("Haiku")
        grounds(p) shouldBe List("clear", "lit", "clear", "clear")
      }
  }
}
