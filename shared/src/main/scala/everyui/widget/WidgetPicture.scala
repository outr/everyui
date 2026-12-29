package everyui.widget

import everyui.Color
import everyui.font.MaterialIcon
import everyui.i18n.Initial
import everyui.image.DataAddress
import everyui.theme.Tones

/** Where a widget's picture comes from: an icon (drawn in the words' colour), an address to fetch it from as the
  * widget is drawn, one of the app's own pictures (`assets/`), an icon white on a circle of a colour of its own
  * (0.1.108), an encoded picture (a PNG, a JPEG, a WebP) handed whole (0.1.116, made by `WidgetPicture.of`), a name's
  * letter on a colour (0.1.141), or any of them cut to a circle (0.1.116).
  *
  * A picture by address is kept on the device as it is fetched, so a widget has it offline and after a restart, and one
  * that can no longer be fetched stays as it was last (0.1.116). One handed whole is kept with the widget's tree, once
  * for each size it is drawn at: tens of kilobytes, not a photo. */
enum WidgetPicture {
  case Icon(icon: MaterialIcon)
  case Url(url: String)
  case Asset(path: String)
  case Disc(icon: MaterialIcon, colour: Color)
  /** An encoded picture's bytes, as base64: `WidgetPicture.of(bytes)`. */
  case Data(base64: String)
  /** The first character of `name`, upper case, in the middle of a square of `colour`, or of a circle in a `Round`
    * (0.1.141): somebody with no picture, as an avatar draws them. It is a character as people see one (an emoji of
    * several, a letter with its marks), and "?" for a blank name. It is white or black, whichever reads on `colour`,
    * unless `ink` says another, and the same in light and dark. */
  case Letter(name: String, colour: Color, ink: Option[Color] = None)
  /** `picture` filling a circle, cut to it from its middle. */
  case Round(picture: WidgetPicture)
}

object WidgetPicture {
  private val whole = "data:;base64,"

  /** A `Data` as an address of its own, as a picture view takes one. */
  private[everyui] def address(data: Data): String = whole + data.base64

  /** The picture whose encoded `bytes` (a PNG's, a JPEG's, a WebP's) these are. */
  def of(bytes: Array[Byte]): WidgetPicture = Data(DataAddress.of("", bytes).substring(whole.length))

  /** The bytes of a `Data`; None where it is not base64 at all. */
  def bytes(data: Data): Option[Array[Byte]] = DataAddress(address(data)).map(_._2).filter(_.nonEmpty)

  /** What a `Letter` draws. */
  def initial(letter: Letter): String = Initial.of(letter.name).getOrElse("?")

  /** The colour a `Letter` draws it in. */
  def ink(letter: Letter): Color = letter.ink.getOrElse(Tones.wordsOn(letter.colour, Widgets.light))

  /** `picture` without any `Round` around it. */
  def core(picture: WidgetPicture): WidgetPicture = picture match {
    case Round(inner) => core(inner)
    case other => other
  }

  /** The addresses `node`'s pictures are fetched from, its lists' rows' too. */
  def addresses(node: WidgetNode): Set[String] = node match {
    case WidgetNode.Picture(source, _, _) => core(source) match {
      case Url(url) => Set(url)
      case _ => Set.empty
    }
    case WidgetNode.Row(parts, _, _, _, _) => within(parts)
    case WidgetNode.Column(parts, _, _, _) => within(parts)
    case WidgetNode.Items(rows, _) => within(rows)
    case WidgetNode.Scaled(_, inner) => addresses(inner)
    case WidgetNode.Shadowed(inner) => addresses(inner)
    case WidgetNode.Animated(_, inner) => addresses(inner)
    case WidgetNode.Heightened(_, inner) => addresses(inner)
    case _ => Set.empty
  }

  private def within(parts: Vector[WidgetNode]): Set[String] = parts.flatMap(addresses).toSet
}
