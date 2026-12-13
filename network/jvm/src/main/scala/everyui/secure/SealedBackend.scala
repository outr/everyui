package everyui.secure

import rapid.Task

import java.io.{File, IOException}
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.{Files, StandardCopyOption, StandardOpenOption}

/** The JVM's sealed records (`SealedStore`): a file a record, `<SealedStore.directory>/<store>/<id>`, holding only the
  * sealed bytes. A record is written to a temporary file beside it (its name starting with '.', which no id does),
  * synced to the disk, and renamed over the old one in one step, the directory synced after it, so a write cut short
  * leaves the old record or the new one and never part of each; a temporary file a write left behind is swept away the
  * first time the store is used. The calls are made one at a time by `SealedStore`, on a thread of rapid's that does
  * not draw. */
object SealedBackend {
  // the stores whose leftover temporary files have been swept this run
  private var swept: Set[String] = Set.empty

  def write(store: String, id: String, box: Array[Byte]): Task[Unit] = Task {
    val dir = folder(store)
    val temp = new File(dir, "." + id + "." + java.util.UUID.randomUUID().toString + ".tmp").toPath
    try {
      val channel = FileChannel.open(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
      try {
        val buffer = ByteBuffer.wrap(box)
        while (buffer.hasRemaining) channel.write(buffer)
        channel.force(true)
      } finally channel.close()
      // in the same directory a rename is atomic, replacing the old record (there is no falling back to a copy,
      // which would not be)
      Files.move(temp, new File(dir, id).toPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      syncDirectory(dir)
    } catch {
      case t: Throwable =>
        try Files.deleteIfExists(temp) catch { case _: Throwable => () }
        throw t
    }
  }

  def read(store: String, id: String): Task[Option[Array[Byte]]] = Task {
    val file = new File(folder(store), id)
    if (file.isFile) Some(Files.readAllBytes(file.toPath)) else None
  }

  def delete(store: String, id: String): Task[Unit] = Task {
    val dir = folder(store)
    if (Files.deleteIfExists(new File(dir, id).toPath)) syncDirectory(dir)
  }

  def ids(store: String): Task[List[String]] = Task {
    Option(folder(store).listFiles()).getOrElse(Array.empty[File]).toList
      .filter(_.isFile).map(_.getName).filter(SealedStore.valid)
  }

  def clear(store: String): Task[Unit] = Task {
    val dir = folder(store)
    Option(dir.listFiles()).getOrElse(Array.empty[File]).foreach(f => if (f.isFile) Files.deleteIfExists(f.toPath))
    syncDirectory(dir)
  }

  private def folder(store: String): File = {
    val root = SealedStore.directory
    if (root.isEmpty) throw new IllegalStateException("No directory for sealed records: SealedStore.directory is set " +
      "as the desktop starts (Desktop.launch, QtDesktop.launch), or by the app")
    val dir = new File(root, store)
    if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw new IOException("Cannot make " + dir)
    val path = dir.getAbsolutePath
    val first = synchronized {
      val is = !swept.contains(path)
      if (is) swept = swept + path
      is
    }
    if (first) Option(dir.listFiles()).getOrElse(Array.empty[File])
      .foreach(f => if (f.getName.startsWith(".") && f.getName.endsWith(".tmp")) f.delete())
    dir
  }

  // the rename and the removal made durable, where the system lets a directory be opened (Windows does not, and
  // there the file system's journal keeps a rename)
  private def syncDirectory(dir: File): Unit =
    try {
      val channel = FileChannel.open(dir.toPath, StandardOpenOption.READ)
      try channel.force(true) finally channel.close()
    } catch { case _: IOException => () }
}
