package everyui.seam

import reactify.Var

/** How something is shown or done, as a function: EveryUI's own way (`own`) while this is None, the app's once it
  * sets one. A toast put up under the app's own bell, a copy through the app's own clipboard, a file chosen in the
  * app's own picker. The app's function is handed what EveryUI would have shown, and gives what EveryUI's own would
  * have given.
  *
  * {{{
  *   Toast.presenter @= Some(r => bell.add(r.message))
  *   Toast.presenter @= None                       // EveryUI's own again
  * }}} */
final class Presenter[R, A](own: R => A) extends Var[Option[R => A]](None) {
  /** `r` shown or done: by the app's function where it gave one, else by EveryUI's own. */
  def present(r: R): A = get match {
    case Some(f) => f(r)
    case None => own(r)
  }

  /** EveryUI's own way, for an app's function that adds to it rather than replaces it. */
  def fallback(r: R): A = own(r)
}
