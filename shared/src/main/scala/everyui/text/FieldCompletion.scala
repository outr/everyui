package everyui.text

import everyui.chat.{Completion, CompletionAction, CompletionPopup, CompletionRowCtx}
import everyui.component.{Component, InputView}
import everyui.event.KeyEvent
import everyui.render.Platform
import everyui.seam.{Keys, Part}
import everyui.theme.Theme
import reactify.*

/** A field's list of completions ([[everyui.component.TextInput]]'s and [[TextArea]]'s `completions`), worked for
  * `field` over the platform's own field under it (`input`): what is typed (`value`) and where the caret is asked
  * about as the piece being typed (`CompletionToken`), the source's answer listed under the field (or over it where
  * there is no room under it, as on a phone with its keyboard up) as wide as it, and the one chosen put in the piece's
  * place, the caret after it and the field still being typed in, and told on `completed`. `open` follows whether the
  * list shows. It closes as the field loses the focus or stops being typed in, on Escape, when the source answers
  * nothing, and as the field is taken apart (`close`). A row's own action (`Completion.actions`) pressed, or the lit
  * row's removing one by Shift+Delete, runs it without choosing the row: the list stays, a removed row gone from it at
  * once, and the source is asked again for the same piece, its answer shown with the same row lit. Its keys are
  * `keysOf`'s and its rows `rowOf`'s, asked as they are used: the field's own where it has made them
  * (`completionKeys`, `completionRow`), else every field's (`CompletionList.keys`, `CompletionPopup.row`). Where
  * `named` says, an emoji's name being typed (a colon and two letters: `EmojiTyping.nameAt`) is completed first, with the
  * emoji whose names start with it (`EmojiTyping.completions`), the one chosen in its place and a space after it. */
private[everyui] class FieldCompletion(field: Component, input: InputView, value: Var[String], editing: Var[Boolean],
                                       source: Var[Option[CompletionSource]], open: Var[Boolean],
                                       completed: Channel[Completion], points: Double, label: () => String,
                                       keysOf: () => Keys[CompletionList] = () => CompletionList.keys,
                                       rowOf: () => Part[CompletionRowCtx] = () => CompletionPopup.row,
                                       named: () => Boolean = () => false)
  extends CompletionList {
  private val lit: Var[Int] = Var(0)
  private var shown: Vector[Completion] = Vector.empty
  private var popup: Option[CompletionPopup] = None
  // the piece the list is for, and the piece last asked about (a caret moved within it asks nothing again)
  private var token: Option[CompletionToken] = None
  // the emoji name the list is for, where it is for one
  private var word: Option[everyui.chat.TriggerWord] = None
  private var asking: Option[CompletionToken] = None
  // the answers asked for so far: an answer for one before the last is dropped
  private var asked = 0
  // what the field holds just after a completion went in, which asks for nothing until it is typed on
  private var quiet: Option[String] = None
  // the room it keeps from the window's edges and its gap from the field (`Theme.density`), read as it is made
  private val edgeRoom: Double = Theme.density().of(12.0)
  private val margin: Double = Theme.density().of(8.0)
  private val gap: Double = Theme.density().of(4.0)

  private val reactions: List[() => Unit] = {
    val typed = value.attach(_ => if (source().nonEmpty || named()) Platform.later(() => lookup()))
    val moved = input.selected.attach(_ => if (popup.nonEmpty) Platform.later(() => lookup()))
    val left = field.focused.attach(f => if (!f) close())
    val stopped = editing.attach(e => if (!e) close())
    val changed = source.attach(_ => close())
    val lighting = lit.attach(_ => said())
    List(() => value.reactions -= typed, () => input.selected.reactions -= moved,
      () => field.focused.reactions -= left, () => editing.reactions -= stopped, () => source.reactions -= changed,
      () => lit.reactions -= lighting)
  }
  said()

  /** Whether `e` is a key the list takes while it shows (`CompletionList.keys`): kept from the platform's field and
    * from the focus layer, so Escape closes the list and nothing else (not Back, not a dialog the field is in). */
  def keeps(e: KeyEvent): Boolean = commanded(e).nonEmpty

  // what `e` does to the list, while it shows and nothing is being composed
  private def commanded(e: KeyEvent): Option[() => Unit] =
    if (popup.nonEmpty && editing() && !Platform.keyComposing()) keysOf().find(e, this) else None

  def lightNext(): Unit = lit @= CompletionKey.step(lit(), shown.length, forward = true)
  def lightPrevious(): Unit = lit @= CompletionKey.step(lit(), shown.length, forward = false)
  def chooseLit(): Unit = choose(lit())
  def removeLit: Option[() => Unit] = removing.map(a => () => act(lit(), a))

  // the lit row's action that removes it, where it has one
  private def removing: Option[CompletionAction] =
    if (lit() >= 0 && lit() < shown.length) shown(lit()).actions.find(_.removes) else None

  /** `e` done, where the list takes it (`keeps`); whether it did. */
  def key(e: KeyEvent): Boolean = commanded(e) match {
    case Some(f) =>
      f()
      true
    case None => false
  }

  // the emoji name at the caret listed, where names are completed (`named`); else the piece at the caret asked about
  private def lookup(): Unit = {
    val now = value()
    val name = if (named()) EmojiTyping.nameAt(now, math.max(0, math.min(now.length, input.caret))) else None
    name match {
      case Some(w) if field.focused() && editing() && !quiet.contains(now) =>
        quiet = None
        val t = CompletionToken(w.start, w.end, ":" + w.prefix)
        if (!asking.contains(t)) {
          asked += 1
          asking = Some(t)
          word = Some(w)
          show(t, EmojiTyping.completions(w.prefix))
        }
      case _ =>
        if (word.nonEmpty) close()
        ask()
    }
  }

  // the piece at the caret asked of the source, where the field is being typed in and the source wants it asked
  private def ask(): Unit = source() match {
    case Some(s) if field.focused() && editing() && !quiet.contains(value()) =>
      quiet = None
      val now = value()
      val t = CompletionToken.at(now, math.max(0, math.min(now.length, input.caret)), s.separators)
      if (t.text.trim.length < math.max(1, s.minimum)) close()
      else if (!asking.contains(t)) {
        asked += 1
        val mine = asked
        asking = Some(t)
        s.complete(t.text).map(found => if (mine == asked && field.focused() && editing()) show(t, found)).startUnit()
      }
    case _ => if (!quiet.contains(value())) close()
  }

  // `found` listed for `t`, the row at `at` lit (the first, but for a list shown again after an action)
  private def show(t: CompletionToken, found: Vector[Completion], at: Int = 0): Unit = {
    drop()
    if (found.isEmpty) close()
    else {
      token = Some(t)
      shown = found
      lit @= math.max(0, math.min(at, found.length - 1))
      val rows = if (word.nonEmpty) 0 else source().map(_.rows).getOrElse(0)
      var p = new CompletionPopup(found, lit, field.size.width(), points, rows, actions = true, rowPart = rowOf())
      field.window.root.children += p
      // where neither under the field nor over it has room for its rows (a phone with its keyboard up), as many as fit
      val room = math.max(field.window.root.size.height() - edgeRoom - field.absoluteTop - field.size.height(),
        field.absoluteTop - edgeRoom)
      val shows = if (rows > 0) math.min(rows, found.length) else found.length
      if (p.size.height() > room && shows > 1) {
        val line = p.rowAt(0).map(_.size.height()).getOrElse(0.0)
        val fit = if (line > 0.0) math.max(1, ((room - (p.size.height() - line * shows)) / line).toInt) else shows
        if (fit < shows) {
          field.window.root.children -= p
          p.dispose()
          p = new CompletionPopup(found, lit, field.size.width(), points, fit, actions = true, rowPart = rowOf())
          field.window.root.children += p
        }
      }
      val list = p
      list.position.left := math.max(0.0, math.min(field.absoluteLeft, field.window.root.size.width() - list.size.width()))
      list.position.top := {
        val top = field.absoluteTop
        val under = top + field.size.height() + gap
        val over = top - list.size.height() - gap
        val below = field.window.root.size.height() - margin - under
        // under it where it fits there, else over it where it fits, else on the side with more room
        if (list.size.height() <= below || (over < margin && below >= top)) under else math.max(margin, over)
      }
      list.chosen.attach(i => choose(i))
      list.acted.attach { case (i, a) => act(i, a) }
      popup = Some(list)
      open @= true
      said()
    }
  }

  // the action `a` of the row at `i` run, the row not chosen and the field kept as it is: a removing one takes the row
  // out of the list at once (the list closing where it was the last), and the source is asked again for the same
  // piece, its answer shown with the same row lit, so what the action changed shows
  private def act(i: Int, a: CompletionAction): Unit = token.foreach { t =>
    everyui.error.Errors.guard("completion action " + a.label, ())(a.run())
    if (a.removes && i >= 0 && i < shown.length) {
      val left = shown.patch(i, Nil, 1)
      show(t, left, if (lit() > i) lit() - 1 else lit())
    }
    if (popup.nonEmpty && word.isEmpty) source().foreach { s =>
      asked += 1
      val mine = asked
      asking = Some(t)
      s.complete(t.text).map(found => if (mine == asked && popup.nonEmpty) show(t, found, lit())).startUnit()
    }
  }

  // the completion at `i` in place of the piece, the caret after it, the field still being typed in
  private def choose(i: Int): Unit = {
    val chosen = if (i >= 0 && i < shown.length) Some(shown(i)) else None
    val at = token
    val emoji = word
    val s = source()
    close()
    chosen.foreach { c =>
      at.foreach { t =>
        // an emoji in its name's place with a space after it, as a composer puts it; else in the piece's place
        val (next, caret) = emoji match {
          case Some(w) => everyui.chat.TriggerWord.replace(value(), w, c.insert)
          case None => CompletionToken.replace(value(), t, c.insert, s.map(_.after).getOrElse(""),
            s.map(_.separators).getOrElse(""))
        }
        quiet = Some(next)
        value @= next
        input.moveCaret(caret)
        Platform.later(() => input.moveCaret(caret))
        field.focus()
        // a click on the list may have taken the platform's field out of typing
        editing @= true
      }
      // (an emoji is the field's own, not one of the app's completions)
      if (emoji.isEmpty) completed @= c
    }
  }

  /** The list closed, and any answer still to come dropped. */
  def close(): Unit = {
    asked += 1
    asking = None
    token = None
    word = None
    shown = Vector.empty
    drop()
    if (open()) open @= false
    said()
  }

  private def drop(): Unit = {
    popup.foreach { p =>
      field.window.root.children -= p
      p.dispose()
    }
    popup = None
  }

  // the field said to a screen reader as a combo box, its list the one showing and its lit row the active one
  private def said(): Unit = input.node.setCompletionList(source().nonEmpty || named(), popup.map(_.node),
    popup.flatMap(_.rowAt(lit())).map(_.node),
    () => if (lit() < 0 || lit() >= shown.length) label()
      else shown(lit()).label + shown(lit()).detail.map(d => ", " + d).getOrElse(""))

  /** Closed, and no longer following the field: as it is taken apart. */
  def dispose(): Unit = {
    close()
    reactions.foreach(f => f())
  }
}
