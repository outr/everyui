package everyui.event

import everyui.render.Platform

/** The last pointer event a handler consumed; a component under it does not fire it again. Where the platform tells
  * its events apart (`Platform.pointerEvent`: the web, the desktop), it is that one event, however long its handlers
  * take as it climbs (a button whose work draws a list again, which a container under it must still not hear); where
  * it does not, the hold lasts only `hold` milliseconds, so a second click at the very same pixel, even a quick double
  * click, is a new event and fires. */
object Pointer {
  var consumed: Option[PointerEvent] = None
  /** When `consumed` was consumed, by `Platform.ticks()`. */
  var consumedAt: Double = 0.0
  /** Which of the platform's events `consumed` was (`Platform.pointerEvent`), -1 where it cannot tell. */
  var consumedEvent: Long = -1L
  /** How long a consumed event keeps its equals from firing: far longer than one event's climb, far shorter than any
    * two clicks a person makes. */
  val hold: Double = 30.0
  /** When a pointer last went down, moved or clicked, by `Platform.ticks()`. */
  var usedAt: Double = -1.0e9
  /** How soon after a pointer was used a focus change counts as its doing, in milliseconds. */
  val lately: Double = 250.0

  /** Whether a pointer was used just now: a focus that moves now was moved by it, not by a key. */
  def recent: Boolean = Platform.ticks() - usedAt < lately

  /** Whether the pointer's event being heard now came of the pointer itself moving, rather than of what is under a still
    * pointer moving: a browser (Chrome after a scroll or a layout), JavaFX (at every pulse) and Qt (a widget shown or
    * moved under it) all say a still pointer came onto what slid under it, at the place it already was. What moves the
    * focus as the pointer comes onto something (a TV's pointer, `Focus.remotePointer`; a menu's entry) does so only where
    * this holds, so the keys revealing a card in a row under a resting pointer do not hand the focus to the card that
    * slides under it, and on to the next (NaboTV's Home on LG's webOS TV 26 Simulator, some 40 cards in 6 s). True on a
    * platform that tells nothing of it (Android, whose hovers come of the pointer's own moves; tvOS; Roku). */
  def moved: Boolean = movedNow
  private var movedNow = true
  // where the pointer was at its last own event (a move, a press, a release), in the platform's coordinates; NaN until one
  private var lastX = Double.NaN
  private var lastY = Double.NaN

  /** Told by the platform, before what hears it does, of a pointer event at `x`, `y` (its own coordinates, any units, the
    * same for every event: the web's client pixels, the screen's on the desktop): it moved where that is not where the
    * pointer last was, and never where nothing is known of where it was (a page or a window coming up under a pointer
    * that has not moved over it yet). `own` is the pointer's own event (a move, a press, a release), where it is from
    * then on; an enter, an over, a leave or an out is only looked at, since the platform says those as content moves
    * as well, and a move onto something says them once for each thing it comes onto. Less than `stirs` from where it
    * was is not a move (an engine that rounds the place it says a still pointer is at, beside the fractions of its
    * own moves), and where it was stays put until it is moved from: a pointer crept along a fraction at a time moves
    * once it has come that far. */
  private[everyui] def at(x: Double, y: Double, own: Boolean): Unit = {
    val known = !lastX.isNaN
    movedNow = known && (math.abs(x - lastX) >= stirs || math.abs(y - lastY) >= stirs)
    if (own && (movedNow || !known)) {
      lastX = x
      lastY = y
    }
  }
  /** How far the pointer goes, in the platform's coordinates, before it has moved (`at`). */
  val stirs: Double = 1.0

  /** Told by a platform that tells it apart itself (Qt, whose layer compares the cursor's place): whether the event about
    * to be heard came of the pointer moving (`moved`). */
  private[everyui] def told(moved: Boolean): Unit = movedNow = moved

  /** Whether the pointer last pressed, moved or clicked was a finger on the screen (`PointerEvent.finger`) rather than
    * a mouse or a trackpad. */
  var finger: Boolean = false

  /** Whether a finger was used just now: what is put up now was put up by a touch, on a touch laptop as on a phone. */
  def byFinger: Boolean = recent && finger

  private var focusing: Option[PointerEvent] = None
  private var focusingAt: Double = 0.0
  private var focusingEvent: Long = -1L

  // whether the platform's event now is `told` (or, where it cannot tell, whether `at` was a moment ago)
  private[everyui] def same(told: Long, at: Double): Boolean =
    if (told >= 0L) Platform.pointerEvent() == told else Platform.ticks() - at < hold

  /** Record that `event`, climbing, focused a component: the ones it climbs through after, its containers, do not take the
    * focus from it. */
  def focused(event: PointerEvent): Unit = {
    focusing = Some(event)
    focusingAt = Platform.ticks()
    focusingEvent = Platform.pointerEvent()
  }

  /** Whether `event` has already focused a component inside the one it is climbing through now. */
  def focusedBy(event: PointerEvent): Boolean = focusing.contains(event) && same(focusingEvent, focusingAt)

  /** Whether `event` is the one just consumed, still climbing, which the components under it must not fire. */
  def blocks(event: PointerEvent): Boolean =
    consumed.contains(event) && same(consumedEvent, consumedAt)

  /** What of the wheel's turn being heard now went unused, for what holds the component to have: `LeftAcross` and
    * `LeftDown` (bits). A scroll that cannot go the way of a turn leaves it to the scroll it is in (`leaveWheel`), as a
    * browser chains a turn on: a table that scrolls sideways in a page that scrolls down takes a sideways turn and leaves
    * one down to the page. The platform clears it before each turn it tells and reads it after (Qt, whose layer hands
    * what is left up the components under the pointer; JavaFX tells every one of them the whole turn). */
  private[everyui] def wheelLeft: Int = (if (leftAcross) LeftAcross else 0) + (if (leftDown) LeftDown else 0)
  val LeftAcross: Int = 2
  val LeftDown: Int = 4
  private var leftAcross = false
  private var leftDown = false

  /** The wheel's turn being heard left, across and down, to what holds the component hearing it (`wheelLeft`). */
  def leaveWheel(across: Boolean, down: Boolean): Unit = {
    if (across) leftAcross = true
    if (down) leftDown = true
  }

  /** Whether the wheel's turn being told is a touchpad's, in its own pixels, rather than a mouse wheel's notches
    * (`PointerEvent.fine`): set by the platform before it tells each turn, where it can tell them apart (Qt, by its
    * layer's `smooth`; JavaFX, where it says fingers turned it). The web cannot (a browser gives both in pixels), and
    * Android's wheel is a mouse's (a touchpad's two fingers come to it as a drag): there every turn is a wheel's. */
  private[everyui] var wheelFine: Boolean = false

  /** A new turn of the wheel being told: nothing of it left yet (`wheelLeft`). */
  private[everyui] def wheelTold(): Unit = {
    leftAcross = false
    leftDown = false
  }

  /** Whether the context menu just asked for was the app's to show: a handler consumed it, or put a menu (or any
    * dialog) up for it (PointerEvents). Where it was not, the platform's own shows, as a browser's Copy and Look Up. */
  def menuAnswered: Boolean = consumed.exists(_.kind == PointerKind.Menu) && Platform.ticks() - consumedAt < hold

  /** Whether the wheel's turn being heard now was taken by what heard it (`PointerEvent.consume`), here or in something
    * inside it: the browser's own scroll, which no component hears, is then kept from it too. */
  private[everyui] def wheelTaken: Boolean =
    consumed.exists(_.kind == PointerKind.Wheel) && same(consumedEvent, consumedAt)

  private var textAt: Double = -1.0e9

  /** Told by the platform: a press went down on words that can be selected (`Component.selectable`). */
  def pressedText(): Unit = textAt = Platform.ticks()

  /** Whether the press going down now is on words that can be selected: a drag from there selects them, and is not
    * a list's row dragged. */
  def onText: Boolean = Platform.ticks() - textAt < hold
}
