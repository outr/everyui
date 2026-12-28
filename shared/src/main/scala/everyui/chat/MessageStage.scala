package everyui.chat

/** How far a message somebody sent has come (`MessageMark`): on its way, sent, delivered, read. */
enum MessageStage {
  /** On its way: a clock. */
  case Sending
  /** Sent: a check. */
  case Sent
  /** On the other's device: a check in a circle. */
  case Delivered
  /** Read: a check in a filled circle, in the accent. */
  case Read
}
