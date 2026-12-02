package everyui.chat

import everyui.theme.Theme

/** The room a `Transcript` lays its rows out with (`Transcript.defaults.look`): the side margins, an avatar's size and
  * the room it takes, a phone's small avatar and its gap, the room inside a bubble, the space above a group and between
  * its messages, the rails', the room kept about a field typed in and a revealed passage, and where the turn header
  * and "Jump to latest" sit (the header's height and how far in it is, the button's size and how far in), the spinner
  * over the rows while earlier ones load and its gap, and the room inside a note's pill (`MarkerView`). `fromTokens`
  * is EveryUI's own, the companions' values under the app's `Theme.density`. Where the rows start, how wide a bubble
  * may be and the rails' room follow from them (`indent`, `widest`, `gutter`). */
final case class TranscriptLook(side: Double, avatar: Double, lead: Double, smallAvatar: Double, smallGap: Double,
                                padX: Double, padY: Double, groupGap: Double, lineGap: Double, railWidth: Double,
                                railInset: Double, railGutter: Double, typingMargin: Double, revealRoom: Double,
                                headerHeight: Double, headerInset: Double, headerSide: Double, jumpSize: Double,
                                jumpMargin: Double, spinner: Double, spinnerGap: Double, markerPadX: Double,
                                markerPadY: Double) {
  /** Where everybody else's bubbles start along a row `width` wide (`Transcript.indent`), under this look. */
  def indent(width: Double): Double = if (width < Transcript.narrow) side else side + lead

  /** The widest a bubble may be in a transcript `width` wide (`Transcript.widest`), under this look. */
  def widest(width: Double): Double =
    if (width < Transcript.narrow) math.max(80.0, width - side * 2.0) else width * 0.75

  /** The room kept before the rows for the rails (`Transcript.gutter`), under this look. */
  def gutter(width: Double, rails: Boolean): Double =
    if (rails && width - railGutter >= Transcript.narrow) railGutter else 0.0
}

object TranscriptLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: TranscriptLook = {
    val room = Theme.density()
    TranscriptLook(
      side = room.of(Transcript.side),
      avatar = room.of(Transcript.avatar),
      lead = room.of(Transcript.lead),
      smallAvatar = room.of(Transcript.smallAvatar),
      smallGap = room.of(Transcript.smallGap),
      padX = room.of(Transcript.padX),
      padY = room.of(Transcript.padY),
      groupGap = room.of(Transcript.groupGap),
      lineGap = room.of(Transcript.lineGap),
      railWidth = room.of(Transcript.railWidth),
      railInset = room.of(Transcript.railInset),
      railGutter = room.of(Transcript.railGutter),
      typingMargin = room.of(Transcript.typingMargin),
      revealRoom = room.of(Transcript.revealRoom),
      headerHeight = room.of(TurnHeader.height),
      headerInset = room.of(TurnHeader.inset),
      headerSide = room.of(TurnHeader.sideInset),
      jumpSize = room.of(JumpButton.diameter),
      jumpMargin = room.of(JumpButton.margin),
      spinner = room.of(18.0),
      spinnerGap = room.of(8.0),
      markerPadX = room.of(10.0),
      markerPadY = room.of(3.0))
  }
}
