package everyui.chat

import everyui.font.MaterialIcon
import everyui.theme.{Icons, Theme}

/** The sizes a `WorkingView` is drawn at (`WorkingView.defaults.look`): the name's and the time's points and the gap
  * between them, the room under the header, the words' points, Show more's, the box's corner, the gap before the
  * control that cancels and its glyph, how far Show more is moved out, and the room of the transcript it is drawn in
  * (`rows`, `Transcript.defaults.look`); and for the detail under the words (`Working.detail`) its points, whether it
  * is slanted, and the room over it. `fromTokens` is EveryUI's own, the companion's values and today's under the app's
  * `Theme.shape` (a card's corner), `Theme.density`, `Theme.typeScale` and `Icons`.
  * {{{
  *   WorkingView.defaults.look @= WorkingViewLook.fromTokens.copy(detailItalic = false)   // the detail upright
  * }}} */
final case class WorkingViewLook(namePoints: Double, timePoints: Double, headerGap: Double, headerUnder: Double,
                                 points: Double, morePoints: Double, corner: Double, gap: Double, moreInset: Double,
                                 cancel: MaterialIcon, rows: TranscriptLook, detailPoints: Double = WorkingView.points,
                                 detailItalic: Boolean = true, detailGap: Double = WorkingView.detailGap)

object WorkingViewLook {
  /** EveryUI's own look under the tokens as they are, in the room every transcript has (`Transcript.defaults.look`). */
  def fromTokens: WorkingViewLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    WorkingViewLook(
      namePoints = words.size(words.small, 12.5),
      timePoints = words.size(words.caption, 11.5),
      headerGap = room.of(8.0),
      headerUnder = room.of(3.0),
      points = words.size(words.small, WorkingView.points),
      morePoints = words.size(words.small, 12.0),
      corner = shape.corner(shape.card, 10.0),
      gap = room.of(WorkingView.gap),
      moreInset = room.of(WorkingView.moreInset),
      cancel = Icons.close(),
      rows = Transcript.defaults.look(),
      detailPoints = words.size(words.small, WorkingView.points),
      detailItalic = true,
      detailGap = room.of(WorkingView.detailGap))
  }
}
