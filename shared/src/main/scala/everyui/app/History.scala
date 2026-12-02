package everyui.app

import everyui.event.KeyEvent
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys, Policy}

/** Back and Forward through the window's paths (`PathHistory`) where the platform has no browser to do it (the
  * desktop, on JavaFX and on Qt), as a browser does: the keyboard's own Back and Forward keys and a mouse's side
  * buttons (BrowserBack, BrowserForward), and the browser's chords, Alt+Left and Alt+Right (Cmd+[ and Cmd+] on a Mac).
  * A step goes where nothing in the app took the key (a dialog closes on Back first, a keymap's chord runs) and the app
  * listens to its path (`Platform.onPath`); `Platform.back()` and `Platform.forward()` step the same way from an app's
  * own buttons, which `Platform.canGoBack` and `canGoForward` light.
  *
  * The chords are a seam, `keys`, which an app rebinds or unbinds as any kind's keys; the keys made for it are always
  * these. The keys of what has the focus (a kind's, `everyui.seam.Keys`) come before them, as an app's keymap does: a
  * table's Alt+Left narrows its column. `steps` turns every step by a key off. While something that takes typing has
  * the focus (a field, a TextArea, a Monaco editor, a terminal), its chords are its own (Alt+Left moves a word on a
  * Mac, and a terminal's shell reads it): only the keys made for it step there.
  *
  * {{{
  *   History.keys.rebind("history.back", Chord("ArrowLeft", ctrl = true, alt = true))
  *   History.keys.unbind("history.forward")
  *   History.steps @= false
  * }}}
  *
  * On the web the browser keeps the history and has these keys itself; a Roku and an Apple TV keep none. */
object History {
  /** The chords that step back ("history.back") and forward ("history.forward") through the window's paths, beside the
    * keys made for it: Alt+Left and Alt+Right, or Cmd+[ and Cmd+] where shortcuts are made with Command. Each applies
    * where there is a path that way and the app listens to its path. */
  val keys: Keys[PathHistory] = Keys(
    new KeyCommand[PathHistory]("history.back", () => everyui.i18n.Words.back,
      if (Platform.commandKey()) List(Chord("[", meta = true)) else List(Chord("ArrowLeft", alt = true)),
      h => if (h.takesBack) Some(() => {
        Platform.back()
        ()
      }) else None),
    new KeyCommand[PathHistory]("history.forward", () => everyui.i18n.Words.forward,
      if (Platform.commandKey()) List(Chord("]", meta = true)) else List(Chord("ArrowRight", alt = true)),
      h => if (h.takesForward) Some(() => {
        Platform.forward()
        ()
      }) else None))

  /** Whether a key steps through the paths at all: on by default. */
  val steps: Policy[Boolean] = new Policy[Boolean](true)

  /** The keys made for it, a keyboard's and a mouse's, by the web's names. */
  val BackKey: String = "BrowserBack"
  val ForwardKey: String = "BrowserForward"

  /** The name the key `name` being reported goes by: BackKey or ForwardKey where it is one of `keys`' chords (with the
    * modifiers held now), nothing that takes typing has it and no shortcut of the app's (`Keymap`) is on it, else its
    * own. The platform's key hook asks it first, so the chord is Back from there on (a dialog closes on it, a screen
    * goes back), as the browser's own key is. */
  def named(name: String): String =
    if (name == BackKey || name == ForwardKey || !steps() || typing) name
    else {
      val held = Platform.modifiers()
      // (a chord holds a modifier unless the app rebinds it to a key alone; a key with none is every letter typed)
      if (!held.ctrl && !held.meta && !held.alt && keys.bound().isEmpty) name
      else {
        val e = KeyEvent(everyui.event.Keys.of(name), name, held.ctrl, held.meta, held.alt, held.shift)
        // an app's own shortcut on the chord (a keymap's) comes first, and then the keys of what has the focus and of
        // what it is in (a table's Alt+Left narrowing its column, `everyui.seam.Keys`), as they come before any step
        if (everyui.keymap.Keymap.find(e).nonEmpty || focusedKeys(e)) name
        else if (Keys.any(keys.chords("history.back"), e)) BackKey
        else if (Keys.any(keys.chords("history.forward"), e)) ForwardKey
        else name
      }
    }

  /** A Back or Forward nothing in the app took (`key`, as `named` gave it), stepping through `paths` where it can:
    * whether it went. */
  def untaken(key: String, paths: PathHistory): Boolean =
    if (key == BackKey) steps() && paths.takesBack && Platform.back()
    else if (key == ForwardKey) steps() && paths.takesForward && Platform.forward()
    else false

  // whether the keys of what has the focus, or of what it is in, take `e`
  private def focusedKeys(e: KeyEvent): Boolean = everyui.focus.Focus.focused().exists { c =>
    var taken = c.keysFor(e).nonEmpty
    var at = c.parent()
    while (!taken && at.nonEmpty) {
      taken = at.get.keysWithin(e).nonEmpty
      at = at.get.parent()
    }
    taken
  }

  // whether what has the key takes typing, and keeps its chords: a field, a box of lines, an embed (Monaco, a terminal)
  private def typing: Boolean =
    Platform.keyEmbed().nonEmpty || everyui.focus.Focus.focused().exists(_.takesTyping)
}
