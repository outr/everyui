package everyui.chat

/** Where one kind of row sits in a transcript's row under a conversation's look (`ConversationLook.rows`), each kind
  * keeping its own drawing: where it starts along the row (`start`, handed the row's width: where its view puts the
  * start of what it draws, at its own `TranscriptLook.indent`, moved there; None as its view has it), the room added
  * over it and under it (`above`, `below`; less than none takes room away, the row never shorter than nothing), and
  * the width it is laid out in (`width`, handed the row's; None all of it). `faceInLine` draws somebody at work as on a
  * phone whatever the width: their face small at the start of their name's line, and what they are doing under it, all
  * from the side margin (the other kinds have no face). `asIs` changes nothing, and costs nothing.
  * {{{
  *   RowPlace(start = Some(_ => Transcript.side), above = -4.0)   // at the side margin, a little closer above
  * }}} */
final case class RowPlace(start: Option[Double => Double] = None, above: Double = 0.0, below: Double = 0.0,
                          width: Option[Double => Double] = None, faceInLine: Boolean = false) {
  /** Whether it moves nothing: the row as its view has it. */
  def still: Boolean = (this eq RowPlace.asIs) ||
    (start.isEmpty && above == 0.0 && below == 0.0 && width.isEmpty && !faceInLine)
}

object RowPlace {
  /** The row as its view has it. */
  val asIs: RowPlace = RowPlace()

  /** At the side margin (`TranscriptLook.side`) rather than past the avatars' room, with the room over and under it
    * changed by `above` and `below`: a tool call or a card in a look without faces. */
  def atSide(above: Double = 0.0, below: Double = 0.0): RowPlace =
    RowPlace(start = Some(_ => Transcript.defaults.look().side), above = above, below = below)
}
