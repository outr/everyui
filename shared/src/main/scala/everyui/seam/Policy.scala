package everyui.seam

import reactify.{Val, Var}

/** One behaviour, timing, size or rule of a component as a value: a `Var` that follows `default` (an app-wide value,
  * `X.defaults.y`, or a Token, or something worked out from them) until it is set, and follows it again after `reset`.
  * A component's member is the instance's (`list.lighting`), its companion's the app's (`Theme.lighting`), so an app
  * changes every one at once, or one alone, and a ruling that changes a default changes one value.
  *
  * {{{
  *   class Picker extends Container { val lighting: Policy[Lighting] = own(Policy.follow(Theme.lighting)) }
  *   Theme.lighting @= Lighting.focus     // every picker, every list, every menu
  *   picker.lighting @= Lighting.keys     // this one
  *   picker.lighting.reset()              // following the app's again
  * }}}
  *
  * Owned by its component (`own`), it stops following once the component is disposed. */
class Policy[T](default: => T) extends Var[T](default) {
  /** Following its default again, after being set. */
  def reset(): Unit = set(default)
}

object Policy {
  /** An instance's value following `default`, the app's, until it is set. */
  def follow[T](default: Val[T]): Policy[T] = new Policy[T](default())
}
