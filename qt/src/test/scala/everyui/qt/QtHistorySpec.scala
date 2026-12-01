package everyui.qt

import everyui.app.History
import everyui.component.{Component, TextInput}
import everyui.focus.Focus
import everyui.keymap.{Chord, Keymap}
import everyui.render.{Nodes, Platform}
import everyui.text.TextArea
import org.scalatest.BeforeAndAfterEach
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Back and Forward through the app's paths on Qt as a browser has them (everyui.app.History): Alt+Left and Alt+Right,
  * the keyboard's own Back and Forward keys and a mouse's side buttons step where nothing in the app took them, but
  * Alt+Left and Alt+Right are a field's or a box of lines' while it has the focus (QtMonacoInputSpec has an embed's);
  * the chords a seam the app rebinds, unbinds or turns off; and `Platform.canGoBack`, `canGoForward`, `back()` and
  * `forward()` for an app's own buttons. Keys and buttons go in as the keyboard and the mouse give them to the layer
  * (`eui_test_keyin`, `eui_test_side`), on both editions. */
class QtHistorySpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterEach {
  QtLayerSpec.started

  private var heard = List.empty[String]
  private lazy val listening: Unit = Platform.onPath(p => heard = heard :+ p)
  private var made = 0

  // a path of the test's own and one after it, the second showing; the first
  private def two(): String = {
    listening
    made += 1
    val first = "/history/" + made.toString + "/a"
    Platform.pushPath(first)
    Platform.pushPath("/history/" + made.toString + "/b")
    heard = Nil
    first
  }

  private def at: String = Platform.path()

  private val alt = 4

  private def focusOn(c: Component): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    everyui.ui.children += c
    c.focus()
    Abi.eui_test_pump(60.0)
  }

  private def card(): Component = {
    val c = new Component(Nodes.container())
    c.focusable @= true
    c.size.width @= 200.0
    c.size.height @= 100.0
    focusOn(c)
    c
  }

  override def afterEach(): Unit = OnQtThread.run {
    History.keys.reset("history.back")
    History.keys.reset("history.forward")
    History.steps.reset()
    everyui.ui.children.clear()
    Focus.focused @= None
    Abi.eui_test_pump(30.0)
  }

  "Alt+Left and Alt+Right" should {
    "step back and forward through the paths, telling the app" in {
      card()
      val first = two()
      val second = at
      Abi.eui_test_keyin("ArrowLeft", alt) shouldBe 1
      at shouldBe first
      Abi.eui_test_keyin("ArrowRight", alt) shouldBe 1
      at shouldBe second
      heard shouldBe List(first, second)
    }
    "be a field's while it has the focus: left to it, no step" in {
      val input = new TextInput("Name")
      focusOn(input)
      two()
      val showing = at
      Abi.eui_test_keyin("ArrowLeft", alt) shouldBe 0
      Abi.eui_test_keyin("ArrowRight", alt) shouldBe 0
      at shouldBe showing
      heard shouldBe Nil
    }
    "be a box of lines' while it has the focus (its word moves)" in {
      val area = new TextArea()
      focusOn(area)
      two()
      val showing = at
      Abi.eui_test_keyin("ArrowLeft", alt) shouldBe 0
      at shouldBe showing
    }
    "step nowhere with Ctrl held as well" in {
      card()
      two()
      val showing = at
      Abi.eui_test_keyin("ArrowLeft", alt | 1)
      at shouldBe showing
    }
    "be an app's own shortcut's where its keymap has one on them, before they step" in {
      card()
      two()
      val showing = at
      var ran = 0
      Keymap.global.add("tab.previous", "Previous tab", Chord("ArrowLeft", alt = true))(ran += 1)
      try {
        Abi.eui_test_keyin("ArrowLeft", alt) shouldBe 1
        ran shouldBe 1
        at shouldBe showing
      } finally Keymap.global.commands @= Nil
    }
  }

  "The keys made for it" should {
    "step back and forward, the keyboard's and a mouse's side buttons, a field having the focus or not" in {
      card()
      val first = two()
      val second = at
      Abi.eui_test_keyin("BrowserBack", 0) shouldBe 1
      at shouldBe first
      Abi.eui_test_keyin("BrowserForward", 0) shouldBe 1
      at shouldBe second
      everyui.ui.children.clear()
      focusOn(new TextInput("Name"))
      Abi.eui_test_side(0, 20.0, 20.0) shouldBe 1
      at shouldBe first
      Abi.eui_test_side(1, 20.0, 20.0) shouldBe 1
      at shouldBe second
    }
  }

  "The history's keys" should {
    "follow the chords the app rebinds them to" in {
      card()
      val first = two()
      val second = at
      History.keys.rebind("history.back", Chord("ArrowLeft", ctrl = true, shift = true))
      Abi.eui_test_keyin("ArrowLeft", alt)
      at shouldBe second
      Abi.eui_test_keyin("ArrowLeft", 1 | 8)
      at shouldBe first
    }
    "leave a chord the app unbinds alone" in {
      card()
      two()
      Abi.eui_test_keyin("ArrowLeft", alt)
      val back = at
      History.keys.unbind("history.forward")
      Abi.eui_test_keyin("ArrowRight", alt)
      at shouldBe back
    }
    "step for no key where the app turns them off, though its own buttons still do" in {
      card()
      val first = two()
      val second = at
      History.steps @= false
      Abi.eui_test_keyin("ArrowLeft", alt)
      Abi.eui_test_keyin("BrowserBack", 0)
      Abi.eui_test_side(0, 20.0, 20.0)
      at shouldBe second
      Platform.back() shouldBe true
      at shouldBe first
    }
  }

  "Platform.canGoBack and canGoForward" should {
    "say, as it changes, whether there is a path to go back or forward to, which back() and forward() go to" in {
      val first = two()
      val second = at
      val back = Platform.canGoBack
      val forward = Platform.canGoForward
      var told = 0
      back.attach(_ => told += 1)
      forward.attach(_ => told += 1)
      (back(), forward()) shouldBe ((true, false))
      Platform.back() shouldBe true
      at shouldBe first
      (back(), forward()) shouldBe ((true, true))
      Platform.forward() shouldBe true
      at shouldBe second
      Platform.forward() shouldBe false
      (back(), forward()) shouldBe ((true, false))
      told should be >= 2
      heard shouldBe List(first, second)
    }
  }
}
