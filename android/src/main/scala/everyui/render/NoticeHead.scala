package everyui.render

/** The head of a group of notifications (Android's group summary; `NoticeGroups`): `own` where EveryUI posted it, with
  * no words, else a server's summary push, which goes by the tag `named` (it may stand in the place of one of
  * EveryUI's). An own one's `channel`, that channel's importance (`level`, Android's number) and its `look` (its icon,
  * colour and what a locked screen shows of it, as words to tell one from another). */
private[render] final case class NoticeHead(own: Boolean, named: String = "", channel: String = "", level: Int = 0,
                                            look: String = "")
