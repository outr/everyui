package everyui.component

import everyui.theme.Theme

/** The sizes a `SectionCard` is drawn at (`SectionCard.defaults.look`): its corner, the room round its header's chevron
  * and words, how far its lights are set in, the chevron's size and gap, the title's points and the trailing controls'
  * gaps. `fromTokens` is EveryUI's own, the companion's values under the app's `Theme.shape` (a card's corner),
  * `Theme.density` and `Theme.typeScale`. */
final case class SectionCardLook(corner: Double, pad: Double, subPad: Double, lightInset: Double, chevronSize: Double,
                                 chevronGap: Double, titlePoints: Double, subPoints: Double, trailingGap: Double,
                                 trailingInset: Double, trailingPad: Double)

object SectionCardLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: SectionCardLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    SectionCardLook(
      corner = shape.corner(shape.card, SectionCard.radius),
      pad = room.of(SectionCard.pad),
      subPad = room.of(SectionCard.subPad),
      lightInset = room.of(SectionCard.lightInset),
      chevronSize = room.of(SectionCard.chevronSize),
      chevronGap = room.of(SectionCard.chevronGap),
      titlePoints = words.size(words.body, SectionCard.titlePoints),
      subPoints = words.size(words.small, SectionCard.subPoints),
      trailingGap = room.of(SectionCard.trailingGap),
      trailingInset = room.of(SectionCard.trailingInset),
      trailingPad = room.of(SectionCard.trailingPad))
  }
}
