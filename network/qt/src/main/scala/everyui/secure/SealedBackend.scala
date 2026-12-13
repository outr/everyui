package everyui.secure

import rapid.Task

import java.io.{File, FileInputStream, FileOutputStream, IOException}

import scala.scalanative.posix.{fcntl, unistd}
import scala.scalanative.unsafe.{Zone, toCString}

/** Qt's sealed records on Scala Native (`SealedStore`; Qt on the JVM has the JVM's): a file a record,
  * `<SealedStore.directory>/<store>/<id>`, holding only the sealed bytes, under the app's own directory in
  * XDG_DATA_HOME (`~/.local/share/<app>/sealed`) unless the app named another. A record is written to a temporary file
  * beside it (its name starting with '.', which no id does), synced to the disk (`FileDescriptor.sync`, an fsync), and
  * renamed over the old one in one step (`File.renameTo`, a rename), the directory synced after it, so a write cut
  * short leaves the old record or the new one and never part of each; a temporary file a write left behind is swept
  * away the first time the store is used. */
object SealedBackend {
  // the stores whose leftover temporary files have been swept this run
  private var swept: Set[String] = Set.empty

  def write(store: String, id: String, box: Array[Byte]): Task[Unit] = Task {
    val dir = folder(store)
    val temp = new File(dir, "." + id + "." + java.util.UUID.randomUUID().toString + ".tmp")
    try {
      val out = new FileOutputStream(temp)
      try {
        out.write(box)
        out.flush()
        out.getFD.sync()
      } finally out.close()
      // in the same directory a rename is atomic, replacing the old record
      if (!temp.renameTo(new File(dir, id))) throw new IOException("Cannot put a sealed record in place: " + id)
      syncDirectory(dir)
    } catch {
      case t: Throwable =>
        temp.delete()
        throw t
    }
  }

  def read(store: String, id: String): Task[Option[Array[Byte]]] = Task {
    val file = new File(folder(store), id)
    if (!file.isFile) None
    else {
      val in = new FileInputStream(file)
      try {
        val out = new java.io.ByteArrayOutputStream(math.max(16, file.length().toInt))
        val buffer = new Array[Byte](65536)
        var n = in.read(buffer)
        while (n >= 0) {
          if (n > 0) out.write(buffer, 0, n)
          n = in.read(buffer)
        }
        Some(out.toByteArray)
      } finally in.close()
    }
  }

  def delete(store: String, id: String): Task[Unit] = Task {
    val dir = folder(store)
    if (new File(dir, id).delete()) syncDirectory(dir)
  }

  def ids(store: String): Task[List[String]] = Task {
    Option(folder(store).listFiles()).getOrElse(Array.empty[File]).toList
      .filter(_.isFile).map(_.getName).filter(SealedStore.valid)
  }

  def clear(store: String): Task[Unit] = Task {
    val dir = folder(store)
    Option(dir.listFiles()).getOrElse(Array.empty[File]).foreach(f => if (f.isFile) f.delete())
    syncDirectory(dir)
  }

  private def folder(store: String): File = {
    val root =
      if (SealedStore.directory.nonEmpty) new File(SealedStore.directory)
      else new File(everyui.qt.Settings.directory("data"), "sealed")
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

  // the rename and the removal made durable: the directory opened and synced
  private def syncDirectory(dir: File): Unit =
    try Zone.acquire { implicit z =>
      val fd = fcntl.open(toCString(dir.getAbsolutePath), fcntl.O_RDONLY)
      if (fd >= 0) {
        unistd.fsync(fd)
        unistd.close(fd)
      }
    } catch { case _: Throwable => () }
}
