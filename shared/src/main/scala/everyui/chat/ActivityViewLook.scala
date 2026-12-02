package everyui.chat

import everyui.font.MaterialIcon
import everyui.kit.BusyRing
import everyui.theme.{Icons, Theme}

/** The sizes an `ActivityView` is drawn at (`ActivityView.defaults.look`): the summary's and the aside's points, the
  * aside's gaps, the status mark and its spinner, the chevron and its glyphs (open and closed), the gap along the line,
  * the card's corner and room above and below, the gap over the body and about the card, a lead's (the avatar, the
  * room it and its ring take, an icon, the status badge and how far in its parts sit), the points of the
  * words under a line (a reasoning's, `ThinkingView`, drawn as a tool call is), and the room of the transcript it is
  * drawn in (`rows`, `Transcript.defaults.look`). `fromTokens` is EveryUI's own, the companion's values and
  * today's under the app's `Theme.shape` (a card's corner), `Theme.density`, `Theme.typeScale` and `Icons`. */
final case class ActivityViewLook(summaryPoints: Double, asidePoints: Double, asideGap: Double, asideUnder: Double,
                                  mark: Double, spinner: Double, chevron: Double, gap: Double, corner: Double,
                                  padY: Double, bodyGap: Double, rowGap: Double, face: Double, room: Double,
                                  icon: Double, badge: Double, badgeInset: Double, wordsPoints: Double,
                                  expand: MaterialIcon, collapse: MaterialIcon, rows: TranscriptLook)

object ActivityViewLook {
  /** EveryUI's own look under the tokens as they are, in the room every transcript has (`Transcript.defaults.look`). */
  def fromTokens: ActivityViewLook = {
    val shape = Theme.shape()
    val space = Theme.density()
    val words = Theme.typeScale()
    val face = space.of(ActivityView.face)
    ActivityViewLook(
      summaryPoints = words.size(words.small, 13.0),
      asidePoints = words.size(words.caption, ActivityView.asideSize),
      asideGap = space.of(ActivityView.asideGap),
      asideUnder = space.of(ActivityView.asideUnder),
      mark = space.of(16.0),
      spinner = space.of(14.0),
      chevron = space.of(18.0),
      gap = space.of(8.0),
      corner = shape.corner(shape.card, 10.0),
      padY = space.of(6.0),
      bodyGap = space.of(2.0),
      rowGap = space.of(2.0),
      face = face,
      // (the avatar and its ring, as `ActivityView.room` is)
      room = face + BusyRing.outset(face) * 2.0,
      icon = space.of(ActivityView.icon),
      badge = space.of(ActivityView.badge),
      badgeInset = space.of(2.0),
      wordsPoints = words.size(words.small, 12.5),
      expand = Icons.expand(),
      collapse = Icons.collapse(),
      rows = Transcript.defaults.look())
  }
}
