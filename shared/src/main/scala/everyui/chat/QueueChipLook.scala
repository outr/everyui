package everyui.chat

import everyui.font.MaterialIcon
import everyui.theme.{Icons, Theme}

/** The sizes a `QueueChip` is drawn at (`QueueChip.defaults.look`): its words' points, its file count's and its line's
  * under it, its height and the room between two, how much taller its line makes it and how far up the line sits, its
  * corner, its small round buttons and their glyphs, the tight gap between them (and between the file count and its
  * clip), the room at its end, its handle (how wide, its grip glyph and how far in), the clip's size, the gap before
  * the files, where its words start and the gap after them, how faint it is while an action of its is under way, and
  * its glyphs for the files and for Remove. `fromTokens` is EveryUI's own, the companion's values and today's under the
  * app's `Theme.shape` (a chip's corner), `Theme.density`, `Theme.typeScale`, `Theme.dim` and `Icons`. */
final case class QueueChipLook(points: Double, filePoints: Double, linePoints: Double, height: Double, gap: Double,
                               lineRoom: Double, lineRise: Double, corner: Double, button: Double,
                               buttonGlyph: Double, tight: Double, endPad: Double, handle: Double, grip: Double,
                               gripLeft: Double, clip: Double, fileGap: Double, wordsAt: Double, wordsGap: Double,
                               busy: Double, files: MaterialIcon, remove: MaterialIcon)

object QueueChipLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: QueueChipLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    QueueChipLook(
      points = words.size(words.small, 13.0),
      filePoints = words.size(words.small, 12.0),
      linePoints = words.size(words.caption, 11.5),
      height = room.of(QueueChip.height),
      gap = room.of(QueueChip.gap),
      lineRoom = room.of(QueueChip.lineRoom),
      lineRise = room.of(6.0),
      corner = shape.corner(shape.chip, 8.0),
      button = room.of(26.0),
      buttonGlyph = room.of(16.0),
      tight = room.of(2.0),
      endPad = room.of(4.0),
      handle = room.of(24.0),
      grip = room.of(16.0),
      gripLeft = room.of(4.0),
      clip = room.of(14.0),
      fileGap = room.of(6.0),
      wordsAt = room.of(26.0),
      wordsGap = room.of(8.0),
      busy = Theme.dim().of(Theme.dim().disabled, 0.6),
      files = Icons.attach(),
      remove = Icons.close())
  }
}
