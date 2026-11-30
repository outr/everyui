package everyui.component

/** `component`, and all it holds, going to rest (`resting`), or waking from it, for `cause` (`Activity.resting`). */
case class RestChange(component: Component, cause: RestCause, resting: Boolean)
