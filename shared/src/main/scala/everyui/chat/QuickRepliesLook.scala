package everyui.chat

import everyui.theme.Theme

/** The sizes a message's answers are drawn at (`QuickReplies.defaults.look`): a chip's words' points, how tall it is
  * at least (with a mouse, and for a thumb or across a room), its room beside and above its words, how faint it is
  * while another of its group is pressed, the gap between chips, the gap under a caption and between groups, and a
  * caption's points. `fromTokens` is EveryUI's own, the companions' values and today's under the app's
  * `Theme.typeScale`, `Theme.density` and `Theme.dim`. */
final case class QuickRepliesLook(points: Double, height: Double, tallHeight: Double, padX: Double, padY: Double,
                                  faint: Double, gap: Double, captionGap: Double, groupGap: Double,
                                  captionPoints: Double)

object QuickRepliesLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: QuickRepliesLook = {
    val room = Theme.density()
    val words = Theme.typeScale()
    val dim = Theme.dim()
    QuickRepliesLook(
      points = words.size(words.body, QuickReplyChip.points),
      height = room.of(QuickReplyChip.height),
      tallHeight = room.of(QuickReplyChip.tallHeight),
      padX = room.of(QuickReplyChip.padX),
      padY = room.of(QuickReplyChip.padY),
      faint = dim.of(dim.faint, QuickReplyChip.faint),
      gap = room.of(QuickReplies.gap),
      captionGap = room.of(QuickReplies.captionGap),
      groupGap = room.of(QuickReplies.groupGap),
      captionPoints = words.size(words.small, 12.0))
  }
}
