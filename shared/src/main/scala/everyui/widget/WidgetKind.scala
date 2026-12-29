package everyui.widget

import everyui.async.Task

/** A kind of widget the app offers: its key ("mail"), its name and description in the launcher's picker, the asset
  * shown there, the sizes it is drawn at, what its configure screen offers (several may be chosen) and what is chosen
  * before the person picks, what it draws for a request, and what its taps' actions do.
  *
  * `choices`, `content` and `action` run where the app may not be (a launcher's request in the background, with no
  * window): they fetch and describe, and never touch the screen. A draw has a deadline of a few seconds, so `content`
  * answers from what the app has kept first; the widget shows what it drew last until it answers. `privacy` offers
  * "Counts only" in the configure screen, which `content` honours by drawing counts with no subjects or names.
  *
  * `groundOpacity` is how opaque the widget's own ground is, from 0 (none: the wallpaper shows through whole) to 1
  * (the theme's surface, the default), in light and dark alike; its corners stay rounded. A translucent widget
  * usually puts its parts on cards (`WidgetGround`) so its words stay readable over a busy wallpaper.
  *
  * `settings` are each a choice of one option (a text size, how far ahead a calendar looks), offered in the
  * configure screen after the choices and kept for each placed widget; `content` and `action` are handed every one
  * of them, chosen or defaulted, in `WidgetRequest.settings`. The options of one that are the person's own data are asked
  * for as the configure screen opens, as `choices` are (`WidgetSetting.asked`, 0.1.119).
  *
  * `single` is a kind that draws from one choice (a persona, a playlist), several being the default: its configure screen
  * has one chosen in place of another, and its setup never holds more than one (0.1.116).
  *
  * `searchFrom` is how many choices the configure screen has a search field over, that many or more; below it, it has
  * none, and `Int.MaxValue` is never (0.1.141). */
case class WidgetKind(key: String,
                      name: String,
                      description: String,
                      preview: String,
                      sizes: Set[WidgetSize],
                      choices: () => Task[Vector[WidgetChoice]],
                      defaults: Vector[WidgetChoice] => Set[String],
                      content: WidgetRequest => Task[WidgetNode],
                      action: (WidgetRequest, String, Map[String, String]) => Task[Unit] = (_, _, _) => Task.unit,
                      privacy: Boolean = true,
                      groundOpacity: Double = 1.0,
                      settings: Vector[WidgetSetting] = Vector.empty,
                      single: Boolean = false,
                      searchFrom: Int = 20)
