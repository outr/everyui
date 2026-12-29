package everyui.widget

import everyui.Color

/** A colour in a widget, by its role in the theme (`Widgets.light` and `Widgets.dark`): drawn in the light or the dark
  * one as the device is set, and again as that changes where the platform can (Android 12 and later). `Surface` and
  * `Raised` are grounds, for a card (`WidgetGround`); the rest are for words and icons.
  *
  * A role is a pair, whatever it looks like in one of the two: `OnAccent`, white in EveryUI's light theme, is a dark navy
  * in its dark one. Words that are to stay as they are, on the wallpaper say, are given `Exact`. */
enum WidgetColour {
  // new roles go after `Exact`, and in `WidgetCodec`: a kept tree names each by its place here
  case Text, Muted, Accent, Danger, OnAccent, Surface, Raised
  /** `colour` itself, in light and dark alike (0.1.141). */
  case Exact(colour: Color)
}

object WidgetColour {
  /** The theme's roles: every one but an `Exact`. */
  def values: Array[WidgetColour] = Array(Text, Muted, Accent, Danger, OnAccent, Surface, Raised)
}
