package everyui.render

import everyui.async.Task
import everyui.file.{DropPoint, FileDrop, FileTypes, HeldBytes, PickedFile, RunFiles, SaveResult, TempFiles}
import everyui.qt.{Host, Ids, Os}

import java.io.File
import java.nio.file.Files

/** Files from the person (`everyui.file.Files`): the desktop's file chooser (the portal's, which the app can close
  * itself, else Qt's own) for a pick and a save, and files dragged onto the window from a file manager. A file is read
  * or written on a thread of its own and answered on the one that draws; a picture's `preview` is the file's own
  * address. */
object FileAccess {
  def pickable(): Boolean = true

  def droppable(): Boolean = true

  /** The chooser over the window, filtered to `types` where they name extensions it knows. */
  def pick(types: List[String], multiple: Boolean, done: List[PickedFile] => Unit): Unit = {
    val extensions = FileTypes.extensions(types)
    val filters = if (extensions.isEmpty) "" else extensions.map("*." + _).mkString(", ") + "\t" + extensions.map("*." + _).mkString(" ")
    Host.dialog(if (multiple) 1 else 0, "", "", filters) { paths =>
      done(paths.map(new File(_)).filter(_.isFile).map(file))
    }
  }

  /** Files dragged over the node from a file manager; anything else dragged is not a drop here. Where they are comes
    * with each move and with the drop, in the node's own coordinates (the layer's pixels over the size the app is drawn
    * at). */
  def onDrop(node: RenderNode, over: Option[DropPoint] => Unit, dropped: FileDrop => Unit): Unit =
    Host.onNodeEvent(node.sg, Ids.Drop, (a, _, said) =>
      if (a == 2.0) {
        val lines = said.split('\n').toList
        dropped(FileDrop(lines.drop(1).filter(_.nonEmpty).map(new File(_)).filter(_.isFile).map(file), point(lines.headOption.getOrElse(""))))
      }
      else if (a == 1.0) over(Some(point(said)))
      else over(None))

  private def point(said: String): DropPoint = {
    val at = said.split(' ')
    def number(i: Int): Double = at.lift(i).flatMap(_.toDoubleOption).map(Host.unscaled).getOrElse(0.0)
    DropPoint(number(0), number(1))
  }

  /** A paste's file as the shared layer takes one (`RenderNode.onPasteFiles`): one on the disk, by its path; or a
    * picture (a bitmap on the clipboard), which everyui_qt.cpp's `offerPaste` hands over as a `data:` address, its bytes
    * and its preview held in memory, never in a file, and with no name, for the field to name (`InputView.pasteName`). */
  def picked(said: String): Option[PickedFile] =
    if (said.startsWith("data:")) everyui.image.DataAddress(said).filter(_._2.nonEmpty).map((mime, bytes) =>
      PickedFile("", bytes.length.toLong, mime, Task.pure(bytes), Some(source(bytes, mime, inMemory = true))))
    else Some(new File(said)).filter(_.isFile).map(f => if (pasteFile(f)) file(f).copy(name = "") else file(f))

  /** Whether `f` is a picture an EveryUI before 0.1.109 kept of a paste, in the temporary directory:
    * "everyui-paste-<pid>-<n>.png". None is written now. */
  def pasteFile(f: File): Boolean = f.getName.matches("everyui-paste-[0-9]+-[0-9]+\\.png")

  /** A file on the disk as the shared layer takes one. */
  def file(file: File): PickedFile = {
    val mime = FileTypes.of(file.getName)
    val bytes = Task.async[Array[Byte]] { done =>
      Platform.offThread(() => {
        val read = Files.readAllBytes(file.toPath)
        Platform.later(() => done(read))
      })
    }
    val pieces = (offset: Long, length: Int) => Task.async[Array[Byte]] { done =>
      Platform.offThread(() => {
        val read = piece(file, offset, length)
        Platform.later(() => done(read))
      })
    }
    PickedFile(file.getName, file.length(), mime, bytes,
      if (mime.startsWith("image/")) Some("file://" + file.getAbsolutePath) else None, Some(pieces))
  }

  /** The `length` bytes of `file` from `offset` on, read where they lie (a seek, the file never read through to them),
    * fewer where the file ends first, none past its end. A RandomAccessFile, which the JVM and Scala Native both have,
    * so one reader serves both editions. */
  def piece(file: File, offset: Long, length: Int): Array[Byte] = {
    val in = new java.io.RandomAccessFile(file, "r")
    try {
      val wanted = math.max(0L, math.min(length.toLong, in.length() - offset)).toInt
      val out = new Array[Byte](wanted)
      var got = 0
      if (wanted > 0) {
        in.seek(offset)
        var n = in.read(out, 0, wanted)
        while (n > 0) {
          got += n
          n = if (got < wanted) in.read(out, got, wanted - got) else -1
        }
      }
      if (got == wanted) out else java.util.Arrays.copyOf(out, got)
    }
    finally in.close()
  }

  /** Done with a picked file's `preview` (the file's own, which is kept), or a `source`, whose file is deleted, or whose
    * bytes in memory are let go, and the layer's picture of them. */
  def release(preview: String): Unit =
    if (HeldBytes.release(preview)) Pictures.forget(preview)
    else if (sources.contains(preview)) {
      sources = sources - preview
      try new File(preview.stripPrefix("file://")).delete() catch { case _: Exception => false }
      ()
    }

  /** `bytes` written to a file of the app's own (deleted by `release`, or as the app exits), which only its user can
    * read, as its address; or a picture's held `inMemory`, with no file. */
  def source(bytes: Array[Byte], mime: String, inMemory: Boolean = false): String =
    if (inMemory) HeldBytes.keep(bytes, mime) else inFile(bytes, mime)

  private def inFile(bytes: Array[Byte], mime: String): String = {
    val file = Files.createTempFile(kept.directory().toPath, "everyui-", "." + FileTypes.extensionOf(mime)).toFile
    file.deleteOnExit()
    Files.write(file.toPath, bytes)
    val address = "file://" + file.getAbsolutePath
    sources = sources + address
    address
  }

  // this run's files, in a directory of its own (a process is running where the kernel has it in /proc; where there is
  // none to look in, any may be)
  private lazy val kept: RunFiles =
    TempFiles(Os.pid(), pid => !new File("/proc/self").exists || new File("/proc/" + pid).exists)

  /** What runs that were killed left in the temporary directory deleted, off the thread that draws: as the app starts.
    * (Qt's is $TMPDIR, where pastes were kept before 0.1.109, which the JVM's is not.) */
  private[everyui] def clearLeftovers(): Unit = Platform.offThread(() => {
    kept.clear()
    sys.env.get("TMPDIR").filter(_.nonEmpty).foreach(dir => kept.clear(new File(dir)))
  })

  private var sources: Set[String] = Set.empty

  def savable(): Boolean = true

  def save(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    chooseAndWrite(name, done)(file => Files.write(file.toPath, bytes))

  /** A download is a save here: there are no downloads apart from it. */
  def download(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    save(bytes, name, mime, done)

  /** Fetched into the file chosen (`Downloads.fetchInto`); a picture held in memory saved as bytes are. */
  def saveUrl(url: String, name: String, mime: String, done: SaveResult => Unit): Unit =
    if (HeldBytes(url).nonEmpty) HeldBytes(url).foreach(held => save(held._2, name, mime, done))
    else chooseSave(name) {
      case None => done(SaveResult.Cancelled)
      case Some(file) => Downloads.fetchInto(url, file, ok => done(
        if (ok) SaveResult.Saved(Some(file.getPath)) else SaveResult.SaveFailed("Could not fetch " + everyui.log.Redact(url))))
    }

  /** The bytes made once the file is chosen, and written into it; nothing is written where they fail. */
  def saveLater(name: String, mime: String, bytes: Task[Either[String, Array[Byte]]], done: SaveResult => Unit): Unit =
    chooseSave(name) {
      case None => done(SaveResult.Cancelled)
      case Some(file) => bytes.map {
        case Left(why) => Platform.later(() => done(SaveResult.SaveFailed(why)))
        case Right(made) => written(file, done)(f => Files.write(f.toPath, made))
      }.start()
    }

  /** The file chosen, written a piece at a time as the pieces come, each off the thread that draws; what `write` answers
    * at the end keeps it, or deletes it. */
  def saveStream(name: String, mime: String, write: everyui.file.FileSink => Task[Either[String, Unit]],
                 done: SaveResult => Unit): Unit =
    chooseSave(name) {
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

  /** Where a save goes: the chooser's save, suggesting `name` (its extension offered beside any file), told to `chosen`,
    * None when the person closes it. A spec puts a file of its own here. */
  private[everyui] var chooseSave: String => (Option[File] => Unit) => Unit = name => chosen => {
    val extension = FileTypes.extension(name)
    val filters = if (extension.isEmpty) "" else "*." + extension + "\t*." + extension + "\n" +
      everyui.i18n.Words("system.allFiles") + "\t*"
    Host.dialog(2, everyui.i18n.Words.save, name, filters)(paths => chosen(paths.headOption.map(new File(_))))
  }

  private def chooseAndWrite(name: String, done: SaveResult => Unit)(write: File => Unit): Unit =
    chooseSave(name) {
      case None => done(SaveResult.Cancelled)
      case Some(file) => written(file, done)(write)
    }

  private def written(file: File, done: SaveResult => Unit)(write: File => Unit): Unit =
    Platform.offThread(() => {
      val result = try {
        write(file)
        SaveResult.Saved(Some(file.getPath))
      } catch { case t: Exception => SaveResult.SaveFailed(Option(t.getMessage).getOrElse(t.getClass.getSimpleName)) }
      Platform.later(() => done(result))
    })
}
