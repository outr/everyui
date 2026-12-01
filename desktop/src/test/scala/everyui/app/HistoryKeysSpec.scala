package everyui.app

import everyui.component.{Component, TextInput}
import everyui.focus.Focus
import everyui.keymap.{Chord, Keymap}
import everyui.render.{Host, Nodes, Platform}
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}
import org.scalatest.BeforeAndAfterEach

/** Back and Forward through the desktop's paths as a browser has them (`History`): Alt+Left and Alt+Right, a mouse's
  * side buttons, where nothing that takes typing has the key (a field, a box of lines, an embed keep Alt+Left); the
  * chords a seam an app rebinds, unbinds or turns off; and `Platform.canGoBack`, `canGoForward`, `back()` and
  * `forward()` for an app's own buttons. Real JavaFX key and mouse events through the desktop backend's filter. */
class HistoryKeysSpec extends FxSpec with BeforeAndAfterEach {
  private var was: (String, PathHistory) = ("", null)
  private var heard = List.empty[String]

  override def beforeEach(): Unit = fx {
    was = (Host.path, Host.history)
    Host.path = "/start"
    Host.history = null
    heard = Nil
    Platform.onPath(p => heard = heard :+ p)
    Platform.pushPath("/a")
    Platform.pushPath("/b")
  }

  override def afterEach(): Unit = fx {
    Host.path = was._1
    Host.history = was._2
    History.keys.reset("history.back")
    History.keys.reset("history.forward")
    History.steps.reset()
    ui.children.clear()
    Focus.focused @= None
  }

  // a key pressed and released on the window (on `on`'s node where given), with the modifiers given
  private def key(code: KeyCode, alt: Boolean = false, ctrl: Boolean = false, shift: Boolean = false,
                  on: Option[javafx.scene.Node] = None): Unit = fx {
    val down = new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, ctrl, alt, false)
    val up = new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, shift, ctrl, alt, false)
    val target: javafx.event.EventTarget = on.getOrElse(window)
    javafx.event.Event.fireEvent(target, down)
    javafx.event.Event.fireEvent(target, up)
  }

  private def side(button: MouseButton): Unit = fx {
    List(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED).foreach { kind =>
      javafx.event.Event.fireEvent(window, new MouseEvent(kind, 50.0, 50.0, 50.0, 50.0, button, 1, false, false, false,
        false, false, false, false, button == MouseButton.BACK && kind == MouseEvent.MOUSE_PRESSED,
        button == MouseButton.FORWARD && kind == MouseEvent.MOUSE_PRESSED, true, null))
    }
  }

  private def at: String = fx(Platform.path())

  private def card(): Component = {
    val c = new Component(Nodes.container())
    c.focusable @= true
    c.size.width @= 200.0
    c.size.height @= 200.0
    fx {
      ui.children += c
      c.focus()
    }
    c
  }

  "Alt+Left and Alt+Right" should {
    "step back and forward through the paths, telling the app, as a browser's do" in {
      card()
      key(KeyCode.LEFT, alt = true)
      at shouldBe "/a"
      key(KeyCode.LEFT, alt = true)
      at shouldBe "/start"
      key(KeyCode.RIGHT, alt = true)
      at shouldBe "/a"
      heard shouldBe List("/a", "/start", "/a")
    }
    "be ArrowLeft and ArrowRight with Alt held, by the backend's name for them" in {
      fx(Host.keyName(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.LEFT, false, false, true, false))) shouldBe
        "ArrowLeft"
    }
    "be a field's while it has the focus, which keeps them" in {
      val input = new TextInput("Name")
      fx {
        ui.children += input
        input.focus()
      }
      fx(Focus.focused().exists(_.takesTyping)) shouldBe true
      key(KeyCode.LEFT, alt = true)
      key(KeyCode.RIGHT, alt = true)
      at shouldBe "/b"
      heard shouldBe Nil
    }
    "be an embed's while a key is its own (Monaco, a terminal)" in {
      val guest = fx {
        val p = new javafx.scene.layout.Pane()
        p.getProperties.put(Host.embedKey, "editor")
        Host.root.getChildren.add(p)
        p
      }
      try {
        key(KeyCode.LEFT, alt = true, on = Some(guest))
        at shouldBe "/b"
      } finally fx(Host.root.getChildren.remove(guest))
    }
    "step nowhere with Ctrl held as well, a chord of its own" in {
      card()
      key(KeyCode.LEFT, alt = true, ctrl = true)
      at shouldBe "/b"
    }
    "be an app's own shortcut's where its keymap has one on them, before they step" in {
      card()
      var ran = 0
      fx(Keymap.global.add("tab.previous", "Previous tab", Chord("ArrowLeft", alt = true))(ran += 1))
      try {
        key(KeyCode.LEFT, alt = true)
        ran shouldBe 1
        at shouldBe "/b"
      } finally fx(Keymap.global.commands @= Nil)
    }
  }

  "A mouse's side buttons" should {
    "step back and forward, a field having the focus or not" in {
      val input = new TextInput("Name")
      fx {
        ui.children += input
        input.focus()
      }
      side(MouseButton.BACK)
      at shouldBe "/a"
      side(MouseButton.FORWARD)
      at shouldBe "/b"
    }
  }

  "The history's keys" should {
    "follow the app's own chords where it rebinds them" in {
      card()
      fx(History.keys.rebind("history.back", Chord("ArrowLeft", ctrl = true, shift = true)))
      key(KeyCode.LEFT, alt = true)
      at shouldBe "/b"
      key(KeyCode.LEFT, ctrl = true, shift = true)
      at shouldBe "/a"
    }
    "leave a chord the app unbinds to whatever else hears it" in {
      card()
      key(KeyCode.LEFT, alt = true)
      at shouldBe "/a"
      fx(History.keys.unbind("history.forward"))
      key(KeyCode.RIGHT, alt = true)
      at shouldBe "/a"
      side(MouseButton.FORWARD)
      at shouldBe "/b"
    }
    "step for no key at all where the app turns them off" in {
      card()
      fx(History.steps @= false)
      key(KeyCode.LEFT, alt = true)
      side(MouseButton.BACK)
      at shouldBe "/b"
      fx(Platform.back()) shouldBe true
      at shouldBe "/a"
    }
    "be listed by the words for them, in the app's language" in {
      fx(History.keys.all.map(c => c.id -> c.label())) shouldBe
        List("history.back" -> "Back", "history.forward" -> "Forward")
      fx(History.keys.chords("history.back")) shouldBe List(Chord("ArrowLeft", alt = true))
    }
  }

  "Platform.canGoBack and canGoForward" should {
    "say, as it changes, whether there is a path to go back or forward to" in {
      val back = fx(Platform.canGoBack)
      val forward = fx(Platform.canGoForward)
      var lit = List.empty[(Boolean, Boolean)]
      fx {
        back.attach(b => lit = lit :+ (b -> forward()))
        forward.attach(f => lit = lit :+ (back() -> f))
      }
      fx((back(), forward())) shouldBe ((true, false))
      fx(Platform.back()) shouldBe true
      fx(Platform.back()) shouldBe true
      fx((back(), forward())) shouldBe ((false, true))
      fx(Platform.back()) shouldBe false
      fx(Platform.forward()) shouldBe true
      fx(Platform.forward()) shouldBe true
      fx(Platform.forward()) shouldBe false
      fx((back(), forward())) shouldBe ((true, false))
      at shouldBe "/b"
      heard shouldBe List("/a", "/start", "/a", "/b")
      lit.nonEmpty shouldBe true
      // a path pushed after a step back drops the ones gone back past
      fx(Platform.back())
      fx(Platform.pushPath("/c"))
      fx((back(), forward())) shouldBe ((true, false))
    }
  }
}
