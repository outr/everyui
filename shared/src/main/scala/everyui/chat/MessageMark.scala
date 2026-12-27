package everyui.chat

/** A small mark beside a message's time saying how far it has come (`ChatEntry.Message.mark`): its `stage`, drawn as a
  * clock, one check, two checks or two filled ones, and `words`, what it means whole in the app's own words ("Read,
  * 2:14 PM", "Read by Ann and Bo; delivered to Cy"): the tip on it, and what a screen reader hears with the message's
  * time. */
final case class MessageMark(stage: MessageStage, words: String)
