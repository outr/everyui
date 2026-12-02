package everyui.list

import everyui.theme.Theme

/** The sizes a `RichList`'s rows are drawn at (`RichRow.defaults.look`), read once by the list and shared by its rows:
  * the companion's (`RichRow.inset` and the rest, under the same names, a block's corner as `blockCorner`), and the
  * room a row leaves round its pieces (a header's chevron and the room it takes, a glyph's side, the badge's, the
  * mark's, the gaps between the trailing pieces, the reach of a ⋮ past the row's end, the light's inset in a block, the
  * gaps in an expansion), the points of its words, and the room before a `RowLabel`'s badge. `fromTokens` is EveryUI's
  * own, under the app's `Theme.density`, `Theme.typeScale` and `Theme.shape` (a block's corner a card's). */
final case class RichRowLook(inset: Double, listInset: Double, labelPad: Double, meterThick: Double,
                             meterWordsGap: Double, meterGap: Double, subtitlePoints: Double, subtitleGap: Double,
                             subtitleLift: Double, subtitleBelow: Double, wordsPad: Double, headerHeight: Double,
                             nest: Double, headerMore: Double, shortHeight: Double, tallHeight: Double,
                             emptyHeight: Double, tallLead: Double, shortLead: Double, blockMargin: Double,
                             blockPad: Double, blockCorner: Double, blockGap: Double, blockHeader: Double,
                             captionHeight: Double, captionBelow: Double, toggleSize: Double, toggleGap: Double,
                             buttonPoints: Double, buttonLead: Double, bodyBelow: Double, liveFrom: Double,
                             liveInset: Double, gripSize: Double, gripBefore: Double, gripRoom: Double,
                             chevron: Double, chevronRoom: Double, headingGrace: Double, moreOverlap: Double,
                             glyph: Double, leadGap: Double, markSide: Double, markGap: Double, badgeSide: Double,
                             badgePad: Double, badgeGap: Double, moreReach: Double, moreSlack: Double,
                             actionInset: Double, actionGap: Double, wordsEnd: Double, lineGap: Double,
                             lightInset: Double, buttonRowGap: Double, buttonGap: Double, bodyLift: Double,
                             textGap: Double, editBefore: Double, timePoints: Double, countPoints: Double,
                             titlePoints: Double, detailPoints: Double, captionPoints: Double,
                             blockCountPoints: Double, emptyPoints: Double, meterPoints: Double,
                             headingPoints: Double)

object RichRowLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: RichRowLook = {
    val room = Theme.density()
    val words = Theme.typeScale()
    val shape = Theme.shape()
    val buttonPoints = words.size(words.small, RichRow.buttonPoints)
    RichRowLook(
      inset = room.of(RichRow.inset),
      listInset = room.of(ListRow.inset),
      labelPad = room.of(RowLabel.pad),
      meterThick = room.of(RichRow.meterThick),
      meterWordsGap = room.of(RichRow.meterWordsGap),
      meterGap = room.of(RichRow.meterGap),
      subtitlePoints = words.size(words.small, RichRow.subtitlePoints),
      subtitleGap = room.of(RichRow.subtitleGap),
      subtitleLift = room.of(RichRow.subtitleLift),
      subtitleBelow = room.of(RichRow.subtitleBelow),
      wordsPad = room.of(RichRow.wordsPad),
      headerHeight = room.of(RichRow.headerHeight),
      nest = room.of(RichRow.nest),
      headerMore = room.of(RichRow.headerMore),
      shortHeight = room.of(RichRow.shortHeight),
      tallHeight = room.of(RichRow.tallHeight),
      emptyHeight = room.of(RichRow.emptyHeight),
      tallLead = room.of(RichRow.tallLead),
      shortLead = room.of(RichRow.shortLead),
      blockMargin = room.of(RichRow.blockMargin),
      blockPad = room.of(RichRow.blockPad),
      blockCorner = shape.corner(shape.card, RichRow.blockRadius),
      blockGap = room.of(RichRow.blockGap),
      blockHeader = room.of(RichRow.blockHeader),
      captionHeight = room.of(RichRow.captionHeight),
      captionBelow = room.of(RichRow.captionBelow),
      toggleSize = room.of(RichRow.toggleSize),
      toggleGap = room.of(6.0),
      buttonPoints = buttonPoints,
      buttonLead = buttonPoints * 1.1,
      bodyBelow = room.of(RichRow.bodyBelow),
      liveFrom = room.of(RichRow.liveFrom),
      liveInset = room.of(RichRow.liveInset),
      gripSize = room.of(RichRow.gripSize),
      gripBefore = room.of(RichRow.gripBefore),
      gripRoom = room.of(RichRow.gripRoom),
      chevron = room.of(18.0),
      chevronRoom = room.of(22.0),
      headingGrace = room.of(8.0),
      moreOverlap = room.of(2.0),
      glyph = room.of(22.0),
      leadGap = room.of(10.0),
      markSide = room.of(14.0),
      markGap = room.of(4.0),
      badgeSide = room.of(18.0),
      badgePad = room.of(10.0),
      badgeGap = room.of(6.0),
      moreReach = room.of(6.0),
      moreSlack = room.of(11.0),
      actionInset = room.of(3.0),
      actionGap = room.of(6.0),
      wordsEnd = room.of(8.0),
      lineGap = room.of(2.0),
      lightInset = room.of(2.0),
      buttonRowGap = room.of(2.0),
      buttonGap = room.of(4.0),
      bodyLift = room.of(2.0),
      textGap = room.of(6.0),
      editBefore = room.of(6.0),
      timePoints = words.size(words.caption, 11.5),
      countPoints = words.size(words.caption, 11.0),
      titlePoints = words.size(words.body, 14.0),
      detailPoints = words.size(words.small, 12.5),
      captionPoints = words.size(words.caption, 11.0),
      blockCountPoints = words.size(words.caption, 10.5),
      emptyPoints = words.size(words.small, 13.0),
      meterPoints = words.size(words.caption, 11.5),
      headingPoints = words.size(words.small, 12.5))
  }
}
