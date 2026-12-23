package everyui.push

import everyui.widget.WidgetNode

/** A notification's own look (`Notice.view`), drawn from a widget's parts (`WidgetNode`): `collapsed` while it is
  * closed, `expanded` once the person opens it. Each part's `tap` is a press of its own: `WidgetTap.Open` opens the
  * app at its path, `WidgetTap.Action` runs `BackgroundApp.onNoticeAction` with the notice's tag, the app left closed;
  * either leaves the notification where it is, and a press anywhere else is the notice's (`Notice.tap`).
  *
  * Android draws it inside its own frame (the app's icon and name, the time), on its own ground, and gives it little
  * room: 48 dp closed, and as little as 252 dp open, which is five pressed rows of 48. So `smaller` are lesser
  * versions of `expanded` (fewer lines a section, "and 3 more" in the last row), tried in order where it does not fit;
  * where none does, the last of them loses its last parts, whole, until it does (`NoticeFit`: each is measured as the
  * notice is posted, at the phone's width and the person's text size).
  *
  * Pictures are bundled icons (`WidgetPicture.Icon`, or `Disc`, white on a circle of its own colour): one by address
  * is left out. A scrolling list (`Items`) is its first rows. The notice's title and body are still what a watch, a
  * screen reader's announcement and every other platform say, and what shows where Android will not draw the view, so
  * they say the whole of it by themselves. */
case class NoticeView(collapsed: WidgetNode, expanded: WidgetNode, smaller: Vector[WidgetNode] = Vector.empty)
