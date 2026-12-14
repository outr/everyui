package everyui.health

import everyui.health.HealthFailure.*

/** What the client library threw, as a HealthFailure. It turns Health Connect's errors into Java's exceptions: a
  * permission not held (or reading with the app closed not granted) a SecurityException; a token or a request it
  * cannot take an IllegalArgumentException, which for `changes` can only be the token, too old or not valid, so the
  * app's remedy, a full read and a new token, is the same as for one Health Connect says has expired; anything else
  * (busy, asked too often, not reached) as it comes. */
object HealthFailures {
  def of(t: Throwable, changes: Boolean): HealthFailure = t match {
    case s: SecurityException => HealthNotGranted(message(s))
    case _: IllegalArgumentException if changes => HealthTokenExpired
    case other => HealthError(message(other))
  }

  private def message(t: Throwable): String =
    Option(t.getMessage).filter(_.nonEmpty).getOrElse(t.getClass.getSimpleName)
}
