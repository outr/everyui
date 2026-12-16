package everyui.qt

import fabric.{Json, Obj, Str}
import fabric.io.{JsonFormatter, JsonParser}

import java.io.File
import java.nio.file.{Files, StandardCopyOption}

/** Values kept across launches (`Platform.setting`, `secret`): one JSON object in a file under the app's own directory
  * in XDG_CONFIG_HOME (~/.config/<app>/settings.json). Each of the app's windows is a process of its own
  * (`everyui.window.Windows`) with the same file, so it is read again whenever another has changed it, and a change is
  * made under a lock on a file beside it: read afresh, changed, and written through a file moved into place. */
object Settings {
  private var values: Map[String, String] = Map.empty
  private var read = Long.MinValue

  /** Where the app keeps its own files of `kind` ("config", "data"), by the XDG base directories. */
  def directory(kind: String): File = {
    val (variable, fallback) = if (kind == "config") ("XDG_CONFIG_HOME", ".config") else ("XDG_DATA_HOME", ".local/share")
    val base = Option(System.getenv(variable)).filter(_.nonEmpty).map(new File(_))
      .getOrElse(new File(System.getProperty("user.home"), fallback))
    val dir = new File(base, Host.app.toLowerCase.replaceAll("[^a-z0-9.-]+", "-"))
    dir.mkdirs()
    dir
  }

  private def file: File = new File(directory("config"), "settings.json")

  // as the file is now, read again where it changed since it was last
  private def loaded: Map[String, String] = {
    val f = file
    val now = if (f.isFile) f.lastModified() * 31L + f.length() else 0L
    if (now != read) {
      read = now
      values =
        try {
          if (!f.isFile) Map.empty
          else JsonParser(new String(Files.readAllBytes(f.toPath), "UTF-8")) match {
            case o: Obj => o.value.collect { case (k, Str(v, _)) => k -> v }.toMap
            case _ => Map.empty
          }
        } catch { case _: Throwable => Map.empty }
    }
    values
  }

  def get(name: String): String = loaded.getOrElse(name, "")

  /** `value` kept under `name`; "" forgets it. `durable`, the file is synced to the disk before it is moved into place
    * (`Platform.saveSettingNow`), so what is kept outlives a crash or a power cut a moment later. Whether it is kept. */
  def put(name: String, value: String, durable: Boolean = false): Boolean = {
    var kept = false
    locked {
      read = Long.MinValue
      val was = loaded
      val next = if (value.isEmpty) was - name else was + (name -> value)
      if (next == was) kept = true
      else {
        try {
          val json: Json = Obj(next.toSeq.sortBy(_._1).map((k, v) => k -> (Str(v): Json))*)
          val f = file
          val temp = new File(f.getParentFile, f.getName + ".new")
          val out = new java.io.FileOutputStream(temp)
          try {
            out.write(JsonFormatter.Default(json).getBytes("UTF-8"))
            out.flush()
            if (durable) out.getFD.sync()
          } finally out.close()
          Files.move(temp.toPath, f.toPath, StandardCopyOption.REPLACE_EXISTING)
          values = next
          read = f.lastModified() * 31L + f.length()
          kept = true
        } catch { case t: Throwable => System.err.println("[ui] settings not saved: " + t) }
      }
    }
    kept
  }

  // `f` with the lock beside the file held, which another window waits for in turn
  private def locked(f: => Unit): Unit = {
    val path = new File(directory("config"), "settings.lock").getPath
    Os.exclusive(path)(f)
  }
}
