package everyui.render

import everyui.share.SharedContent

/** What the app was shared (`everyui.share.ShareTarget`). A television has no share sheet, so the app is never
  * opened for a share: None. */
object ShareTargetAccess {
  def received(done: Option[SharedContent] => Unit): Unit = done(None)
}
