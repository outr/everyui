package everyui.monaco

/** A drawing of the app's own for the glyph margin (`MonacoDecoration.mark`): `path` is an SVG path's `d` in a box of
  * `box` by `box`, filled with `colour`, any CSS colour. It `spins` for something under way, standing still where the
  * person asks for less motion. `name` is which drawing it is: another drawing, or another colour, has another name, as
  * one given again under a name changes every glyph of that name. */
case class MonacoGlyph(name: String, path: String, colour: String, box: Double = 24.0, spins: Boolean = false) {
  /** The class its decorations are given: letters and digits as they are, the rest by their numbers. */
  private[monaco] def className: String = MonacoGlyph.classPrefix + name.flatMap { c =>
    if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) c.toString else "_" + c.toInt.toString + "_"
  }

  /** Its style: the drawing as a mask over its colour, which an SVG in an address cannot be told from outside. */
  private[monaco] def css: String = {
    val side = Wire.text(fabric.num(box))
    val svg = s"<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 $side $side'><path d='$path'/></svg>"
    val mask = "url(\"data:image/svg+xml," + MonacoGlyph.escaped(svg) + "\") center / contain no-repeat"
    val turning = if (spins) " animation: everyui-monaco-turn 1s linear infinite;" else ""
    s".$className::before { background: ${colour.filterNot(c => c == ';' || c == '{' || c == '}')}; " +
      s"-webkit-mask: $mask; mask: $mask;$turning }"
  }
}

object MonacoGlyph {
  private[monaco] val classPrefix: String = "everyui-monaco-glyph-"

  // what a quoted address in a stylesheet cannot hold as it is, escaped; UTF-8 for the rest
  private def escaped(text: String): String = text.getBytes("UTF-8").iterator.map { b =>
    val c = b & 0xff
    val plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || "-_.~/:=' ,".indexOf(c) >= 0
    if (plain) c.toChar.toString else "%" + "0123456789ABCDEF".charAt(c >> 4) + "0123456789ABCDEF".charAt(c & 15)
  }.mkString
}
