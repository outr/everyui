package everyui.render

/** What a server's answer to an update's download is taken as (`SelfUpdateRules.answered`): the whole file from its
  * start, the rest of it from where it was left off, all there already, a start over (what was kept is of no use), gone
  * to another address, another try later, or a refusal, by its status. */
private[render] enum UpdateAnswer {
  case Whole, Rest, AllThere, StartOver, Elsewhere, Later
  case Refused(status: Int)
}
