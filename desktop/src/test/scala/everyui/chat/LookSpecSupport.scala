package everyui.chat

import everyui.component.{Component, Container, RichText, TextView}
import everyui.event.{Pointer, PointerKind}
import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.render.{Host, TextSelection}
import everyui.{FxSpec, ui}
import javafx.geometry.Point2D
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}
import reactify.*

/** What the specs of a conversation's looks (`ConversationLook`, `MessagePieces`, `Transcript.looks`) share: the three
  * ready-made looks by name, a transcript drawn in one on the desktop's real nodes and everything the app's and
  * EveryUI's pieces were set to put back after, and the ways into what a row draws, found by what it is (an avatar,
  * the author's name, the words) rather than by a field of the view's, so a layout that nests them otherwise is read
  * the same. */
trait LookSpecSupport extends FxSpec {
  protected val ada: Participant = Participant("u-ada", "Ada")
  protected val bo: Participant = Participant("agent-bo", "Bo")
  protected val me: Participant = Participant("u-me", "Me")
  // a time long past: every time is then shown the same however long the spec takes
  protected val t0: Long = 1700000000000L
  protected val minute: Long = 60000L
  protected val phone: Double = 390.0
  protected val long: String = "A reply long enough to wrap onto more than one line in a transcript of any width the " +
    "specs draw, so that its words run on under the first line, and then some more words after that to be sure."

  /** The three ready-made looks, by name. */
  protected def looks: List[(String, ConversationLook)] = List(
    "bubbles" -> Transcript.looks.bubbles,
    "plain rows" -> Transcript.looks.plainRows,
    "compact" -> Transcript.looks.compact)

  /** The room a look draws in, from EveryUI's own (`ConversationLook.room`). */
  protected def roomOf(look: ConversationLook): TranscriptLook = fx(look.room(Transcript.defaults.look()))

  protected def press(code: KeyCode): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false))
  }

  /** `c` on the screen for `test`, and after it everything a spec may have set put back: the pieces, the parts, the
    * looks, the room, the direction, the focus and the selection. */
  protected def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      TextSelection.letGo()
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
      MessageView.parts.face.reset()
      MessageView.parts.header.reset()
      MessageView.parts.words.reset()
      MessageView.parts.bubble.reset()
      MessageView.parts.foot.reset()
      Transcript.parts.message.reset()
      Transcript.parts.marker.reset()
      Transcript.parts.day.reset()
      Transcript.conversationLook.reset()
      Transcript.defaults.look.reset()
      Direction.set(false)
    }
  }

  // (on the FX thread, or from it)
  protected def onFx[T](f: => T): T = if (javafx.application.Platform.isFxApplicationThread) f else fx(f)

  // a few turns for the rows to be measured and laid out
  protected def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))

  /** A transcript `width` by `height` of `entries`, drawn in `look` where one is given (else as the app's), no days
    * named unless `days`. */
  protected def transcript(entries: Var[Vector[ChatEntry]], look: Option[ConversationLook] = None,
                           width: Double = 800.0, height: Double = 900.0, days: Boolean = false,
                           older: Option[() => everyui.async.Task[Vector[ChatEntry]]] = None): Transcript = {
    val t = fx(new Transcript(entries, older))
    fx {
      t.dayMarkers @= days
      look.foreach(l => t.conversationLook @= l)
      t.size.width @= width
      t.size.height @= height
    }
    t
  }

  protected def row(t: Transcript, key: String): ChatRow =
    onFx(t.list.rowAt(t.list.indexOf(key)).get.asInstanceOf[ChatRow])
  protected def view(t: Transcript, key: String): MessageView = onFx(row(t, key).message.get)
  /** What the row showing `key` draws. */
  protected def shown(t: Transcript, key: String): Component = onFx(row(t, key).shown.get)

  protected def all(c: Component): List[Component] = c :: (c match {
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })
  // `c` and everything in it, but what is under `skip`
  protected def allBut(c: Component, skip: Component => Boolean): List[Component] =
    if (skip(c)) Nil else c :: (c match {
      case k: Container => k.children().toList.flatMap(allBut(_, skip))
      case _ => Nil
    })
  protected def within(c: Component, of: Component): Boolean = (c eq of) || c.parent().exists(p => within(p, of))
  // whether `c` shows: it and everything it is in, up to `upTo`
  protected def showing(c: Component, upTo: Component): Boolean =
    c.visible() && ((c eq upTo) || c.parent().forall(p => showing(p, upTo)))

  protected def words(c: Component): List[String] = onFx(all(c).collect {
    case v: TextView => v.content()
    case r: RichText => r.runs().map(_.text).mkString
  })

  protected def texts(c: Component): Vector[RichText] = c match {
    case r: RichText => Vector(r)
    case _ => c.childComponents.flatMap(texts)
  }
  // the words marked under `c`, each line's or cell's marked runs joined
  protected def markedNow(c: Component): Vector[String] =
    texts(c).map(_.runs().filter(_.mark.nonEmpty).map(_.text).mkString).filter(_.nonEmpty)
  // each marked run under `c`, in order (words drawn plain hold several in one line of words)
  protected def markedRuns(c: Component): Vector[String] =
    texts(c).flatMap(_.runs().filter(_.mark.nonEmpty).map(_.text)).filter(_.nonEmpty)

  /** Where `c` is from `from`'s corner: left, top, width, height. */
  protected def rel(c: Component, from: Component): (Double, Double, Double, Double) = onFx(
    (c.absoluteLeft - from.absoluteLeft, c.absoluteTop - from.absoluteTop, c.size.width(), c.size.height()))

  /** The author's face drawn for `v` (an `Avatar` not in the bubble, where the line over the words has its own). */
  protected def faceOf(v: MessageView): Option[Avatar] = onFx(allBut(v, _ eq v.bubble).collectFirst {
    case a: Avatar if showing(a, v) => a
  })
  /** The author's name drawn for `v`, shown or not. */
  protected def nameOf(v: MessageView, name: String): Option[TextView] = onFx(all(v).collectFirst {
    case w: TextView if w.content() == name => w
  })
  /** The words `v` draws: EveryUI's Markdown, else the first selectable component in it. */
  protected def wordsOf(v: MessageView): Component = onFx(all(v).collectFirst { case w: MessageMarkdown => w }
    .orElse(all(v).find(c => c.selectable() && !(c eq v))).get)
  /** The header drawn for `v`: what holds the author's name (or, for one's own, the time), up to what holds the words
    * too. */
  protected def headerOf(v: MessageView, holding: Component): Component = onFx {
    val w = wordsOf(v)
    var at = holding
    while (at.parent().exists(p => !(p eq v) && !within(w, p))) at = at.parent().get
    at
  }
  /** The time over a leading message, where its header shows it: the muted words whose tip is the exact time. */
  protected def timeOf(v: MessageView, time: Long): Option[TextView] = onFx(allBut(v, _ eq v.bubble).collectFirst {
    case w: TextView if w.tooltip() == everyui.util.Format.time(time) => w
  })

  protected def atBottom(t: Transcript): Boolean = t.list.offset() >= t.list.total - t.list.size.height() - 1.0
  // how far below the top of the view the entry starts
  protected def below(t: Transcript, id: String): Double = t.list.top(t.list.indexOf(id)) - t.list.offset()
  /** The ids of the rows placed in the view now. */
  protected def placed(t: Transcript): Set[String] = fx(t.list.rows.filter(_.visible()).flatMap(r =>
    t.list.itemAt(r.index()).map(_.id)).toSet)

  // the pointer moved over the row showing `key`, 10 down it
  protected def hover(t: Transcript, key: String): Unit = fx {
    Pointer.consumed = None
    val i = t.list.indexOf(key)
    t.list.event.pointer.heard(t.list.event.pointer.move, PointerKind.Move, t.list.absoluteLeft + 60.0,
      t.list.absoluteTop + t.list.top(i) - t.list.offset() + 10.0)
  }
  // and off the transcript
  protected def leave(t: Transcript): Unit = fx {
    Pointer.consumed = None
    t.list.event.pointer.heard(t.list.event.pointer.leave, PointerKind.Leave, t.list.absoluteLeft - 10.0, 0.0)
  }
  protected def barShows(t: Transcript, key: String): Boolean =
    t.actions.exists(b => b.showing() && b.message().exists(_.id == key))

  // ---- the pointer's presses, moves and releases as the window's own events (as TextSelectionSpec sends them) ----

  private var pressedOn: javafx.scene.Node = null
  protected def mouse(kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit = fx {
    Host.root.applyCss()
    Host.root.layout()
    val target = if (kind == MouseEvent.MOUSE_PRESSED || pressedOn == null) {
      val at = TextSelection.nodeAt(new Point2D(x, y))
      if (at == null) Host.root else at
    } else pressedOn
    if (kind == MouseEvent.MOUSE_PRESSED) pressedOn = target
    if (kind == MouseEvent.MOUSE_RELEASED) pressedOn = null
    val held = kind != MouseEvent.MOUSE_RELEASED
    javafx.event.Event.fireEvent(target, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false,
      false, false, held, false, false, false, false, false, null))
  }
  protected def drag(x: Double, y: Double, toX: Double, toY: Double): Unit = {
    mouse(MouseEvent.MOUSE_PRESSED, x, y)
    (1 to 6).foreach(i => mouse(MouseEvent.MOUSE_DRAGGED, x + (toX - x) * i / 6.0, y + (toY - y) * i / 6.0))
    mouse(MouseEvent.MOUSE_RELEASED, toX, toY)
  }
  protected def selected(): String = fx(everyui.render.Platform.selectedText())
}
