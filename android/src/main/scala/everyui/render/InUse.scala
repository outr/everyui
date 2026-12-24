package everyui.render

/** Whether the app is in use, as an update that would end it asks (`SelfUpdateAccess`): seen by somebody, busy with
  * something though nobody sees it, or neither. */
private[render] enum InUse {
  case Seen, Busy, Free
}
