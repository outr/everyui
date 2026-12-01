package everyui.file

import everyui.async.Task
import everyui.date.LocalClock

/** A file the person handed the app: chosen in the platform's picker (`Files.pick`) or dropped on a component
  * (`Files.dropTarget`). `size` is in bytes and `mime` its type ("image/png"; by its name where the platform says
  * nothing). `bytes` reads all of it, each time it is started, and completes on the thread that draws. `preview` is an
  * address an `ImageView` can show it from, for a picture where the platform has one cheaply.
  *
  * {{{
  *   Files.pick(List("image/\*", ".txt")).map(_.foreach(f => f.bytes.map(b => upload(f.name, b)).start())).start()
  * }}} */
case class PickedFile(name: String, size: Long, mime: String, bytes: Task[Array[Byte]], preview: Option[String] = None)

object PickedFile {
  /** EveryUI's own name for a picture pasted with no name of its own (`InputView.defaults.pasteName`), by when it was
    * pasted (`at`, milliseconds since the epoch) on the device's clock, to the second: "Pasted image 2026-11-30 at
    * 13.05.12.png", the extension its type's ("Pasted file …" for anything but a picture). */
  def pastedName(mime: String, at: Long): String = {
    val t = LocalClock.dateTime(at)
    val what = if (mime.startsWith("image/")) "Pasted image " else "Pasted file "
    what + t.substring(0, 10) + " at " + t.substring(11, 13) + "." + t.substring(14, 16) + "." + t.substring(17, 19) +
      "." + FileTypes.extensionOf(mime)
  }

  // the last name a paste was given, and how many in a row were given it
  private var lastPasted = ""
  private var repeats = 0

  /** `name` told apart from the paste before it where it is the same (another paste within the second): "… (2).png",
    * "… (3).png", numbered before its extension. */
  def unique(name: String): String = {
    if (name == lastPasted) repeats += 1
    else {
      lastPasted = name
      repeats = 1
    }
    if (repeats == 1) name
    else {
      val dot = name.lastIndexOf('.')
      val n = " (" + repeats.toString + ")"
      if (dot <= 0) name + n else name.substring(0, dot) + n + name.substring(dot)
    }
  }
}
