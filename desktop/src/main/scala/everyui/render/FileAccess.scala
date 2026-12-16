package everyui.render

import everyui.async.Task
import everyui.file.{DropPoint, FileDrop, FileTypes, PickedFile, SaveResult}
import javafx.scene.input.{DragEvent, TransferMode}
import javafx.stage.FileChooser

import scala.jdk.CollectionConverters.*

/** Files from the person (`everyui.file.Files`): JavaFX's file dialog for a pick, and files dragged onto the window
  * from the system's file manager, and its save dialog for a save. A file is read or written on a thread of its own and
  * answered on the one that draws; a picture's `preview` is the file's own address. */
object FileAccess {
  def pickable(): Boolean = true

  def droppable(): Boolean = true

  /** The system's open dialog over the window, filtered to `types` where they name extensions it knows. */
  def pick(types: List[String], multiple: Boolean, done: List[PickedFile] => Unit): Unit = {
    val chooser = new FileChooser()
    val extensions = FileTypes.extensions(types)
    if (extensions.nonEmpty) chooser.getExtensionFilters.add(
      new FileChooser.ExtensionFilter(extensions.map("*." + _).mkString(", "), extensions.map("*." + _).asJava))
    val window = if (Host.scene == null) null else Host.scene.getWindow
    val chosen =
      if (multiple) Option(chooser.showOpenMultipleDialog(window)).map(_.asScala.toList).getOrElse(Nil)
      else Option(chooser.showOpenDialog(window)).toList
    done(chosen.filter(_.isFile).map(picked))
  }

  /** Files dragged over the node from outside the window; anything else dragged is not a drop here. Where they are is
    * the event's place in the node (JavaFX gives each handler its own node's coordinates, the root's scale undone). */
  def onDrop(node: RenderNode, over: Option[DropPoint] => Unit, dropped: FileDrop => Unit): Unit = {
    val fx = node.fx
    fx.addEventHandler(DragEvent.DRAG_OVER, (e: DragEvent) => if (e.getDragboard.hasFiles) {
      e.acceptTransferModes(TransferMode.COPY)
      e.consume()
      over(Some(DropPoint(e.getX, e.getY)))
    })
    fx.addEventHandler(DragEvent.DRAG_ENTERED, (e: DragEvent) => if (e.getDragboard.hasFiles) over(Some(DropPoint(e.getX, e.getY))))
    fx.addEventHandler(DragEvent.DRAG_EXITED, (e: DragEvent) => if (e.getDragboard.hasFiles) over(None))
    fx.addEventHandler(DragEvent.DRAG_DROPPED, (e: DragEvent) => if (e.getDragboard.hasFiles) {
      val files = e.getDragboard.getFiles.asScala.toList.filter(_.isFile)
      e.setDropCompleted(true)
      e.consume()
      over(None)
      dropped(FileDrop(files.map(picked), DropPoint(e.getX, e.getY)))
    })
  }

  /** A file on the disk as the shared layer takes one. */
  def picked(file: java.io.File): PickedFile = {
    val probed = try Option(java.nio.file.Files.probeContentType(file.toPath)) catch { case _: Exception => None }
    val mime = probed.getOrElse(FileTypes.of(file.getName))
    val bytes = Task.async[Array[Byte]] { done =>
      Platform.offThread(() => {
        val read = java.nio.file.Files.readAllBytes(file.toPath)
        Platform.later(() => done(read))
      })
    }
    val pieces = (offset: Long, length: Int) => Task.async[Array[Byte]] { done =>
      Platform.offThread(() => {
        val read = piece(file.toPath, offset, length)
        Platform.later(() => done(read))
      })
    }
    PickedFile(file.getName, file.length(), mime, bytes,
      if (mime.startsWith("image/")) Some(file.toPath.toUri.toString) else None, Some(pieces))
  }

  /** The `length` bytes of the file at `path` from `offset` on, read where they lie (a positioned read, the file never
    * read through to them), fewer where the file ends first, none past its end. */
  def piece(path: java.nio.file.Path, offset: Long, length: Int): Array[Byte] = {
    val channel = java.nio.channels.FileChannel.open(path, java.nio.file.StandardOpenOption.READ)
    try {
      val wanted = math.max(0L, math.min(length.toLong, channel.size() - offset)).toInt
      val out = new Array[Byte](wanted)
      val buffer = java.nio.ByteBuffer.wrap(out)
      var more = wanted > 0
      while (more && buffer.hasRemaining) {
        if (channel.read(buffer, offset + buffer.position().toLong) < 0) more = false
      }
      if (buffer.position() == wanted) out else java.util.Arrays.copyOf(out, buffer.position())
    }
    finally channel.close()
  }

  /** Done with a picked file's `preview` (the file's own, which is kept), or a `source`, whose file is deleted and whose
    * picture, where one was drawn from it, leaves the cache of pictures. */
  def release(preview: String): Unit = if (sources.contains(preview)) {
    sources = sources - preview
    Host.forgetImage(preview)
    try new java.io.File(new java.net.URI(preview)).delete() catch { case _: Exception => false }
    ()
  }

  /** `bytes` written to a file of the app's own (deleted by `release`, or as the app exits), as its address. */
  def source(bytes: Array[Byte], mime: String): String = {
    val file = java.io.File.createTempFile("everyui-", "." + FileTypes.extensionOf(mime), sourceDir)
    file.deleteOnExit()
    java.nio.file.Files.write(file.toPath, bytes)
    val address = file.toURI.toString
    sources = sources + address
    address
  }

  private lazy val sourceDir: java.io.File = {
    val dir = java.nio.file.Files.createTempDirectory("everyui-sources").toFile
    dir.deleteOnExit()
    dir
  }
  private var sources: Set[String] = Set.empty

  def savable(): Boolean = true

  def save(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    chooseAndWrite(name, done)(file => java.nio.file.Files.write(file.toPath, bytes))

  /** A download is a save here: there are no downloads apart from it. */
  def download(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    save(bytes, name, mime, done)

  /** Fetched straight into the file chosen, as it arrives. */
  def saveUrl(url: String, name: String, mime: String, done: SaveResult => Unit): Unit =
    chooseAndWrite(name, done) { file =>
      val connection = new java.net.URI(url).toURL.openConnection()
      val in = connection.getInputStream
      try java.nio.file.Files.copy(in, file.toPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      finally in.close()
    }

  /** The bytes made once the file is chosen, and written into it; nothing is written where they fail. */
  def saveLater(name: String, mime: String, bytes: Task[Either[String, Array[Byte]]], done: SaveResult => Unit): Unit =
    chooseSave(name) match {
      case None => done(SaveResult.Cancelled)
      case Some(file) => bytes.map {
        case Left(why) => Platform.later(() => done(SaveResult.SaveFailed(why)))
        case Right(made) => written(file, done)(f => java.nio.file.Files.write(f.toPath, made))
      }.start()
    }

  /** The file chosen, written a piece at a time as the pieces come, each off the thread that draws; what `write` answers
    * at the end keeps it, or deletes it. */
  def saveStream(name: String, mime: String, write: everyui.file.FileSink => Task[Either[String, Unit]],
                 done: SaveResult => Unit): Unit =
    chooseSave(name) match {
      case None => done(SaveResult.Cancelled)
      case Some(file) =>
        var broken: Option[String] = None
        val out = try Right(new java.io.BufferedOutputStream(new java.io.FileOutputStream(file), 1 << 16))
          catch { case t: Exception => Left(Option(t.getMessage).getOrElse(t.getClass.getSimpleName)) }
        out match {
          case Left(why) => done(SaveResult.SaveFailed(why))
          case Right(stream) =>
            val sink = new everyui.file.FileSink {
              def write(bytes: Array[Byte]): Task[Boolean] = Task.async[Boolean](told => Platform.offThread(() => {
                val ok = broken.isEmpty && (try {
                  stream.write(bytes)
                  true
                } catch {
                  case t: Exception =>
                    broken = Some(Option(t.getMessage).getOrElse(t.getClass.getSimpleName))
                    false
                })
                Platform.later(() => told(ok))
              }))
            }
            write(sink).map { answer =>
              Platform.offThread(() => {
                try stream.close() catch { case t: Exception => if (broken.isEmpty) broken = Some(String.valueOf(t.getMessage)) }
                val result = (answer, broken) match {
                  case (Right(_), None) => SaveResult.Saved(Some(file.getPath))
                  case (Left(why), _) =>
                    file.delete()
                    SaveResult.SaveFailed(why)
                  case (_, Some(why)) =>
                    file.delete()
                    SaveResult.SaveFailed(why)
                }
                Platform.later(() => done(result))
              })
            }.start()
        }
    }

  /** Where a save goes: the system's save dialog over the window, suggesting `name` (with its extension offered beside
    * any file), or None when the person closes it. A spec puts a file of its own here. */
  private[everyui] var chooseSave: String => Option[java.io.File] = name => {
    val chooser = new FileChooser()
    chooser.setInitialFileName(name)
    val extension = FileTypes.extension(name)
    if (extension.nonEmpty) chooser.getExtensionFilters.addAll(
      new FileChooser.ExtensionFilter("*." + extension, "*." + extension),
      new FileChooser.ExtensionFilter(everyui.i18n.Words("system.allFiles"), "*"))
    Option(chooser.showSaveDialog(if (Host.scene == null) null else Host.scene.getWindow))
  }

  /** `write` into the file chosen for `name`, off the thread that draws. */
  private def chooseAndWrite(name: String, done: SaveResult => Unit)(write: java.io.File => Unit): Unit =
    chooseSave(name) match {
      case None => done(SaveResult.Cancelled)
      case Some(file) => written(file, done)(write)
    }

  private def written(file: java.io.File, done: SaveResult => Unit)(write: java.io.File => Unit): Unit =
    Platform.offThread(() => {
      val result = try {
        write(file)
        SaveResult.Saved(Some(file.getPath))
      } catch { case t: Exception => SaveResult.SaveFailed(Option(t.getMessage).getOrElse(t.getClass.getSimpleName)) }
      Platform.later(() => done(result))
    })
}
