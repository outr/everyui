package everyui.app

import everyui.Color
import everyui.capture.{Snapshot, SnapshotImage}
import everyui.component.{Button, Column, Container, ImageView, ScrollContainer, TextInput, TextView}
import everyui.file.{Files, PickedFile}
import everyui.image.Image
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** The app's own window as a picture, as a feedback form takes one (`demo=screenshot`): half a second in, and again at
  * each press of "Take a picture", the window is taken (`Snapshot.window()`) and shown under the buttons with its size.
  * The password holds words, which the picture has only the dots of. "Choose a picture" asks the person for one
  * (`Files.pick` of image/\*, one alone) and shows it in its place, where the platform has a picker. Sizes are logged,
  * never what is in a picture nor what a file is called:
  *
  *   [ui] screenshot: supported true on Desktop, at once 48212
  *   [ui] screenshot: taken 1280x720 36158 bytes
  *   [ui] screenshot: shown 1280x720
  *   [ui] screenshot: picked image/jpeg 2310442 bytes read 2310442
  *   [ui] screenshot: picked nothing
  *
  * The first line's number is how long `Platform.screenshot()`'s base64 is: 0 on the web, which answers only in its own
  * time, and where nothing takes one (a Roku), which says "supported false" and "none taken". */
object ScreenshotDemo {
  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val across = math.min(480.0, Platform.screenWidth() - 32.0)
    val said = TextView("", 14.0, Theme.muted())
    said.content @= (if (Platform.screenshots) "Nothing taken yet" else "No pictures on this platform")
    val password = new TextInput("Password", secure = true)
    password.value @= "never in the picture"
    // a colour a check finds in the picture
    val swatch = new Container {
      size.width @= across
      size.height @= 24.0
      backgroundColor @= Color.fromHex("#e53935")
    }
    val shown = new ImageView {
      sizedByPicture @= false
      size.width @= 0.0
      size.height @= 0.0
    }
    var address = ""

    // the picture at `source` in place of the one before it, as wide as the page has room for
    def show(source: String): Unit = {
      if (address.nonEmpty) Files.release(address)
      address = source
      Image(source).map { i =>
        note("shown " + i.width.toInt.toString + "x" + i.height.toInt.toString)
        if (i.width > 0.0) {
          shown.size.width @= across
          shown.size.height @= i.height * across / i.width
          shown.image @= i
        }
      }.startUnit()
    }
    def taken(shot: Option[SnapshotImage]): Unit =
      if (shot.isEmpty) {
        said.content @= "None taken"
        note("none taken")
      }
      else {
        val image = shot.get
        val size = image.width.toString + "x" + image.height.toString + " " + image.png.length.toString + " bytes"
        said.content @= "Taken " + size
        note("taken " + size)
        show(image.preview)
      }
    def picked(files: List[PickedFile]): Unit =
      if (files.isEmpty) {
        said.content @= "Nothing chosen"
        note("picked nothing")
      }
      else {
        val file = files.head
        said.content @= "Chosen: " + file.mime
        file.bytes.map(b => note("picked " + file.mime + " " + file.size.toString + " bytes read " + b.length.toString)).start()
        file.preview.foreach(p => show(p))
      }

    val take = new Button("Take a picture", () => Snapshot.window().map(s => taken(s)).start())
    val choose = new Button("Choose a picture", () => Files.pick(List("image/*"), multiple = false).map(f => picked(f)).start())
    val buttons = if (Files.pickable) List(take, choose) else List(take)
    val column = Column(spacing = 12.0, padding = 16.0)(
      (List(TextView("The app's own window", 22.0, Theme.text()), swatch, password) ::: buttons ::: List(said, shown))*)
    val scroll = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    scroll.content.children += column
    ui.children += scroll
    Platform.after(0.5, () => {
      note("supported " + Platform.screenshots.toString + " on " + Platform.kind.toString + ", at once " +
        Platform.screenshot().length.toString)
      Snapshot.window().map(s => taken(s)).start()
    })
    if (Platform.freezeSeconds() >= 0.0) Platform.after(3.0, () => Platform.frozen())
  }

  private def note(words: String): Unit = Platform.log("screenshot: " + words)
}
