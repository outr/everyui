package everyui.widget

import everyui.Color
import everyui.font.MaterialIcon

/** Where a widget's picture comes from: an icon (drawn in the words' colour), an address to fetch it from as the
  * widget is drawn, one of the app's own pictures (`assets/`), or an icon white on a circle of a colour of its own
  * (0.1.108). */
enum WidgetPicture {
  case Icon(icon: MaterialIcon)
  case Url(url: String)
  case Asset(path: String)
  case Disc(icon: MaterialIcon, colour: Color)
}
