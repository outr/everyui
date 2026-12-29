package everyui.chat

import everyui.theme.Theme

/** The sizes a `MessageView` is drawn at (`MessageView.defaults.look`): the name's and the small words' points (when it
  * was said, the meta line, what it asks, where it goes, its actions), the header's gap, the bubble's corner and least
  * room for words, the meta line's gap and spinner, the reactions' pills (their height, room, emoji, count and gaps),
  * the gap between the places under the bubble, the room under the header, the answers' gap, what it asks (its glyph
  * and corner), and the line over the words of a directed message (its arrow, the other party's face, their gap and
  * the room they take), its mark's glyph (`MessageMark`); and the room of the transcript it is drawn in (`rows`, `Transcript.defaults.look`).
  * `fromTokens` is EveryUI's own, the companion's values and today's under the app's `Theme.shape` (a card's corner),
  * `Theme.density` and `Theme.typeScale`. */
final case class MessageViewLook(namePoints: Double, smallPoints: Double, headerGap: Double, corner: Double,
                                 least: Double, footerGap: Double, spinner: Double, gap: Double, pillHeight: Double,
                                 pillPad: Double, emojiSize: Double, emojiPoints: Double, countPoints: Double,
                                 adderGlyph: Double, noteGlyph: Double, noteCorner: Double, metaGap: Double,
                                 endGap: Double, headerUnder: Double, repliesGap: Double, faceSize: Double,
                                 arrowGlyph: Double, directionGap: Double, directionRoom: Double,
                                 rows: TranscriptLook, markGlyph: Double = 13.0, markGap: Double = 2.0)

object MessageViewLook {
  /** EveryUI's own look under the tokens as they are, in the room every transcript has (`Transcript.defaults.look`). */
  def fromTokens: MessageViewLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    MessageViewLook(
      namePoints = words.size(words.small, 12.5),
      smallPoints = words.size(words.caption, 11.5),
      headerGap = room.of(8.0),
      corner = shape.corner(shape.card, 14.0),
      least = room.of(8.0),
      footerGap = room.of(6.0),
      spinner = room.of(12.0),
      gap = room.of(4.0),
      pillHeight = room.of(MessageView.pillHeight),
      pillPad = room.of(8.0),
      emojiSize = room.of(17.0),
      emojiPoints = words.size(words.body, 14.0),
      countPoints = words.size(words.small, 12.0),
      adderGlyph = room.of(15.0),
      noteGlyph = room.of(14.0),
      noteCorner = shape.of(4.0),
      metaGap = room.of(3.0),
      endGap = room.of(2.0),
      headerUnder = room.of(3.0),
      repliesGap = room.of(MessageView.repliesGap),
      faceSize = room.of(MessageView.faceSize),
      arrowGlyph = room.of(14.0),
      directionGap = room.of(5.0),
      directionRoom = room.of(44.0),
      rows = Transcript.defaults.look(),
      markGlyph = room.of(13.0),
      markGap = room.of(2.0))
  }
}
