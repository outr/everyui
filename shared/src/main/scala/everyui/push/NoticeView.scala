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
  * Pictures are bundled icons (`WidgetPicture.Icon`, or `Disc`, white on a circle of its own colour) or a name's letter
  * (`WidgetPicture.Letter`): one by address is left out. A scrolling list (`Items`) is its first rows. The notice's title and body are still what a watch, a
  * screen reader's announcement and every other platform say, and what shows where Android will not draw the view, so
  * they say the whole of it by themselves.
  *
  * Its parts may move as it is drawn (`WidgetNode.Animated`, 0.1.111): it is drawn anew each time the notice is shown again
  * by its tag, so what moved moves again unless that drawing leaves the `Animated` out. `effect` names a picture that
  * plays once over the opened view (0.1.111): an animated vector among the app's Android resources, declared in its build
  * (sbt-everyui's `everyuiNoticeEffects`), drawn at its own size from the top left and cut off at the view's edges. It
  * takes no room. Neither plays where the person has turned animations off, and where an effect cannot be drawn the view
  * shows without it.
  *
  * `effectOnRows` says that the effect was drawn for the rows of `expanded` (its lines along their dividers, a burst from
  * one's icon), each given its height by `WidgetNode.Heightened`: it is then left out where they are not where it was
  * drawn for, one of those parts being higher than its least height (larger text) or some of `expanded` not shown (one of
  * `smaller`, or its last parts left out). Without it the effect always plays. */
case class NoticeView(collapsed: WidgetNode, expanded: WidgetNode, smaller: Vector[WidgetNode] = Vector.empty,
                      effect: Option[String] = None, effectOnRows: Boolean = false)
