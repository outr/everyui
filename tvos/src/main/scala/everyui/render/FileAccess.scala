package everyui.render

import everyui.async.Task
import everyui.file.{FileTypes, PickedFile, SaveResult}
import everyui.tvos.{uiFilePick, uiFileRead, uiPictureHold, uiPictureRelease}

/** Files from the person (`everyui.file.Files`). An iPhone and an iPad open the system's pickers, which ask no leave as
  * they hand over only what is chosen: the photo library (PHPickerViewController) for pictures and videos alone, Files
  * (UIDocumentPickerViewController) for anything else. What is chosen is copied into the app's own temporary directory,
  * a photo kept as HEIC given as JPEG, as a browser there gives it, and read from it when its bytes are asked for. An
  * Apple TV's remote has no picker, so a pick there answers at once with nothing.
  *
  * Nothing is dragged onto the app here, and there is nowhere for the person to save a file to, so no drop ever comes
  * and a save fails at once. */
object FileAccess {
  def pickable(): Boolean = !Platform.tv()

  def droppable(): Boolean = false

  def pick(types: List[String], multiple: Boolean, done: List[PickedFile] => Unit): Unit =
    if (!pickable()) done(Nil)
    else {
      var files: List[PickedFile] = Nil
      uiFilePick(types.map(t => t.trim.toLowerCase).mkString("\n"), multiple,
        (name: String, mime: String, size: Double, address: String) => {
          files = files :+ picked(name, mime, size, address)
        }, () => done(files))
    }

  /** A file chosen, as the shared layer takes one: read, whole or a piece, off the main queue from the app's copy. */
  private def picked(name: String, mime: String, size: Double, address: String): PickedFile = {
    val kind = if (mime.isEmpty) FileTypes.of(name) else mime
    val bytes = Task.async[Array[Byte]](done => uiFileRead(address, 0.0, -1, done))
    val pieces = (offset: Long, length: Int) =>
      Task.async[Array[Byte]](done => uiFileRead(address, offset.toDouble, length, done))
    PickedFile(name, size.toLong, kind, bytes, if (kind.startsWith("image/")) Some(address) else None, Some(pieces))
  }

  def onDrop(node: RenderNode, over: Option[everyui.file.DropPoint] => Unit, dropped: everyui.file.FileDrop => Unit): Unit = ()

  /** Done with a picture held in memory (`source`, a snapshot's `preview`). A picked file's `preview` is the app's copy
    * of it, which its bytes are still read from: that goes as the app next starts. */
  def release(preview: String): Unit = uiPictureRelease(preview)

  /** A picture's bytes held in memory where that is asked, at an address an image view shows; nothing else is shown from
    * bytes here. */
  def source(bytes: Array[Byte], mime: String, inMemory: Boolean = false): String =
    if (inMemory && mime.toLowerCase.startsWith("image/")) uiPictureHold(bytes, mime) else ""

  def savable(): Boolean = false

  def save(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    done(SaveResult.SaveFailed("Nowhere to save a file on this platform"))

  /** A download is a save here: there are no downloads apart from it. */
  def download(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    save(bytes, name, mime, done)

  def saveUrl(url: String, name: String, mime: String, done: SaveResult => Unit): Unit =
    done(SaveResult.SaveFailed("Nowhere to save a file on this platform"))

  /** The bytes are never made: there is nowhere for them to go. */
  def saveLater(name: String, mime: String, bytes: Task[Either[String, Array[Byte]]], done: SaveResult => Unit): Unit =
    done(SaveResult.SaveFailed("Nowhere to save a file on this platform"))

  def saveStream(name: String, mime: String, write: everyui.file.FileSink => Task[Either[String, Unit]],
                 done: SaveResult => Unit): Unit =
    done(SaveResult.SaveFailed("Nowhere to save a file on this platform"))
}
