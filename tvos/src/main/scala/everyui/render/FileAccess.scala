package everyui.render

import everyui.async.Task
import everyui.file.{DropPoint, FileDrop, FileTypes, PickedFile, SaveResult}
import everyui.tvos.{uiFileOnDrop, uiFilePick, uiFileRead, uiFileSource, uiFileUnsource, uiPictureHold, uiPictureRelease}

/** Files from the person (`everyui.file.Files`). An iPhone and an iPad open the system's pickers, which ask no leave as
  * they hand over only what is chosen: the photo library (PHPickerViewController) for pictures and videos alone, Files
  * (UIDocumentPickerViewController) for anything else. What is chosen is copied into the app's own temporary directory,
  * a photo kept as HEIC given as JPEG, as a browser there gives it, and read from it when its bytes are asked for. An
  * Apple TV's remote has no picker, so a pick there answers at once with nothing.
  *
  * What is saved is made in that directory too, then handed to the system's sheet, where the person chooses its place in
  * Files (OutgoingFile). Files dragged from another app land as picked ones do. An Apple TV has none of it. */
object FileAccess {
  def pickable(): Boolean = !Platform.tv()

  def droppable(): Boolean = !Platform.tv()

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

  /** Files dragged over the view from another app (an iPad's split screen, or an iPhone with a second finger), where they
    * are in its own coordinates, and what lands, copied as a pick's files are. Words and links dragged are no drop here. */
  def onDrop(node: RenderNode, over: Option[DropPoint] => Unit, dropped: FileDrop => Unit): Unit = if (droppable()) {
    var files: List[PickedFile] = Nil
    uiFileOnDrop(node.sg, (there: Boolean, x: Double, y: Double) => over(if (there) Some(DropPoint(x, y)) else None),
      (name: String, mime: String, size: Double, address: String) => {
        files = files :+ picked(name, mime, size, address)
      }, (x: Double, y: Double) => {
        val landed = files
        files = Nil
        if (landed.nonEmpty) dropped(FileDrop(landed, DropPoint(x, y)))
      })
  }

  /** Done with a `source` (its file is deleted, or its bytes in memory let go), or a snapshot's `preview`. A picked
    * file's `preview` is the app's copy of it, which its bytes are still read from: that goes as the app next starts. */
  def release(preview: String): Unit = {
    uiPictureRelease(preview)
    uiFileUnsource(preview)
  }

  /** `bytes` in a file of the app's own, deleted by `release` or as the app next starts: a picture, a player and a page
    * read it by its address (a page, sandboxed or not, at one of EveryUI's own scheme that no other page can guess, an
    * origin of its own, and no other file beside it). A picture's is held `inMemory` instead where that is asked, with no
    * file; nothing else is. */
  def source(bytes: Array[Byte], mime: String, inMemory: Boolean = false): String =
    if (!inMemory) uiFileSource(bytes, mime, FileTypes.extensionOf(mime))
    else if (mime.toLowerCase.startsWith("image/")) uiPictureHold(bytes, mime)
    else ""

  /** By the system's sheet, where the person chooses a place in Files, on an iPhone or an iPad. An Apple TV has neither. */
  def savable(): Boolean = !Platform.tv()

  private val nowhere: SaveResult = SaveResult.SaveFailed("Nowhere to save a file on this platform")

  def save(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    if (!savable()) done(nowhere)
    else {
      val file = new OutgoingFile(name)
      file.write(bytes).map(_ => file.hand(done)).start()
    }

  /** A download is a save here: there are no downloads apart from it. */
  def download(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    save(bytes, name, mime, done)

  /** Fetched into the app's temporary directory as it comes, then handed to the sheet: one that cannot be had opens
    * none. */
  def saveUrl(url: String, name: String, mime: String, done: SaveResult => Unit): Unit =
    if (!savable()) done(nowhere) else new OutgoingFile(name).fetch(url, done)

  /** The bytes made first, as the sheet takes a file that is there (a browser without a picker does the same): it opens
    * once they are. */
  def saveLater(name: String, mime: String, bytes: Task[Either[String, Array[Byte]]], done: SaveResult => Unit): Unit =
    if (!savable()) done(nowhere)
    else bytes.map {
      case Right(made) => save(made, name, mime, done)
      case Left(why) => done(SaveResult.SaveFailed(why))
    }.start()

  /** Each piece written to the disk as it comes, the next asked for once it is in; then the sheet. */
  def saveStream(name: String, mime: String, write: everyui.file.FileSink => Task[Either[String, Unit]],
                 done: SaveResult => Unit): Unit =
    if (!savable()) done(nowhere)
    else {
      val file = new OutgoingFile(name)
      write(file).map {
        case Right(_) => file.hand(done)
        case Left(why) => file.fail(why, done)
      }.start()
    }
}
