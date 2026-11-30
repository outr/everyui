package everyui.component

import everyui.event.Pointer
import everyui.render.Platform

/** What a kind's `presentation` is asked as something goes up (`OverlayForm`): the form the call `asked` for (a
  * button's menu a `Drop`, a remote's menu `Centred`), whether a finger opened it (`finger`, known as it is made, not
  * as it goes up: a slow device can outlast `Pointer.lately`), whether it fits where it would drop, leaving room to tap
  * outside it (`fits`), and how wide the screen is (`width`). Asked again as what it holds is measured, so `fits` can
  * change once. */
final case class OverlayAsk(asked: OverlayForm, finger: Boolean, fits: Boolean, width: Double)

object OverlayAsk {
  /** Whether what goes up now is a finger's: what was used just now was a finger (a tap on a touch laptop as on a
    * phone), or, with no pointer used just now, the screen is touched and has no fine pointer (a phone's menu opened by
    * the app). Never where a remote moves the focus. */
  def finger: Boolean = !Platform.remoteNavigation() &&
    (if (Pointer.recent) Pointer.finger else Platform.touchSupport() && !Platform.pointerSupport())
}
