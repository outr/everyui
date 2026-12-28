package everyui.monaco

/** The parts of the editor's margin, from its left edge to the text: where glyphs are (`glyphMargin` on), the line
  * numbers, and the strip after them for line decorations (a changed line's bar). */
enum MonacoGutterPart {
  case GlyphMargin, LineNumbers, LineDecorations
}

object MonacoGutterPart {
  private[monaco] def fromWire(part: String): MonacoGutterPart = part match {
    case "glyph" => GlyphMargin
    case "numbers" => LineNumbers
    case _ => LineDecorations
  }
}
