package everyui.seam

/** One source of a part's Actions (`Actions`): `id` to find, remove or put another before it by, and the actions it
  * gives for a part's context `C`, none where they do not apply to it. EveryUI's own actions are providers too. */
final case class ActionProvider[C](id: String, actions: C => List[Action])
