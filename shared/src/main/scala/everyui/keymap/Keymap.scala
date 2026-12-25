package everyui.keymap

import everyui.event.{KeyEvent, Keys, Modifiers, OptionKey}
import reactify.*

/** Commands and the chords that run them — the keyboard shortcuts of an app, a screen or a part of one.
  *
  * `Keymap.global` is always in force; each screen has its own (`Screen.keymap`), in force only while it is the one
  * showing, and asked first; a layer (`layer`: a dialog's, a picker's) is asked before them all while it is up. A
  * key that runs a command is taken before the focused component or the focus layer hears of it, and kept
  * from the platform (a browser's own Ctrl+W, say, where the browser lets a page have it).
  *
  * {{{
  *   Keymap.global.add("tab.close", "Close tab", Chord("W", primary = true)) { tabs.closeCurrent() }
  *   keymap.add("file.new", "New file", Chord.parse("Primary+Shift+N")) { newFile() }   // in a screen
  *   Keymap.global.rebind("tab.close", Chord("F4", ctrl = true))
  *   Keymap.listed.map(c => c.label + "  " + c.chords().map(_.label).mkString(", "))   // a shortcut help screen
  *   Keymap.embed("editor", Chord("W", primary = true))   // inside the editor embed, only this chord stays the app's
  *   Keymap.global.add("palette", "Command palette", Chord.doubleTap("Shift")) { palette.open() }   // Shift, Shift
  * }}}
  *
  * A double-tap of a modifier (`Chord.doubleTap`) runs on its second release, even inside an embed. */
class Keymap {
  val commands: Var[List[Command]] = Var(Nil)

  /** A command, added: `run` runs whenever one of `chords` is pressed while this keymap is in force. An id already
    * here is replaced. `label` is read as it is asked for (`Command.label`), so words of the language follow it. */
  def add(id: String, label: => String, chords: Chord*)(run: => Unit): Command =
    add(new Command(id, label, chords.toList, () => run))

  def add(command: Command): Command = {
    commands @= commands().filterNot(_.id == command.id) :+ command
    command
  }

  def remove(id: String): Unit = commands @= commands().filterNot(_.id == id)

  /** The command added as `id`. */
  def apply(id: String): Option[Command] = commands().find(_.id == id)

  /** `id` run by `chords` from now on, in place of what ran it before. */
  def rebind(id: String, chords: Chord*): Unit = apply(id).foreach(_.chords @= chords.toList)

  /** The command `e` runs here, if any. */
  def find(e: KeyEvent): Option[Command] = commands().find(_.runsOn(e))
}

object Keymap {
  /** The app's own shortcuts, in force on every screen. */
  lazy val global: Keymap = new Keymap
  /** The showing screen's keymap in the window acting, as its screen manager says. */
  def shown: Var[() => Option[Keymap]] = everyui.Window.current.keymapShown

  /** Keymaps put over the screen's in the window acting while something is up there (a dialog, a picker: `layer`), the
    * newest first. */
  def layers: Var[List[Keymap]] = everyui.Window.current.keymapLayers

  /** `keymap` in force over the screen's and the global one, and over any layer before it, until the function returned
    * is called: a dialog's or a picker's own shortcuts while it is up.
    * {{{
    *   val off = Keymap.layer(dialogKeys)    // as the dialog opens
    *   off()                                 // as it closes
    * }}} */
  def layer(keymap: Keymap): () => Unit = {
    val in = layers
    in @= keymap :: in().filterNot(_ eq keymap)
    () => in @= in().filterNot(_ eq keymap)
  }

  /** The keymaps in force, the most particular first: the layers, the showing screen's, then the global one. */
  def active: List[Keymap] = layers() ++ (shown()().toList :+ global)

  /** Every command in force, for a list of shortcuts: the layers', the showing screen's, then the global ones they do not
    * hide, and then the keys of the focused component and of what it is in, the nearest first (`Component.keysListed`:
    * a list's Down, a table's F2), so a help screen shows what the keys do where the focus is. */
  def listed: List[Command] = {
    val all = active.flatMap(_.commands()) ++ focusedKeys
    all.filter(c => all.find(_.id == c.id).exists(_ eq c))
  }

  // the keys of the focused component and of what it is in, the nearest first
  private def focusedKeys: List[Command] = {
    var at = everyui.focus.Focus.focused()
    var out: List[Command] = Nil
    while (at.nonEmpty) {
      out = out ++ at.get.keysListed
      at = at.get.parent()
    }
    out
  }

  /** The chords each embed leaves to the app, by the embed's name (`embed`). */
  val embeds: Var[Map[String, List[Chord]]] = Var(Map.empty)

  /** While the keys are embed `name`'s (`Platform.keyEmbed`: an editor in the page), `chords` still run the app's
    * commands; every other key is the embed's, untouched, Escape included (`Focus.handBack` gives one back). Said
    * again, it replaces what the embed left before. */
  def embed(name: String, chords: Chord*): Unit = embeds @= embeds() + (name -> chords.toList)

  /** Whether `c` may take `e` while the keys are embed `embed`'s ("" for none): outside an embed any may; inside one,
    * a command made to win there (`Command.inEmbeds`), or one on a chord the embed leaves to the app. */
  def allowed(c: Command, e: KeyEvent, embed: String): Boolean =
    embed.isEmpty || c.inEmbeds() || embeds().getOrElse(embed, Nil).exists(_.matches(e))

  /** The command `e` runs, the showing screen's before the global ones; inside embed `embed`, only one it allows. */
  def find(e: KeyEvent, embed: String = ""): Option[Command] = {
    var found: Option[Command] = None
    var left = active
    while (found.isEmpty && left.nonEmpty) {
      found = left.head.commands().find(c => c.runsOn(e) && allowed(c, e, embed))
      left = left.tail
    }
    found
  }

  /** Which wins on a Mac (or an iPad's keyboard) while something that takes typing has the focus: a command on a chord of
    * Option and a letter or a digit (`Chord("T", alt = true)`), with or without Shift, or the character that key types.
    *
    *  - `Characters`, the default: the character, always. No such command runs in a field, and nothing a person types is
    *    lost to one.
    *  - `Letters`: the character where it is a letter (a Polish keyboard's ą, ź and ż, a Swedish one's, and by the same rule
    *    a US one's å, ø, ß, π and Ω) or an accent waiting for its letter (a US keyboard's Option+N and Option+E); else the
    *    command: Option+T runs Alt+T in place of typing "†".
    *  - `Commands`: the command, always. Its key types nothing there.
    *
    * What takes typing is a field, a box of lines, the rich editor, a terminal, a Monaco editor or any other embed; in an
    * embed only the commands it leaves to the app run at all (`embed`, `Command.inEmbeds`). Anywhere else the command runs
    * whatever this says. Only a key with a command in force on it is taken, whichever it says: any other types its character
    * as ever, and the app hears it by that (`KeyEvent.name`). The key is the person's own layout's: Alt+A is the key that
    * types "a" for them. A chord with Command or Ctrl as well is not touched by this, nor is Alt on Windows and Linux, which
    * types nothing (AltGr there is Ctrl and Alt, or no Alt at all, and is no such chord). On Android it is heeded where the
    * keyboard types a character with Alt.
    * {{{
    *   Keymap.optionTyping @= OptionTyping.Letters
    * }}} */
  val optionTyping: Var[OptionTyping] = Var(OptionTyping.Characters)

  // whether the character `types` comes before a command in what takes typing
  private def characterWins(types: String): Boolean = {
    val rule = optionTyping()
    if (rule == OptionTyping.Commands) false
    else if (rule == OptionTyping.Characters) true
    else types == OptionKey.Dead || types.charAt(0).isLetter
  }

  /** Whether what has the keys takes typing: embed `embed`, or the focused component. */
  private[everyui] def typing(embed: String): Boolean =
    embed.nonEmpty || everyui.focus.Focus.focused().exists(_.takesTyping)

  /** The key `name`, held with `held`, as the chords are asked of it: with the key `option` says it is without Option, or
    * the character it types where that comes first (`optionTyping`) in embed `embed` or the focused component. */
  private[everyui] def event(name: String, held: Modifiers, option: OptionKey, embed: String): KeyEvent = {
    val types = option.types.nonEmpty && typing(embed) && characterWins(option.types)
    KeyEvent(Keys.of(name), name, held.ctrl, held.meta, held.alt, held.shift, if (types) "" else option.plain,
      if (types) option.types else "")
  }

  /** Whether the key being handled, or the last one, ran a command: a shortcut's or one of a component's own keys. A key can
    * be taken without (kept by what has the focus). */
  private[everyui] var ran: Boolean = false

  /** How long a double-tap (`Chord.doubleTap`) may take, from the first press to the second release, in milliseconds. */
  val doubleTapWindow: Var[Double] = Var(400.0)
  /** The keys so far, as a double-tap goes. */
  lazy val taps: DoubleTap = new DoubleTap

  /** The command a double-tap of `modifier` ("Control", "Shift", "Alt", "Meta") runs, the showing screen's before the
    * global ones. A double-tap runs inside embeds too: a modifier on its own types nothing, so an editor loses nothing
    * to it. */
  def findTap(modifier: String): Option[Command] = {
    var found: Option[Command] = None
    var left = active
    while (found.isEmpty && left.nonEmpty) {
      found = left.head.commands().find(_.tappedBy(modifier))
      left = left.tail
    }
    found
  }

  /** Hear `e` for the double-taps, pressed or released and whether it is a key held down repeating, and run the
    * command a double-tap it completes runs: whether one ran, and so took the key. */
  def tap(e: KeyEvent, pressed: Boolean, repeat: Boolean): Boolean = {
    val m = taps.key(e, pressed, repeat)
    m.nonEmpty && (findTap(m) match {
      case Some(command) =>
        command.run()
        true
      case None => false
    })
  }

  /** Whether `e` is Alt on its own while a double-tap of Alt runs a command, which the platform must not have: a
    * browser, or the system, puts the focus in its menu bar on a lone Alt. */
  def keepsAlt(e: KeyEvent): Boolean = e.name == "Alt" && findTap("Alt").nonEmpty

  /** Run the command `e` is a chord of, if there is one (inside embed `embed`, one it allows): whether one ran, and
    * so took the key. */
  def run(e: KeyEvent, embed: String = ""): Boolean = find(e, embed) match {
    case Some(command) =>
      command.run()
      ran = true
      true
    case None => false
  }
}
