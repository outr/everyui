package everyui.widget

import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Row, TextView}
import everyui.component.types.Live
import everyui.i18n.Words
import everyui.kit.Spinner
import everyui.render.Platform
import everyui.theme.Theme

/** What a widget's configure screen asks the app for as it opens (the kind's choices, a setting's options), and the
  * part of the screen it has: "Loading…" until it answers, what `shown` makes of the answer then, and words saying it
  * could not be loaded with a button to ask again where it throws or is longer than `WidgetOffer.patience`. A Task has
  * no other way to say it failed; an answer later than that is shown as it comes. `changed` hears each change of its
  * part. It is asked for on the thread that draws, as the app's own tasks are, and answers on whichever it likes. */
private[widget] class WidgetOffer[T](name: String, ask: () => Task[T], width: Double, shown: T => WidgetPart,
                                     changed: () => Unit) {
  // the time it was asked for last, so that the wait for one before is over
  private var turn = 0
  private var has: Option[T] = None
  private var part: WidgetPart = WidgetPart(Vector.empty)

  /** What it answered, once it has. */
  def answer: Option[T] = has
  /** Its part of the screen now. */
  def now: WidgetPart = part

  /** Ask for it, or ask again. */
  def load(): Unit = {
    turn += 1
    val at = turn
    put(waiting)
    Platform.after(WidgetOffer.patience, () => failed(at))
    try ask().map(t => Platform.later(() => answered(t))).start()
    catch {
      case t: Throwable =>
        Platform.logError("widget: " + name + " could not be asked for", t)
        failed(at)
    }
  }

  /** `t` is the answer: the first is the one shown. */
  def answered(t: T): Unit = if (has.isEmpty) {
    has = Some(t)
    put(shown(t))
  }

  private def failed(at: Int): Unit = if (has.isEmpty && at == turn) {
    // said once, however it failed
    turn += 1
    put(sorry)
  }

  private def put(next: WidgetPart): Unit = {
    val before = part.components
    part = next
    changed()
    // a turn later: the button that asked again is still being pressed
    if (before.nonEmpty) Platform.later(() => before.foreach(_.dispose()))
  }

  private def body: Double = Theme.typeScale().size(Theme.typeScale().body, 14.0)

  private def waiting: WidgetPart = {
    val spinner = new Spinner(tint = () => Theme.accent())
    spinner.readerHidden @= true
    val words = TextView(Words.loading, body, Theme.muted())
    words.liveRegion @= Live.Polite
    WidgetPart(Vector(Row(Theme.density().of(8.0), middle = true)(spinner, words)))
  }

  private def sorry: WidgetPart = {
    val words = TextView.wrapped(Words("widget.notLoaded"), width, body, Theme.text())
    words.liveRegion @= Live.Polite
    WidgetPart(Vector(words, new Button(Words.retry, () => load(), style = ButtonStyle.Tonal)))
  }
}

private[widget] object WidgetOffer {
  /** How long an answer is waited for before the screen says it could not be loaded, in seconds (a spec's to shorten). */
  var patience: Double = 10.0
}
