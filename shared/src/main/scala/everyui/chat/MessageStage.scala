package everyui.chat

/** How far a message somebody sent has come (`MessageMark`): on its way, sent, delivered, read. */
enum MessageStage {
  /** On its way: a clock. */
  case Sending
  /** Sent: one check. */
  case Sent
  /** On the other's device: two checks. */
  case Delivered
  /** Read: two checks, filled, in the accent. */
  case Read
}
