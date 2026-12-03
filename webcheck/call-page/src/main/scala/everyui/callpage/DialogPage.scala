package everyui.callpage

import everyui.component.{Dialog, TextView}
import everyui.dialog.Dialogs
import everyui.render.Platform
import everyui.ui

/** `?case=dialog` on the call page, for webcheck's DialogReturnCheck: EveryUI's ask for the camera and microphone as Qt
  * puts it up (a `Dialog`, Don't allow its cancel and Allow its default), put up again a moment after each answer
  * (`dialog up <n>`, `dialog answered <n> <button>`, `dialog answered <n> dismissed` where Escape had no cancel to
  * press), and, once it has been answered three times, a `Dialogs.confirm` (`confirm up`, `confirm answered
  * <true|false>`). */
object DialogPage {
  private var shown = 0

  def run(): Unit = {
    ui.children += TextView("The page under the dialogs", 16.0)
    ask()
  }

  private def ask(): Unit = {
    shown += 1
    val n = shown
    val d = new Dialog("Use your camera and microphone?", 360.0)
    d.body.children += TextView("A call wants them.", 14.0)
    d.button("Don't allow", () => answered(n, "Don't allow"), cancel = true)
    d.button("Allow", () => answered(n, "Allow"), default = true)
    d.open()
    Platform.log("dialog up " + n)
  }

  private def answered(n: Int, button: String): Unit = {
    Platform.log("dialog answered " + n + " " + button)
    Platform.after(0.3, () => if (shown < 3) ask() else confirm())
  }

  private def confirm(): Unit = {
    Dialogs.confirm("Publish?", "Everyone sees it.", "Publish").map(yes => Platform.log("confirm answered " + yes)).start()
    Platform.log("confirm up")
  }
}
