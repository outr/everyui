package everyui.seam

import reactify.{Channel, Var}

/** A component saying what happened (`chosen`, `opened`, `copied`, `shown`, `nearEnd`), which the app may take over.
  * It is a Channel: the app hears each event (`attach`) once it has been handled. Before EveryUI handles it, the app's
  * `intercept`, where it gives one, is asked, and `Handled.Yes` there stops EveryUI's own handling (a link the app
  * opens itself, a row's open the app routes).
  *
  * {{{
  *   table.chosen.attach(row => status @= row.toString)                          // hear it
  *   table.chosen.intercept @= Some(row => { inspector.show(row); Handled.Yes })  // take it over
  * }}} */
final class Signal[E] extends Channel[E] {
  // made the first time it is asked for, so a signal never intercepted holds nothing for it
  private var taken: Var[Option[E => Handled]] = null

  /** The app's say before EveryUI's own handling: none by default. */
  def intercept: Var[Option[E => Handled]] = {
    if (taken == null) taken = Var(None)
    taken
  }

  /** `e` happened: the app's intercept asked, EveryUI's handling (`own`) run unless it took it, and then `e` told to
    * whatever listens. Whether the app took it. */
  def emit(e: E)(own: E => Unit): Handled = {
    val handled = if (taken == null) Handled.No else taken.get match {
      case Some(f) => f(e)
      case None => Handled.No
    }
    if (handled == Handled.No) own(e)
    this @= e
    handled
  }
}
