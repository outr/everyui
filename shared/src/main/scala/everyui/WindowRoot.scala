package everyui

import everyui.component.Container
import everyui.render.{Nodes, Platform}
import everyui.spatial.Rect
import everyui.task.TaskSupport
import everyui.theme.{ScreenFit, UiScale}
import reactify.*

/** The top of a window's components: what `ui` is while the window acts (youi's `ui`), the size of the window's screen,
  * measured again whenever that changes. The screen is measured in the app's own units, over the size it is drawn at
  * (`UiScale`): drawn larger, the app has a smaller screen to lay out in. Made by its window (`Window.root`), as that
  * window acts, so what it asks of the platform (its size, its away and back) is that window's. */
final class WindowRoot private[everyui] (override val window: Window) extends Container(Nodes.root()) with TaskSupport {
  windowRoot = true
  // the size it is drawn at (the size chosen, with the device's text size where it is followed, held to the room the
  // window leaves: `Platform.screenRoom`, never the width read back over the size it decides), and the screen over it;
  // each read as its window, whichever acts as it is measured again (a size chosen in another window)
  private val screen = new ScreenFit(UiScale.room, () => UiScale(), () => window.within(Platform.screenRoom()),
    () => window.within(Platform.screenWidth()), () => window.within(Platform.screenHeight()),
    d => window.within(Platform.setUiScale(d)), size.width, size.height)
  Platform.onResize(() => screen.measure())
  Window.started()
  window.focus.listen()
  // the window away (minimised, the page hidden, another app in front): everything in it rests, and is drawn once as it
  // is back (`Activity`), each window on its own
  Platform.onAway(() => everyui.component.Activity.hide(this, everyui.component.RestCause.Window, true))
  Platform.onResume(() => everyui.component.Activity.hide(this, everyui.component.RestCause.Window, false))
  // (and what the app does only while any window of it is in front)
  everyui.app.AppFront.opened(window)

  /** The whole window in this root's units, where it reaches past the screen the app is laid out in (`WindowRoot.box`: a
    * phone's, behind its bars and round a cutout, from its top left, above and left of this root's), measured again as
    * the insets, a rotation, a fold or the size drawn at change it, and the same under a keyboard. Asked for only
    * there. */
  private[everyui] lazy val whole: Var[Rect] = {
    val first = window.within(WindowRoot.box()).getOrElse(Rect(0.0, 0.0, size.width(), size.height()))
    val box = Var(first)
    val again = () => window.within(WindowRoot.box()).foreach(now => if (now != box()) box @= now)
    Platform.onResize(again)
    // (the size drawn at changes the units, and the size with them)
    size.width.attach(_ => again())
    size.height.attach(_ => again())
    box
  }
}

object WindowRoot {
  /** The whole window where it reaches past the screen, None where it is the screen, as everywhere but on a phone or a
    * tablet: the platform's say, or a spec's. */
  private[everyui] var box: () => Option[Rect] = () => Platform.windowBox()
}
