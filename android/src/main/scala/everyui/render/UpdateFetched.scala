package everyui.render

import everyui.update.UpdateFailure

/** How the fetching of an update's file ended (`UpdateFetch`): it is all there; broken off, to go on later; stopped, as
  * it was told to; or it will not come, and why. */
private[render] enum UpdateFetched {
  case Complete, Interrupted, Stopped
  case Failed(why: UpdateFailure)
}
