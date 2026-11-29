package everyui.render

import everyui.network.{HttpCall, NetworkBackend}
import everyui.qt.Settings

import java.io.File
import java.nio.file.Files

/** Files fetched once and kept on the device: a module's music and pictures, say, played from here rather than
  * streamed each time. Kept under the app's own directory in XDG_DATA_HOME (~/.local/share/<app>/downloads/<space>),
  * fetched by Spice's client (libcurl) and written beside their place first, so a file half fetched is never taken for
  * one. */
object Downloads {
  /** Whether this platform keeps files at all: where it does not, what would be kept is streamed. */
  def available: Boolean = true

  private def safe(name: String): String = name.map(c => if (c.isLetterOrDigit || c == '.' || c == '-' || c == '_') c else '_')
  private def folder(space: String): File = new File(new File(Settings.directory("data"), "downloads"), safe(space))
  private def file(space: String, name: String): File = new File(folder(space), safe(name))

  /** Where `name` in `space` is kept, as an address a player or a picture can be given. */
  def address(space: String, name: String): String = "file://" + file(space, name).getAbsolutePath

  /** Fetch `url` into `name` in `space`, then `done` with its address, or with nothing where it could not be had. */
  def fetch(url: String, space: String, name: String, done: Option[String] => Unit): Unit = {
    val target = file(space, name)
    fetchInto(url, target, ok => done(if (ok) Some(address(space, name)) else None))
  }

  /** `url` fetched into `target`, `done` told whether it is there, on the thread that draws. */
  private[render] def fetchInto(url: String, target: File, done: Boolean => Unit): Unit =
    NetworkBackend.http(HttpCall("GET", url, binary = true)).attempt.map { result =>
      val ok = result.toOption.filter(_.ok).flatMap(_.bytes).exists { bytes =>
        try {
          target.getAbsoluteFile.getParentFile.mkdirs()
          val part = new File(target.getPath + ".part")
          Files.write(part.toPath, bytes)
          if (target.exists()) target.delete()
          part.renameTo(target)
        } catch {
          case t: Throwable =>
            Platform.logError("Downloading " + everyui.log.Redact(url), t)
            false
        }
      }
      result.failed.foreach(t => Platform.logError("Downloading " + everyui.log.Redact(url), t))
      Platform.later(() => done(ok))
    }.start()

  /** What `space` holds: each file's name and size in bytes. */
  def list(space: String, got: List[(String, Long)] => Unit): Unit = Platform.offThread(() => {
    val files = Option(folder(space).listFiles()).map(_.toList).getOrElse(Nil)
      .filter(f => f.isFile && !f.getName.endsWith(".part")).map(f => (f.getName, f.length()))
    Platform.later(() => got(files))
  })

  /** Everything `space` holds, gone. */
  def drop(space: String, done: () => Unit): Unit = Platform.offThread(() => {
    Option(folder(space).listFiles()).foreach(_.foreach(_.delete()))
    folder(space).delete()
    Platform.later(done)
  })
}
