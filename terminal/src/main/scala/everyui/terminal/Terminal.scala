package everyui.terminal

import everyui.clipboard.Clipboard
import everyui.component.types.{PasteAction, Semantics}
import everyui.component.{Embed, EmbedSite, OnScreen, TextView}
import everyui.menu.Menu
import everyui.seam.{Action, ActionProvider, Actions}
import everyui.focus.Focus
import everyui.keymap.{Chord, Keymap, OptionTyping}
import everyui.render.Platform
import everyui.theme.Theme
import reactify.*

/** A terminal in a box the app lays out: xterm.js, which draws what a program writes (ANSI and VT escapes, colours,
  * the cursor, the alternate screen of a full-screen program) and turns the keys into what a terminal sends. It knows
  * nothing of where the bytes come from: the app writes a shell's output in and sends its input on, over whatever
  * carries them (a socket to a pty, a local process).
  *
  * {{{
  *   val term = new Terminal(TerminalOptions(fontSize = 14.0))
  *   term.size.width := panel.size.width()
  *   term.size.height := panel.size.height()
  *   term.onInput.attach(data => socket.send(data))             // keys and pastes, as the bytes a terminal sends
  *   term.onResize.attach(s => socket.resize(s.cols, s.rows))  // the pty told its window size
  *   socket.onBytes(bytes => term.writeBytes(bytes))           // the shell's output, UTF-8 split anywhere
  *   term.exit @= Some(fileTree)                               // where a remote's Back takes the focus
  * }}}
  *
  * The terminal is made the first time the box is on the screen with a size, lays its grid out to the box as it
  * changes (`dimensions`, `onResize`), follows the palette (`theme`) and `fontSize`, and keeps `scrollback` lines to
  * scroll back to with the wheel or a finger. What is written before it is made waits for it. A history replayed
  * (`replay`: what a shell printed before the terminal joined it) is drawn without answering the queries in it.
  *
  * **Keys.** While it has the focus every key is the shell's: Ctrl+C is `\u0003`, the arrows their escape sequences,
  * Tab and Escape too, so the focus never leaves it by a key of the terminal's own. The app's shortcuts still run
  * inside it exactly where they do inside a Monaco editor: a command made to win in embeds (`Command.inEmbeds`), a
  * chord left to the app for terminals (`Terminal.keep`, which is `Keymap.embed("terminal", ...)`), a double-tap of a
  * modifier, and a remote's Back (to `exit`). Those keys never reach the shell. On a Mac a chord of Option and a letter
  * is one of them only as `Keymap.optionTyping` says: by default the key's character is the shell's. Copying is
  * Ctrl+Shift+C (Cmd+C on a Mac), through the platform's clipboard; pasting is Ctrl+Shift+V (Cmd+V), the engine's own
  * paste, sent bracketed where the program asked for it; `copy()` and `paste(text)` do the same for a menu.
  *
  * **Its menu.** A right-click in it (a finger held, where the engine takes that for one) opens EveryUI's own `Menu` at
  * the pointer, the same on every platform: Copy (the selection, onto the clipboard as a field's Copy puts it), Paste
  * (the clipboard's words, offered to `pasted` as a field offers them), Select all and Clear. Its entries are
  * `menuActions`, an `Actions` seam (`Terminal.menuActions` for every terminal of the app): an app adds its own among
  * them or takes EveryUI's away (`Terminal.menuActions.remove("terminal")`), and with none left no menu opens.
  * `onSecondary` hears each such click first, with its point and the selection then, for an app that opens a menu of
  * its own.
  *
  * It runs in the app's own page on the web, and in a web view of its own on Android and the desktop (Embed), from
  * the files of `Terminal.site`. Where no web engine runs it (a Roku, an Apple TV, a desktop without javafx-web) a
  * line saying so shows in its place, and nothing is heard. */
class Terminal(val options: TerminalOptions = TerminalOptions())
  extends Embed(Terminal.embedName, Terminal.site, TextView(Terminal.unavailable, 13.0, Theme.muted())) {
  /** What the terminal sends, as a program on the other end reads it: typed keys (Enter is `\r`), escape sequences for
    * the arrows and function keys, pastes, and the replies to a program's queries. Text: encode it as UTF-8 to send. */
  val onInput: Channel[String] = Channel[String]
  /** What the terminal sends as raw bytes rather than text: the old mouse reports a program can ask for, whose
    * positions past 95 are not characters. */
  val onBinary: Channel[Array[Byte]] = Channel[Array[Byte]]
  /** The grid, each time it changes: tell the pty (`TIOCSWINSZ`). */
  val onResize: Channel[TerminalSize] = Channel[TerminalSize]
  /** The bell (`\u0007`). */
  val onBell: Channel[Unit] = Channel[Unit]
  /** A web address in the text, clicked (with `links` on): opened in the platform's browser too while `openLinks`. */
  val onLink: Channel[String] = Channel[String]
  /** A secondary click in it (a right-click, a finger held): where, in its own coordinates, and the text selected then.
    * Heard before its menu (`menuActions`) opens. */
  val onSecondary: Channel[TerminalSecondary] = Channel[TerminalSecondary]
  /** What its context menu offers: `Terminal.menuActions`, followed until this terminal's own are set. Made the first
    * time it is asked for. */
  def menuActions: Actions[TerminalSecondary] = {
    if (menuMade == null) menuMade = Terminal.menuActions.derive(this)
    menuMade
  }
  private var menuMade: Actions[TerminalSecondary] = null
  /** What a paste becomes, as a field's `pasted` hook answers for it (`PasteAction`): the words land as they are
    * with none; given, it hears the menu's Paste and the keys' (Ctrl+Shift+V, Cmd+V) alike before anything is sent. */
  val pasted: Var[Option[String => PasteAction]] = own(Var(None))

  /** The grid the terminal has room for, once it is made. */
  val dimensions: Var[Option[TerminalSize]] = own(Var(None))
  /** The title the program running in it set (`ESC ] 0 ;`), empty until it sets one. */
  val title: Var[String] = own(Var(""))
  /** The text selected in it, if any. */
  val selection: Var[Option[String]] = own(Var(None))
  /** How many lines the view is scrolled back from the newest: 0 while it follows the output at the bottom, more as
    * the wheel, the scrollbar or `scrollLines` takes it back into what has gone off the top. Said once a frame where it
    * changed, so output streaming in at the bottom costs nothing here. */
  val scrolledBack: Var[Int] = own(Var(0))
  /** Whether the terminal has been made and is drawing. */
  val ready: Var[Boolean] = own(Var(false))
  /** The size of its text, in points. */
  val fontSize: Var[Double] = own(Var(options.fontSize))
  /** Its colours: the palette's, following it as it changes, until the app sets its own. */
  val theme: Var[TerminalTheme] = own(Var(TerminalTheme.of(Theme.palette())))
  /** How many lines that have gone off the top are kept to scroll back to: `TerminalOptions.scrollback` (1000) to
    * begin with, and changed as it runs. Each line kept costs the engine its cells, about 7 MB for 5000 lines. */
  val scrollback: Var[Int] = own(Var(options.scrollback))
  /** Whether what is behind shows through a full-screen program's painted background too, off to begin with. A
    * translucent ground (`theme`'s `background` with alpha) shows what is behind only where a cell keeps the default
    * background, so a program that paints every cell one colour (a Textual app's `48;2` near-black) hides it whatever
    * the alpha. On, the one colour behind most of the screen's cells (`Terminal.paintedOver`) is drawn at the ground's
    * alpha in place of the ground, so the two never add up, while every other painted colour (a status bar, a row
    * lit, the selection), the cursor, reverse video on the default colours and the text stay solid. It follows the
    * screen as it is drawn: the program ending, the alternate screen, the theme, a resize. It takes effect only where
    * it shows (`Terminal.seenThrough`, a ground with alpha): elsewhere nothing changes. (0.1.104) */
  val paintedGround: Var[Boolean] = own(Var(false))
  /** The program's colour drawn at the ground's alpha now (`paintedGround`), None while none is. The terminal's to set. */
  val paintedColor: Var[Option[everyui.Color]] = own(Var(None))
  /** Whether a clicked link is also opened in the platform's browser (`Platform.openUrl`). */
  var openLinks: Boolean = true

  // whether the guest paints the ground (`paintedGround` in force): the embed's own ground is then clear, so the
  // colour drawn in place of it is the only one under those cells
  private val groundPainted: Val[Boolean] =
    own(Val(paintedGround() && ready() && Terminal.paintsGround(theme().background)))
  // what the guest is told of it: the ground and the rule while in force, nothing otherwise
  private val groundSaid: Val[String] = own(Val(
    if (groundPainted()) TerminalWire.ground(theme().background, Terminal.paintedOver, Terminal.paintedUnder,
      Terminal.paintedSettle)
    else ""))

  private val waiting = new StringBuilder
  // who asked for the text (`read`), answered in turn
  private var reading: List[String => Unit] = Nil
  // how much of `waiting`, from its start, is replayed history (`replay`), written without its queries answered
  private var quietUntil = 0
  private var made = false
  private var flushing = false
  private var disposed = false
  private val utf8 = new Utf8Stream

  if (live) {
    backgroundColor := (if (groundPainted()) everyui.Color.Clear else theme().background)
    groundByGuest := groundPainted()
    groundSaid.attach(payload => if (made) say("ground", payload))
    semantics @= Semantics("region", label = "Terminal")
    hear(text => TerminalWire.parse(text).foreach { case (name, from, payload) => if (from == id) receive(name, payload) })
    guestFocus = on => if (made) {
      if (on) sayKept()
      say(if (on) "focus" else "blur")
    }
    onSize((_, _) => if (made) say("fit") else make())
    fontSize.attach(points => if (made) say("options", TerminalWire.obj("fontSize" -> TerminalWire.num(points))))
    scrollback.attach(lines => if (made) say("options", TerminalWire.obj("scrollback" -> TerminalWire.num(lines.toDouble))))
    theme.attach(t => if (made) say("options", TerminalWire.obj("theme" -> TerminalWire.theme(t))))
    follow(Keymap.embeds, (_: Map[String, List[Chord]]) => if (made) sayKept())
    follow(Keymap.optionTyping, (_: OptionTyping) => if (made) sayKept())
    pasted.attach(hook => if (made) say("offerPaste", if (hook.nonEmpty) "1" else ""))
    secondary.attach { s =>
      val asked = TerminalSecondary(this, s.x, s.y, s.finger, selection())
      onSecondary @= asked
      val items = menuActions.menu(asked)
      if (items.nonEmpty) {
        if (Platform.remoteNavigation()) Menu.show(items)
        else Menu.at(absoluteLeft + s.x, absoluteTop + s.y, items)
      }
    }
  }

  /** `text` pasted as the person pasted it (the menu's Paste, the keys'): offered to `pasted` first. */
  private[terminal] def offer(text: String): Unit = pasted() match {
    case None => paste(text)
    case Some(hook) => hook(text) match {
      case PasteAction.Insert => paste(text)
      case PasteAction.InsertText(other) => if (other.nonEmpty) paste(other)
      case PasteAction.Ignore => ()
    }
  }

  /** `data` written to the terminal as a program's output: text, with its escape sequences. Writes close together go
    * as one. */
  def write(data: String): Unit = if (live && !disposed && data.nonEmpty) {
    waiting.append(data)
    // before it is made (a terminal in a tab not yet shown), only the end is kept: as much as it scrolls back over
    if (!made && waiting.length > Terminal.waitingMost) trimWaiting()
    if (made && !flushing) {
      flushing = true
      Platform.after(0.0, () => flush())
    }
  }

  /** `data` written as a program's output that has already been answered: a history replayed as the terminal is
    * attached to a shell that was running before it (what the shell printed meanwhile, kept for a view joining it
    * late). It draws as `write` draws it, but the terminal sends no reply to a query in it (DA `ESC [ c`, the colours
    * `ESC ] 11 ; ?`, the cursor's place `ESC [ 6 n`, any other): the program asked them long ago, and a reply now would
    * reach it as typed input. What is typed or pasted meanwhile still goes, and a query written after it is answered. */
  def replay(data: String): Unit = if (live && !disposed && data.nonEmpty) {
    if (made) say("replay", data)
    else {
      // before it is made everything waiting is history that no terminal answered in time: none of it answered
      waiting.append(data)
      if (waiting.length > Terminal.waitingMost) trimWaiting()
      quietUntil = waiting.length
    }
  }

  /** `bytes` of UTF-8 written to the terminal, as a socket delivers them: a character split between two calls is
    * written whole with the second. */
  def writeBytes(bytes: Array[Byte]): Unit = write(utf8.decode(bytes))

  /** `text` pasted, as though from the clipboard: sent on through `onInput`, bracketed where the program asked. */
  def paste(text: String): Unit = say("paste", text)
  /** An arrow pressed through a toolbar or remote: sent as keyboard input, in the program's cursor-key mode. */
  def arrow(key: TerminalArrow): Unit = say("arrow", key.toString)
  /** The selection onto the platform's clipboard, if there is one. */
  def copy(): Unit = say("copy")
  def selectAll(): Unit = say("selectAll")
  def clearSelection(): Unit = say("clearSelection")
  /** The scrollback emptied, keeping the line the cursor is on. */
  def clear(): Unit = say("clear")
  /** Back to how it was made: the screen and the scrollback emptied, every mode the program set undone. */
  def reset(): Unit = say("reset")
  def scrollToBottom(): Unit = say("scrollToBottom")
  /** Measure its grid again after a hidden tab is brought back or its enclosing pane changes. */
  def refit(): Unit = say("fit")
  /** Scrolled `lines` down (up, for fewer than none). */
  def scrollLines(lines: Int): Unit = say("scrollLines", lines.toString)
  /** The text the terminal holds, as `f` hears it once everything written before has been drawn: the scrollback's lines
    * then the screen's, a line each, each without its trailing blanks. What its engine holds, not what was painted. */
  def read(f: String => Unit): Unit = if (live && !disposed) {
    reading = reading :+ f
    say("read")
  }
  /** The web address at a cell (`col`, `row`: a line of the buffer, the scrollback's first), heard as a click there
    * would be (`onLink`). */
  private[terminal] def linkAt(col: Int, row: Int): Unit = say("linkAt", col.toString + "," + row.toString)

  // made once the box is on the screen: on the web the terminal measures its cells in the page. Until then it waits for
  // that (OnScreen.once) rather than looking again every 50 ms, which a terminal in a tab never shown did for as long
  // as the app ran
  private var waitingToShow = false
  // how many times it has looked whether it can be made, and how much output waits for it, for a spec
  private[terminal] var looked = 0
  private[terminal] def waitingLength: Int = waiting.length
  private def make(): Unit = if (!made && !disposed) {
    looked += 1
    if (!Focus.showing(this)) {
      if (!waitingToShow) {
        waitingToShow = true
        // (a moment after it comes, as it always was: a web view made the turn it was put on the screen crashed the
        // desktop's WebKit later on)
        OnScreen.once(this)(() => Platform.after(0.05, () => {
          waitingToShow = false
          make()
        }))
      }
    }
    else {
      made = true
      import TerminalWire.{bool, chords, message, num, obj, str}
      send(message("create", id, obj(
        "fontFamily" -> str(options.fontFamily), "fontSize" -> num(fontSize()), "lineHeight" -> num(options.lineHeight),
        "scrollback" -> num(scrollback().toDouble), "cursorStyle" -> str(options.cursor.name),
        "cursorBlink" -> bool(options.cursorBlink), "optionIsMeta" -> bool(options.optionIsMeta),
        "screenReader" -> bool(options.screenReader), "links" -> bool(options.links),
        "theme" -> TerminalWire.theme(this.theme()), "keep" -> chords(Terminal.kept(), Keymap.optionTyping()))))
      flush()
      if (focused()) say("focus")
      if (reading.nonEmpty) say("read")
      if (pasted().nonEmpty) say("offerPaste", "1")
    }
  }

  // the output waiting for the terminal cut to the last half of `Terminal.waitingMost` characters, from the start of a
  // line, and how much went told as it is first drawn (`Terminal.dropped`)
  private var droppedChars = 0L
  private def trimWaiting(): Unit = {
    val cut = waiting.length - Terminal.waitingMost / 2
    val line = waiting.indexOf("\n", cut)
    val from = if (line >= 0 && line < waiting.length - 1) line + 1 else cut
    droppedChars += from
    waiting.delete(0, from)
    quietUntil = math.max(0, quietUntil - from)
  }

  // what was written since the last flush, as one message (the history replayed before it was made as one of its own,
  // first); anything else said goes after it
  private def flush(): Unit = {
    flushing = false
    if (waiting.nonEmpty && !disposed) {
      val notice = if (droppedChars > 0L) Terminal.dropped(droppedChars) else ""
      val quiet = waiting.substring(0, math.min(quietUntil, waiting.length))
      val rest = waiting.substring(quiet.length)
      droppedChars = 0L
      quietUntil = 0
      waiting.clear()
      if (quiet.nonEmpty) send(TerminalWire.message("replay", id, notice + quiet))
      if (rest.nonEmpty) send(TerminalWire.message("write", id, (if (quiet.isEmpty) notice else "") + rest))
    }
  }

  private def say(name: String, payload: String = ""): Unit = if (made && !disposed) {
    flush()
    send(TerminalWire.message(name, id, payload))
  }

  // the chords left to the app, for the guest to leave alone
  private def sayKept(): Unit = say("keep", TerminalWire.chords(Terminal.kept(), Keymap.optionTyping()))

  private def receive(name: String, payload: String): Unit =
    if (name == "input") onInput @= payload
    else if (name == "binary") onBinary @= payload.toCharArray.map(_.toByte)
    else if (name == "resize" || name == "ready" || name == "resume") TerminalWire.size(payload).foreach { s =>
      if (name == "ready") ready @= true
      if (!dimensions().contains(s) || name == "resume") {
        dimensions @= Some(s)
        onResize @= s
      }
    }
    else if (name == "painted") paintedColor @= (if (payload.isEmpty) None else Some(everyui.Color.fromHex(payload)))
    else if (name == "title") title @= payload
    else if (name == "bell") onBell @= (())
    else if (name == "back") payload.toIntOption.foreach(scrolledBack @= _)
    else if (name == "selection") selection @= (if (payload.isEmpty) None else Some(payload))
    else if (name == "copy") Clipboard.copy(payload)
    else if (name == "pasteOffer") offer(payload)
    else if (name == "read") {
      val waiting = reading
      reading = Nil
      waiting.foreach(f => f(payload))
    }
    else if (name == "link") {
      onLink @= payload
      if (openLinks) Platform.openUrl(payload)
    }
    else if (name == "error") Platform.log("[terminal] " + payload)

  override def dispose(): Unit = {
    if (!disposed) {
      if (made) say("dispose")
      disposed = true
    }
    super.dispose()
  }

  override def kind: String = "Terminal"
}

object Terminal {
  /** The version of xterm.js bundled (project/TerminalAssets.scala). */
  val version: String = "6.0.0"

  /** Whether what is behind a terminal shows through a theme whose background is translucent (`theme`'s `background`
    * with alpha, over the app's picture or video) on this platform, as `Embed.seenThrough` says: where it does not,
    * `whyNotSeenThrough` says why, and an app may give the theme an opaque ground instead. (0.1.95) */
  def seenThrough: Boolean = Embed.seenThrough
  /** Why what is behind a terminal does not show through its translucent ground here, None where it does. */
  def whyNotSeenThrough: Option[String] = Embed.whyNotSeenThrough

  /** Why a program's painted background does not follow the ground (`Terminal.paintedGround`) here, None where it
    * does: wherever the ground is seen through (`whyNotSeenThrough`), the same drawing on every engine. (0.1.104) */
  def whyNotPaintedGround: Option[String] = whyNotSeenThrough

  /** The share of the screen's cells one painted background must cover to be drawn at the ground's alpha
    * (`Terminal.paintedGround`): over 60%, at once, from none or from another colour. */
  var paintedOver: Double = 0.6
  /** The share under which the colour drawn at the ground's alpha stops being: under 40%, for `paintedSettle` seconds
    * on end (a program clearing its screen to draw it again never flickers it off), or at once as the screen changes
    * (the alternate screen left or entered, the terminal reset). Between the two it stays as it is. */
  var paintedUnder: Double = 0.4
  /** How long, in seconds, the colour stays under `paintedUnder` before it stops being drawn so. */
  var paintedSettle: Double = 0.25

  /** Whether a terminal on `background` paints its ground itself while `paintedGround` is on: where the ground is seen
    * through and has alpha (on an opaque one nothing would show through, and nothing changes). */
  private[terminal] def paintsGround(background: everyui.Color): Boolean = seenThrough && background.alphaInt < 255

  /** Why a terminal does not run as it is under the page's strict policy (`everyui.security.StrictPolicy`), None where
    * the page is not strict: xterm.js writes its look as `<style>` elements and style attributes of its own, which a
    * `style-src` without `'unsafe-inline'` refuses. Its scripts are files and it makes no worker, markup or code from
    * text, so it runs where the strict policy's styles allow `'unsafe-inline'` (`StrictPolicyOptions.styleSources`),
    * scripts still strict. (0.1.97) */
  def whyNotUnderStrict: Option[String] =
    if (!everyui.security.StrictPolicy.on) None
    else Some("xterm.js makes style elements and style attributes, which the strict policy refuses unless its " +
      "style-src allows 'unsafe-inline' (StrictPolicyOptions.styleSources)")

  /** The embed's name: what `Keymap.embed` and `Platform.keyEmbed` call a terminal. */
  val embedName: String = "terminal"

  /** Where the terminal's files are: served next to the app's page on the web (`everyui-terminal/<version>/`, relative
    * to it, or a whole address), read from the classpath on the desktop, and from the APK's assets on Android. */
  var site: EmbedSite = EmbedSite(embedName, "everyui-terminal/" + version, "host.html",
    List("xterm.js", "addon-fit.js", "addon-web-links.js", "bridge/terminal_bridge.js?v=keys-1"))

  /** How many characters written to a terminal not yet made (one in a tab never shown) wait for it: past it, the
    * oldest half goes, from the start of a line, and the terminal says how much as it is first drawn (`dropped`). The
    * engine keeps no more than its scrollback anyway. */
  var waitingMost: Int = 512 * 1024

  /** What a terminal writes first where `n` characters written before it was made were let go (`waitingMost`): a dim
    * line of its own. */
  var dropped: Long => String = n => "\u001b[2m[" + n.toString + " earlier characters not kept]\u001b[0m\r\n"

  /** EveryUI's entries of a terminal's context menu, provider "terminal": Copy (the selection, where there is one),
    * Paste (the clipboard's words, where it can be read, through `pasted`), Select all and Clear (the scrollback). */
  val ownMenu: ActionProvider[TerminalSecondary] = ActionProvider("terminal", s => List(
    Action.now("terminal.copy", TerminalWords.copy)(() => s.selection.foreach(t => Clipboard.copy(t)))
      .copy(enabled = s.selection.nonEmpty),
    Action.now("terminal.paste", TerminalWords.paste)(() => Clipboard.read().map(_.foreach(t => s.terminal.offer(t))).start())
      .copy(enabled = Clipboard.readable),
    Action.now("terminal.selectAll", TerminalWords.selectAll)(() => s.terminal.selectAll()),
    Action.now("terminal.clear", TerminalWords.clear)(() => s.terminal.clear())))

  /** What every terminal's context menu offers (`ownMenu` to begin with); a terminal's own `menuActions` follow it
    * until set. */
  val menuActions: Actions[TerminalSecondary] = new Actions(List(ownMenu))

  /** What shows where no web engine can run a terminal. */
  var unavailable: String = "A terminal needs a web engine, which this device does not have."

  /** `chords` kept for the app's commands while the keys are a terminal's, beside those kept already: they run the
    * app's command and never reach the shell. */
  def keep(chords: Chord*): Unit = {
    val kept = Keymap.embeds().getOrElse(embedName, Nil)
    Keymap.embed(embedName, (kept ++ chords.filterNot(kept.contains))*)
  }

  /** The chords the app takes while the keys are a terminal's, as this platform presses them: those left to it
    * (`Keymap.embed`) and those of every command in force made to win in embeds. */
  private[terminal] def kept(): List[(String, Boolean, Boolean, Boolean, Boolean)] = {
    val command = Platform.commandKey()
    val chords = Keymap.embeds().getOrElse(embedName, Nil) ++
      Keymap.active.flatMap(_.commands()).filter(c => c.enabled() && c.inEmbeds()).flatMap(_.chords())
    chords.filterNot(_.doubleTap)
      .map(c => (c.key, c.ctrl || (c.primary && !command), c.meta || (c.primary && command), c.alt, c.shift)).distinct
  }
}
