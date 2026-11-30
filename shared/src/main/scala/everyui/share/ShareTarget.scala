package everyui.share

import everyui.async.Task
import everyui.render.ShareTargetAccess

/** The app as a target of the system's share sheet: what the person shared with it, as the app was opened for it.
  *
  * On the web it is an installed web app with a share target in its manifest (`everyui.sbt.WebShareTarget`, through
  * `WebAppManifest.shareTarget`), which Android (Chrome, Edge), ChromeOS and Windows offer in their share sheets. A
  * share opens the app at the target's action: a GET target with the words in its address, a POST one through
  * EveryUI's service worker, which keeps the words and files and opens the action naming them. `received` reads either
  * the same way, from the manifest's own names, and lets them go: they are taken out of the address and the worker's
  * keeping, so it answers them once, and None after (a reload, a second call). Elsewhere it answers None.
  *
  * {{{
  *   ShareTarget.received.map(_.foreach { shared =>
  *     shared.url.orElse(shared.text).foreach(composer.insert)
  *     shared.files.foreach(attach)
  *   }).start()
  * }}} */
object ShareTarget {
  /** What the app was opened to be handed, once: None where it was not opened for a share, or it was read already. */
  def received: Task[Option[SharedContent]] =
    Task.async[Option[SharedContent]](done => ShareTargetAccess.received(done))
}
