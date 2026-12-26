package everyui.file

import everyui.async.Task
import everyui.date.LocalClock

/** A file the person handed the app: chosen in the platform's picker (`Files.pick`) or dropped on a component
  * (`Files.dropTarget`). `size` is in bytes and `mime` its type ("image/png"; by its name where the platform says
  * nothing). `bytes` reads all of it, each time it is started, and completes on the thread that draws. `preview` is an
  * address an `ImageView` can show it from, for a picture where the platform has one cheaply.
  *
  * `read(offset, length)` reads a piece of it, for a file too big to hold whole (an upload of gigabytes sent in pieces):
  * the platform's own reader where it has one (`pieces`: the web's Blob slice, the desktop's and Qt's positioned read,
  * Android's document descriptor, an iPhone's copy of it), else `bytes` read whole and the piece taken from it (a
  * paste's picture, already held).
  *
  * {{{
  *   Files.pick(List("image/\*", ".txt")).map(_.foreach(f => f.bytes.map(b => upload(f.name, b)).start())).start()
  *   def send(f: PickedFile, at: Long): Unit = f.read(at, 32 * 1024 * 1024).map { piece =>
  *     if (piece.nonEmpty) upload(f.name, at, piece).map(_ => send(f, at + piece.length)).start()
  *   }.start()
  * }}} */
case class PickedFile(name: String, size: Long, mime: String, bytes: Task[Array[Byte]], preview: Option[String] = None,
                      pieces: Option[(Long, Int) => Task[Array[Byte]]] = None) {
  /** The `length` bytes from `offset` on, fewer only where the file ends first, and none where `offset` is at or past
    * its end (`size`, where the platform said it). Each read starts anew, so pieces may be read in any order; like
    * `bytes`, it completes on the thread that draws. */
  def read(offset: Long, length: Int): Task[Array[Byte]] =
    if (length <= 0 || offset < 0L || (size > 0L && offset >= size)) Task.pure(new Array[Byte](0))
    else pieces match {
      case Some(reader) => reader(offset, length)
      case None => bytes.map(all => PickedFile.piece(all, offset, length))
    }

  /** The file without where it was taken (`PhotoPlace.blank`), to send in its place: its `bytes`, `read` and `size` are
    * those of the blanked copy, or, where it says no place, of the bytes that were looked through. None where that
    * cannot be told (not a picture or a video of a type read there, or a damaged one): such a file may say where it was
    * taken, so ask, or do not send it. The whole file is read, and held in memory as long as this one is, so it is for a
    * photo or a short video rather than gigabytes.
    *
    * `preview` is still the address of the file as it was picked. It is good for showing the person their own picture;
    * what is read from it, copied from it or sent by it still says the place. Released once, it is gone for both.
    * (0.1.123)
    *
    * {{{
    *   photo.withoutPlace.map {
    *     case Some(clean) => clean.bytes.map(b => upload(clean.name, clean.mime, b)).start()
    *     case None => Toast.show("This photo may say where it was taken")
    *   }.start()
    * }}} */
  def withoutPlace: Task[Option[PickedFile]] =
    if (size > PickedFile.Holdable) Task.pure[Option[PickedFile]](None)
    else bytes.flatMap(all => Task.off[Option[PickedFile]](PhotoPlace.blank(all) match {
      case PlaceResult.NoPlace => Some(holding(all))
      case PlaceResult.PlaceRemoved(clean) => Some(holding(clean))
      case PlaceResult.PlaceUnread(_) => None
    }))

  // this file, its bytes these
  private def holding(all: Array[Byte]): PickedFile =
    PickedFile(name, all.length.toLong, mime, Task.pure(all), preview)
}

object PickedFile {
  // the longest file one array of bytes is sure to hold
  private val Holdable: Long = 2000000000L

  /** The `length` bytes of `all` from `offset` on, fewer where `all` ends first, none past its end. */
  def piece(all: Array[Byte], offset: Long, length: Int): Array[Byte] =
    if (offset >= all.length.toLong || length <= 0) new Array[Byte](0)
    else {
      val from = offset.toInt
      all.slice(from, math.min(all.length.toLong, offset + length.toLong).toInt)
    }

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
