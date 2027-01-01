package everyui.render

import android.content.{ActivityNotFoundException, Intent}
import android.net.Uri
import everyui.async.Task
import everyui.auth.SignInCallback

/** Signing in with another site on Android (`everyui.auth.SignIn`): the provider in a Custom Tab, the browser's own
  * window over the app (Chrome's and the others' that take the Custom Tabs extras, asked for without the library),
  * and the redirect to the app's own scheme (`SignInCallback.scheme`), which the app's manifest sends back to its
  * activity (`EveryUIActivity.onNewIntent`, `returned`). The person back in the app with no redirect (the tab closed,
  * Back) is None. Where nothing can show the page (a television without a browser) it is None at once. */
object SignInAccess {
  private var waiting: Option[(String, Option[String] => Unit)] = None
  private var stopResume: () => Unit = () => ()

  def supported(): Boolean = true

  def start(callback: SignInCallback, minutes: Double, authorize: String => Task[String],
            done: Option[String] => Unit): Unit =
    if (callback.scheme.isEmpty) {
      Platform.log("SignIn: no scheme for the app to come back to (SignInCallback.scheme)")
      done(None)
    }
    else {
      end(None)
      val redirect = callback.scheme + ":" + callback.path
      authorize(redirect).map { url =>
        if (url.isEmpty) done(None)
        else {
          waiting = Some(redirect -> done)
          // the redirect comes before the activity resumes (onNewIntent, then onResume): resumed without it is the
          // person come back without signing in
          stopResume = Platform.onResume(() => Platform.after(0.5, () => end(None)))
          Platform.after(minutes * 60.0, () => if (waiting.exists(_._2 eq done)) end(None))
          if (!opened(url)) end(None)
        }
      }.start()
    }

  /** The provider in a Custom Tab with no way back into the app: over once the person is back in the app (the tab closed,
    * Back) or `minutes` pass, and taken away by the app where it is still in front. */
  def show(minutes: Double, address: Task[String], ended: () => Unit): () => Unit = {
    var over = false
    var showing = false
    var stopWatching: () => Unit = () => ()
    def finished(): Unit = {
      showing = false
      stopWatching()
      stopWatching = () => ()
      ended()
    }
    address.map { url =>
      if (!over) {
        if (url.isEmpty) ended()
        else {
          showing = true
          stopWatching = Platform.onResume(() => Platform.after(0.5, () => if (showing) finished()))
          Platform.after(minutes * 60.0, () => if (showing) finished())
          if (!opened(url)) finished()
        }
      }
    }.start()
    () => {
      over = true
      if (showing) {
        finished()
        front()
      }
    }
  }

  // the provider's page in a Custom Tab; false where nothing here shows one. Its address is not logged: it has the
  // sign-in's state in it
  private def opened(url: String): Boolean = {
    val intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
    val extras = new android.os.Bundle()
    extras.putBinder("android.support.customtabs.extra.SESSION", null)
    intent.putExtras(extras)
    try {
      Host.activity.startActivity(intent)
      true
    }
    catch {
      case _: ActivityNotFoundException =>
        Platform.log("SignIn: nothing here shows a web page")
        false
    }
  }

  private val closing = "everyui.signin.closing"

  // The app's own activity asked for again, which takes away what is above it in its task: the tab, which has no other
  // way to be closed. Where the person has gone on to another app by then the system leaves them there.
  private def front(): Unit =
    try Host.activity.startActivity(new Intent(Host.activity, Host.activity.getClass)
      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(closing, true))
    catch { case t: Throwable => Platform.logError("SignIn: the app would not come to the front", t) }

  /** Whether the activity was asked for again only to take the tab away (`front`), which is no launch of the app's. */
  def closed(intent: Intent): Boolean = intent.getBooleanExtra(closing, false)

  /** An address the activity was opened with: the sign-in's redirect, where one is waiting for it (true). */
  def returned(address: String): Boolean = waiting match {
    case Some((redirect, _)) if address.startsWith(redirect) =>
      end(Some(address))
      true
    case _ => false
  }

  private def end(result: Option[String]): Unit = waiting.foreach { case (_, done) =>
    waiting = None
    stopResume()
    stopResume = () => ()
    done(result)
  }

  /** A phone has no callback page: the redirect is the app's scheme. */
  def finish(callback: SignInCallback): Boolean = false
  def resumed(callback: SignInCallback): Option[String] = None
}
