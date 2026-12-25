package everyui.render

import java.io.{ByteArrayOutputStream, DataInputStream, DataOutputStream, File, FileInputStream, FileOutputStream}
import java.util.concurrent.ConcurrentHashMap

/** The pictures the launcher draws for the app by their address (`LauncherPictures`), kept as files in `folder`, so one
  * is drawn offline and after a restart. A kept one is used as it is while it is `fresh`, then fetched again; where that
  * fails the last good one stays, and it is not asked for again for a while.
  *
  * No more than `mostFiles` of `mostBytes` in all are kept, those used last, and none unused for `unused`; `drop` takes
  * away those the app has no more use for at once. A file is the time it was fetched and then the picture; when it was
  * used last is the file's own time. Files are written whole beside their place and then put in it, as the configure
  * screen's process reads and writes them too. */
private[render] final class PictureStore(folder: File, fetch: String => Option[Array[Byte]], now: () => Long,
                                         mostFiles: Int = 64, mostBytes: Long = 16L * 1024L * 1024L) {
  // when each one that could not be fetched was last asked for, by name
  private val failed = new ConcurrentHashMap[String, java.lang.Long]

  /** The picture at `url`: the kept one, or one fetched now where there is none or it is no longer fresh, and where
    * `mayFetch`. */
  def picture(url: String, mayFetch: Boolean): Option[KeptPicture] = {
    val name = PictureStore.name(url)
    val at = now()
    val kept = read(name)
    val wait = if (kept.isEmpty) PictureStore.soon else PictureStore.later
    val tried = Option(failed.get(name)).exists(t => within(t.longValue, at, wait))
    if (!mayFetch || tried || kept.exists(k => within(k.fetched, at, PictureStore.fresh))) used(kept, at)
    else fetch(url) match {
      case Some(bytes) =>
        failed.remove(name)
        val picture = KeptPicture(name, at, bytes)
        write(picture)
        trim(at)
        Some(picture)
      case None =>
        failed.put(name, java.lang.Long.valueOf(at))
        used(kept, at)
    }
  }

  /** The pictures at `urls` no longer kept. */
  def drop(urls: Set[String]): Unit = urls.foreach { url =>
    val name = PictureStore.name(url)
    failed.remove(name)
    file(name).delete()
  }

  // whether `at` is less than `span` after `from`; not where the clock was put back
  private def within(from: Long, at: Long, span: Long): Boolean = at >= from && at - from < span

  private def file(name: String): File = new File(folder, name + ".picture")

  private def used(kept: Option[KeptPicture], at: Long): Option[KeptPicture] = {
    kept.foreach(k => file(k.name).setLastModified(at))
    kept
  }

  private def read(name: String): Option[KeptPicture] = {
    val from = file(name)
    if (!from.isFile) None
    else try {
      val in = new DataInputStream(new FileInputStream(from))
      try {
        val fetched = in.readLong()
        PictureStore.read(in, Int.MaxValue).filter(_.nonEmpty).map(b => KeptPicture(name, fetched, b))
      }
      finally in.close()
    }
    catch { case _: java.io.IOException => None }
  }

  private def write(picture: KeptPicture): Unit = try {
    folder.mkdirs()
    val next = File.createTempFile("next", ".picture", folder)
    try {
      val out = new DataOutputStream(new FileOutputStream(next))
      try {
        out.writeLong(picture.fetched)
        out.write(picture.bytes)
      }
      finally out.close()
      next.setLastModified(picture.fetched)
      next.renameTo(file(picture.name))
    }
    // gone already where it was put in its place
    finally next.delete()
  }
  // drawn all the same, and fetched again the next time
  catch { case _: java.io.IOException => () }

  private def trim(at: Long): Unit = {
    var files = 0
    var bytes = 0L
    Option(folder.listFiles()).map(_.toList).getOrElse(Nil).map(f => (f, f.lastModified, f.length))
      .sortBy((_, last, _) => -last).foreach { (f, last, length) =>
        files += 1
        bytes += length
        if (files > mostFiles || bytes > mostBytes || at - last > PictureStore.unused) f.delete()
      }
  }
}

private[render] object PictureStore {
  private val minute = 60L * 1000L
  /** How long a kept picture is used before it is fetched again. */
  val fresh: Long = 6L * 60L * minute
  /** How long one that could not be fetched waits to be asked for again: with a copy kept, and with none. */
  val later: Long = 5L * minute
  val soon: Long = 10L * 1000L
  /** How long one that nothing has used is kept. */
  val unused: Long = 14L * 24L * 60L * minute

  /** What the picture at `url` is kept under: its address' SHA-256, as any address makes a file's name. */
  def name(url: String): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(url.getBytes("UTF-8"))
      .map(b => Integer.toHexString((b & 0xff) | 0x100).substring(1)).mkString

  /** What is left of `in`, None past `most` bytes. */
  def read(in: java.io.InputStream, most: Int): Option[Array[Byte]] = {
    val out = new ByteArrayOutputStream
    val chunk = new Array[Byte](16384)
    var n = in.read(chunk)
    while (n >= 0 && out.size <= most) {
      out.write(chunk, 0, n)
      n = in.read(chunk)
    }
    if (out.size > most) None else Some(out.toByteArray)
  }
}
