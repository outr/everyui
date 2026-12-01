package everyui.render

import everyui.Window
import everyui.app.Presence
import everyui.window.WindowFacts
import javafx.scene.Scene
import javafx.scene.layout.Pane

/** One of the app's windows on the JavaFX desktop, beside its `everyui.Window` (`Window.platform`): its scene and the
  * scene's root (the render root `everyui.ui` is made over), its stage where the launcher made one, how its root is
  * scaled to the size the app is drawn at, and what the desktop keeps of it (`WindowFacts`: its paths, its values, who
  * hears it). `Host.scene`, `Host.root` and `Platform`'s calls are the window acting's (`FxWindow.current`). */
final class FxWindow private (val window: Window, path: String) {
  var scene: Scene = null
  var root: Pane = null
  var stage: javafx.stage.Stage = null
  val facts: WindowFacts = new WindowFacts(path)
  /** Minimised is away, and restored is back (`Presence`), each told once. */
  val presence: Presence = new Presence(() => facts.away(), () => facts.resumed())
  // the root drawn at the size the app is drawn at (`Host.scaleRoot`), once it has been
  private[render] lazy val scale: javafx.scene.transform.Scale = new javafx.scene.transform.Scale(1.0, 1.0, 0.0, 0.0)
  // whether its scene's keys are heard (`Platform.onKey`)
  private[render] var keysHeard: Boolean = false
  // its place and size as it was last not maximised, which a maximised window is restored to (`Window.geometry`)
  private[everyui] var normal: Option[(Int, Int, Int, Int)] = None
}

object FxWindow {
  /** The path the first window opens at, as the launch says (`--path=`). */
  @volatile private[everyui] var startPath: String = ""

  /** `w`'s, made as it is first wanted. */
  def of(w: Window): FxWindow = {
    if (w.platform == null) w.platform = new FxWindow(w, startPath)
    w.platform.asInstanceOf[FxWindow]
  }

  /** The window acting's. */
  def current: FxWindow = of(Window.current)

  /** A window to open at `path`: its `everyui.Window` made, acting from now on. */
  private[everyui] def made(path: String): FxWindow = {
    val w = Window.make()
    val f = new FxWindow(w, path)
    w.platform = f
    f
  }

  /** The window whose scene is `scene`. */
  def of(scene: Scene): Option[FxWindow] = Window.all.map(of).find(_.scene eq scene)
}
