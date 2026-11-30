package everyui.component

import everyui.component.feature.MeasuredFeature
import everyui.component.types.Prop

/** A component kept out of sight by what holds it (`Activity.hide`): why, whether what is under it rests (`defers`),
  * and while it does, the work owed to it, each piece once however often it was asked for: the properties written
  * meanwhile (their latest values written out as it wakes), the sizes to read and the containers to lay out. */
private[everyui] final class Resting(var root: Component) {
  // why it is out of sight: a flag for each cause, any of them keeping it there
  private var hidden = false
  private var tab = false
  private var screen = false
  private var window = false

  /** Whether what is under it rests now: written to, it waits. */
  var defers: Boolean = false
  /** Whether it is out of sight no more, or taken apart: what is left of it is let go. */
  var gone: Boolean = false

  /** The work owed, the newest first. */
  var props: List[Prop[?]] = Nil
  var measures: List[MeasuredFeature] = Nil
  var layouts: List[Container] = Nil
  /** The containers among `layouts` whose children changed: measured before they are laid out. */
  var regrown: List[Container] = Nil
  /** How many pieces are owed, and how many there may be before those of what has been taken apart are let go. */
  var owed: Int = 0
  var sweepAt: Int = 64

  /** Since it went to rest: the writes, reads and layouts asked for (every one, those of one property counted each
    * time), and when it went (`Platform.ticks`). For `--debug=events`. */
  var deferred: Int = 0
  var since: Double = 0.0
  /** `deferred` as the last report said it (`DebugEvents`), so each says what came in its own window. */
  var reported: Int = 0

  def has(cause: RestCause): Boolean = cause match {
    case RestCause.Hidden => hidden
    case RestCause.Tab => tab
    case RestCause.Screen => screen
    case RestCause.Window => window
  }

  def set(cause: RestCause, on: Boolean): Unit = cause match {
    case RestCause.Hidden => hidden = on
    case RestCause.Tab => tab = on
    case RestCause.Screen => screen = on
    case RestCause.Window => window = on
  }

  /** Whether nothing keeps it out of sight any more. */
  def none: Boolean = !hidden && !tab && !screen && !window

  /** The first of its causes. */
  def first: RestCause =
    if (hidden) RestCause.Hidden else if (tab) RestCause.Tab else if (screen) RestCause.Screen else RestCause.Window

  /** The first of its causes that `rests` lets put it to rest, if one does. */
  def restingBy(rests: Rests): Option[RestCause] =
    if (hidden && rests.hidden) Some(RestCause.Hidden)
    else if (tab && rests.tabs) Some(RestCause.Tab)
    else if (screen && rests.screens) Some(RestCause.Screen)
    else if (window && rests.window) Some(RestCause.Window)
    else None

  /** Its causes, by name, for `--debug=events`. */
  def causes: String =
    List(if (hidden) "hidden" else "", if (tab) "tab" else "", if (screen) "screen" else "",
      if (window) "window" else "").filter(_.nonEmpty).mkString(",")
}
