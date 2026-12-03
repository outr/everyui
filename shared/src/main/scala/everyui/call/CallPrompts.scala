package everyui.call

import reactify.*

/** What EveryUI asks the person on a platform where no browser asks for it (Qt's calls, LiveKit's client in a page of
  * its own): whether the app may use the microphone and the camera, and which screen or window to share. By default
  * (None) EveryUI puts up a dialog of its own; an app answers in its own way by setting one, as its own onboarding asks
  * or by its own policy. A microphone or a camera let once is let from then on, on this device (it is not asked
  * again); one refused is refused until the app runs again.
  *
  * {{{
  *   CallPrompts.permission @= Some(ask => myOnboarding.ask(ask.camera)(ok => if (ok) ask.allow() else ask.refuse()))
  *   CallPrompts.screen @= Some(ask => ask.sources.headOption.fold(ask.cancel())(ask.choose))
  * }}} */
object CallPrompts {
  /** The app's own answer to the microphone or the camera asked for; None, EveryUI's dialog. */
  val permission: Var[Option[MediaAsk => Unit]] = Var(None)

  /** The app's own choice of a screen or a window to share; None, EveryUI's dialog. */
  val screen: Var[Option[ScreenAsk => Unit]] = Var(None)
}
