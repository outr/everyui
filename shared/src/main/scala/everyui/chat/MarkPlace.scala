package everyui.chat

/** Where a message's mark (`ChatEntry.Message.mark`) stands (`Transcript.markPlace`). */
enum MarkPlace {
  /** After the message's time: in the header of a group's first message, at the bubble's foot in the rest. */
  case Beside
  /** Just under the bubble's bottom corner on the message's own side, over everything else under it, the time where it
    * was. Only a message showing a mark takes the room for one. */
  case Under
}
