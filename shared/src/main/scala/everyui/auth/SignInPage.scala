package everyui.auth

import everyui.async.Task
import everyui.render.SignInAccess
import reactify.*

/** A provider's page put up by `SignIn.show`, for a sign-in the app's server finishes: `close` it once the app hears it
  * is signed in, and `closed` says the page is over, by either side. */
final class SignInPage private[auth] (minutes: Double, address: Task[String]) {
  private val gone: Var[Boolean] = Var(false)
  /** Whether the page is over: closed by the app or the person, never shown (the address "", or nothing here to show it),
    * or `minutes` passed. Only as far as the platform tells: a desktop's browser says nothing of a tab the person
    * closes, and the web takes a window parted from the app for a closed one. So it is no word on whether the person
    * signed in, which the app's server alone knows. */
  val closed: Val[Boolean] = gone

  private var over = false
  private val closing: () => Unit = SignInAccess.show(minutes, address, () => end())

  /** The page taken away where the platform can (a phone's sheet or tab, the web's window; a desktop's browser keeps its
    * tab, and the app's window comes to the front), or never shown where its address has not come. Once; nothing after. */
  def close(): Unit = if (!over) {
    closing()
    end()
  }

  private def end(): Unit = if (!over) {
    over = true
    gone @= true
  }
}
