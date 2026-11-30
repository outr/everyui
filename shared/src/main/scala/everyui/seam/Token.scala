package everyui.seam

/** A design value every kind's defaults read, held app-wide (`Theme.shape`, `Theme.lighting`, `Icons.close`): one value
  * that restyles every kind at once, where a Policy on each would have the app set them all. EveryUI's own value is
  * `value`, today's look; `reset` goes back to it. A kind's own default is worked out from it (a Policy following
  * `Theme.shape().corner(8.0)`), so the app's change reaches every kind that has not been given its own. */
final class Token[T](value: T) extends Policy[T](value)
