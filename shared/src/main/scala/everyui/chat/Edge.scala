package everyui.chat

/** The edge of a transcript's row a message is laid out from (`Placing.edge`): the start edge (the left, the right in a
  * right-to-left language), where everybody's messages are in rows and everybody else's in bubbles, or the end edge,
  * where the person's own sit in bubbles (`ConversationLook.ownAtEnd`). */
enum Edge {
  case Start, End
}
