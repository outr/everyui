package everyui.render

import everyui.async.Task
import everyui.auth.SignInCallback
import everyui.tvos.{uiSignInClose, uiSignInShow, uiSignInSupported}

/** Signing in with another site on an iPhone and an iPad (`everyui.auth.SignIn`; swift/runtime/SignInRuntime.swift): the
  * provider in the system's own sheet for it (ASWebAuthenticationSession), which has Safari's cookies, so a person signed
  * in to the provider there is signed in here, and which the app can close. The system first asks the person whether the
  * app may use the site to sign in. The redirect to the app's scheme is the sheet's alone to take, so the app declares no
  * URL type for it. An Apple TV has no browser to show the page in, so every sign-in there is None at once; a television
  * signs in with a code shown on the screen instead. */
object SignInAccess {
  def supported(): Boolean = uiSignInSupported()

  def start(callback: SignInCallback, minutes: Double, authorize: String => Task[String],
            done: Option[String] => Unit): Unit =
    if (!supported()) done(None)
    else if (callback.scheme.isEmpty) {
      Platform.log("SignIn: no scheme for the app to come back to (SignInCallback.scheme)")
      done(None)
    }
    else {
      authorize(callback.scheme + ":" + callback.path).map { url =>
        if (url.isEmpty) done(None)
        else sheet(url, callback.scheme, minutes, back => if (back.isEmpty) done(None) else done(Some(back)))
      }.start()
    }

  /** The page with no way back into the app: it is up until the app or the person closes it, or `minutes` pass. */
  def show(minutes: Double, address: Task[String], ended: () => Unit): () => Unit =
    if (!supported()) {
      ended()
      () => ()
    }
    else {
      var over = false
      var showing = 0
      address.map { url =>
        if (!over) {
          if (url.isEmpty) ended() else showing = sheet(url, "", minutes, _ => ended())
        }
      }.start()
      () => {
        over = true
        if (showing > 0) uiSignInClose(showing)
      }
    }

  /** A sheet at `url`, closed once `minutes` pass: `done` told the address it ended at, "" where it was closed or never
    * shown. Its number, for `uiSignInClose`, which does nothing to one that is over. */
  private def sheet(url: String, scheme: String, minutes: Double, done: String => Unit): Int = {
    val number = uiSignInShow(url, scheme, done)
    Platform.after(minutes * 60.0, () => uiSignInClose(number))
    number
  }

  /** A phone has no callback page: the redirect is the app's scheme. */
  def finish(callback: SignInCallback): Boolean = false
  def resumed(callback: SignInCallback): Option[String] = None
}
