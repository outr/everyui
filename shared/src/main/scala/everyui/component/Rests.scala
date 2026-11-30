package everyui.component

/** Which of what keeps things out of sight puts them to rest (`Activity`): what is written to them waits, laid out,
  * measured and drawn once as they come back, rather than at every change. Each is on by default; off, what it hides
  * is kept up to date while out of sight, as before, though it is still not `active`.
  * {{{
  *   Activity.defaults.rests @= Rests(window = false)   // a page hidden keeps drawing (a screen recorder's)
  * }}} */
case class Rests(hidden: Boolean = true, tabs: Boolean = true, screens: Boolean = true, window: Boolean = true) {
  /** Whether what `cause` hides rests. */
  def allows(cause: RestCause): Boolean = cause match {
    case RestCause.Hidden => hidden
    case RestCause.Tab => tabs
    case RestCause.Screen => screens
    case RestCause.Window => window
  }
}
