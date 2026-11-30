package everyui.render

import everyui.share.SharedContent

/** What the app was shared (`everyui.share.ShareTarget`). A desktop app is in no share sheet (its windows take files
  * dropped on them: `everyui.file.Files.dropTarget`), so it is never opened for a share: None. */
object ShareTargetAccess {
  def received(done: Option[SharedContent] => Unit): Unit = done(None)
}
