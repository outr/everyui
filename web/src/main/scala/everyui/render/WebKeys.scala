package everyui.render

import everyui.event.OptionKey
import everyui.keymap.KeyLayout
import org.scalajs.dom

import scala.scalajs.js

/** The letter or digit of a key whatever is held with it, by the person's own layout (`KeyLayout`): as the browser says
  * it (`navigator.keyboard`, Chromium's, asked on a Mac), else as their presses have told. And what Option makes of one
  * (`Platform.optionKey`). A guest in the page that must name a key as the app does (the terminal's bridge) asks
  * `window.everyuiPlainKey(code)`. */
object WebKeys {
  private val layout = new KeyLayout
  private lazy val mac: Boolean = Platform.commandKey()

  /** Follow the person's layout, once the keys are heard. */
  def follow(): Unit = {
    dom.window.asInstanceOf[js.Dynamic].updateDynamic("everyuiPlainKey")(
      ((code: String) => layout.plain(code)): js.Function1[String, String])
    if (mac) {
      ask()
      dom.window.addEventListener("focus", (_: dom.Event) => ask())
    }
  }

  // the layout asked of the browser, where it says one: not to a page in another's frame, nor out of a secure one
  private def ask(): Unit = {
    val keyboard = dom.window.navigator.asInstanceOf[js.Dynamic].keyboard
    if (!js.isUndefined(keyboard) && keyboard != null && js.typeOf(keyboard.getLayoutMap) == "function") {
      val laid: js.Function1[js.Dynamic, Unit] = map => {
        var keys = Map.empty[String, String]
        val each: js.Function2[String, String, Unit] = (typed, code) => keys = keys + (code -> typed)
        map.forEach(each)
        layout.laid(keys)
      }
      val refused: js.Function1[js.Any, Unit] = _ => ()
      keyboard.getLayoutMap().`then`(laid, refused)
      ()
    }
  }

  /** Hear a press, for what it says of the layout. */
  def heard(e: dom.KeyboardEvent): Unit = if (!e.altKey && !e.ctrlKey && !e.metaKey && !graph(e) &&
    layout.heard(code(e), WebFeatures.key(e), e.shiftKey) && mac) ask()

  /** The letter or digit of `e`'s key, "" for any other key. */
  def plain(e: dom.KeyboardEvent): String = layout.plain(code(e))

  /** What Option makes of `e`'s key, held alone or with Shift: `OptionKey.none` off a Mac, where Alt types nothing. */
  def option(e: dom.KeyboardEvent): OptionKey =
    if (!mac || !e.altKey || e.ctrlKey || e.metaKey) OptionKey.none
    else {
      val key = WebFeatures.key(e)
      val letter = plain(e)
      if (letter.isEmpty || (key != OptionKey.Dead && key.codePointCount(0, key.length) != 1)) OptionKey.none
      else OptionKey(letter, key)
    }

  /** Whether Alt is held as a shortcut's: not with Ctrl, and not as AltGr, which types a character. */
  def alt(e: dom.KeyboardEvent): Boolean = e.altKey && !e.ctrlKey && !graph(e)

  // AltGr held, where the engine says so. Not asked on a Mac, where Firefox says it of Option
  private def graph(e: dom.KeyboardEvent): Boolean = !mac && {
    val event = e.asInstanceOf[js.Dynamic]
    js.typeOf(event.getModifierState) == "function" && event.getModifierState("AltGraph").asInstanceOf[Boolean]
  }

  // the key's place, "" from an engine that says none (Chromium before 48)
  private def code(e: dom.KeyboardEvent): String = {
    val said = e.asInstanceOf[js.Dynamic].code
    if (js.typeOf(said) == "string") said.asInstanceOf[String] else ""
  }
}
