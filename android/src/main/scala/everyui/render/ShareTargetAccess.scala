package everyui.render

import everyui.share.SharedContent

/** What the app was shared (`everyui.share.ShareTarget`). An Android app is in the system's share sheet only where
  * its own manifest declares an ACTION_SEND activity, which EveryUI's does not, so it is never opened for a share:
  * None. */
object ShareTargetAccess {
  def received(done: Option[SharedContent] => Unit): Unit = done(None)
}
