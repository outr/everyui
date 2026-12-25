package everyui.keymap

import everyui.component.{Component, TextInput}
import everyui.event.{KeyEvent, Modifiers, OptionKey}
import everyui.focus.Focus
import everyui.render.Nodes
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent as FxKeyEvent}

/** Chords of Option and a letter or a digit where Option makes a character of the key, as on a Mac: found by the key's
  * plain letter, and which of the two wins while something that takes typing has the focus (`Keymap.optionTyping`). The
  * keys are as a Mac's backend reports them (`Keymap.event`), whatever this runs on. */
class OptionChordSpec extends FxSpec {
  private val option = Modifiers(ctrl = false, meta = false, alt = true, shift = false)
  private val altT = Chord("T", alt = true)

  /** The key typing `types` with Option, `plain` without, as the chords are asked of it in embed `embed`. */
  private def key(types: String, plain: String, held: Modifiers = option, embed: String = ""): KeyEvent =
    Keymap.event(types, held, OptionKey(plain, types), embed)

  /** A card, or a field, with the focus on the screen, and the keymap as it was after. */
  private def on[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
      c.focus()
    }
    try fx(test) finally fx {
      Keymap.optionTyping @= OptionTyping.Characters
      Keymap.global.commands @= Nil
      Keymap.embeds @= Map.empty
      ui.children.clear()
      Focus.focused @= None
    }
  }

  // a key pressed in the window with nothing held
  private def press(code: KeyCode, text: String = ""): Unit = javafx.event.Event.fireEvent(window,
    new FxKeyEvent(FxKeyEvent.KEY_PRESSED, text, text, code, false, false, false, false))

  private def card(): Component = fx {
    val c = new Component(Nodes.container())
    c.focusable @= true
    c.size.width @= 100.0
    c.size.height @= 100.0
    c
  }

  private def field(): Component = fx(new TextInput("Name"))

  "A chord of Alt and a letter" should {
    "be the key that types another character with Option, which keeps its name" in on(card()) {
      val e = key("†", "t")
      e.name shouldBe "†"
      altT.matches(e) shouldBe true
      Chord("†", alt = true).matches(e) shouldBe true
      Chord("Y", alt = true).matches(e) shouldBe false
      Chord("1", alt = true).matches(key("¡", "1")) shouldBe true
      Chord("N", alt = true).matches(key(OptionKey.Dead, "n")) shouldBe true
    }
    "want exactly its modifiers" in on(card()) {
      altT.matches(key("ˇ", "t", option.copy(shift = true))) shouldBe false
      Chord("T", alt = true, shift = true).matches(key("ˇ", "t", option.copy(shift = true))) shouldBe true
      Chord("T").matches(key("†", "t")) shouldBe false
      // AltGr as Windows has it, Ctrl and Alt: its character, and no chord of Alt's
      altT.matches(Keymap.event("t", Modifiers(ctrl = true, meta = false, alt = true, shift = false), OptionKey.none, "")) shouldBe
        false
    }
    "be found by its name where Alt types nothing, whatever has the focus" in on(field()) {
      altT.matches(Keymap.event("t", option, OptionKey.none, "")) shouldBe true
      // an Android keyboard's, whose key goes by no character then
      altT.matches(Keymap.event("KEYCODE_T", option, OptionKey("t", ""), "")) shouldBe true
    }
  }

  "In a field" should {
    "give way to the character, unless the app says otherwise" in on(field()) {
      altT.matches(key("†", "t")) shouldBe false
      Chord("A", alt = true).matches(key("ą", "a")) shouldBe false
      // the platform's own name for the key the letter's: the character it types still wins (Qt on a Mac)
      altT.matches(Keymap.event("t", option, OptionKey("t", "†"), "")) shouldBe false
      // a chord on the character itself is that key
      Chord("†", alt = true).matches(key("†", "t")) shouldBe true
    }
    "give way to a letter or an accent alone (Letters)" in on(field()) {
      Keymap.optionTyping @= OptionTyping.Letters
      altT.matches(key("†", "t")) shouldBe true
      Chord("1", alt = true).matches(key("¡", "1")) shouldBe true
      List("ą" -> "a", "ń" -> "n", "ź" -> "x", "ż" -> "z", "å" -> "a", OptionKey.Dead -> "n").foreach { case (types, plain) =>
        Chord(plain, alt = true).matches(key(types, plain)) shouldBe false
      }
    }
    "never give way (Commands)" in on(field()) {
      Keymap.optionTyping @= OptionTyping.Commands
      altT.matches(key("†", "t")) shouldBe true
      Chord("A", alt = true).matches(key("ą", "a")) shouldBe true
      Chord("N", alt = true).matches(key(OptionKey.Dead, "n")) shouldBe true
    }
  }

  "In an embed" should {
    "go by the same rule, for the chords left to the app" in on(card()) {
      var ran = 0
      Keymap.global.add("tab", "Tab", altT)(ran += 1)
      Keymap.global.add("window", "Window", Chord("W", alt = true))(ran += 10)
      Keymap.embed("terminal", altT)
      Keymap.run(key("†", "t", embed = "terminal"), "terminal") shouldBe false
      Keymap.optionTyping @= OptionTyping.Letters
      Keymap.run(key("†", "t", embed = "terminal"), "terminal") shouldBe true
      Keymap.run(key("∑", "w", embed = "terminal"), "terminal") shouldBe false
      ran shouldBe 1
    }
  }

  "Keymap.ran" should {
    "say whether a key ran a command, not only that it was taken" in on(field()) {
      var ran = 0
      Keymap.global.add("tab", "Tab", Chord("F4"))(ran += 1)
      press(KeyCode.F4)
      Keymap.ran shouldBe true
      press(KeyCode.A, "a")
      Keymap.ran shouldBe false
      ran shouldBe 1
    }
  }
}
