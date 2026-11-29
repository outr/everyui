package everyui.qt

import fabric.{Json, Obj, Str}
import fabric.io.{JsonFormatter, JsonParser}

import java.io.File
import java.nio.file.{Files, StandardCopyOption}

/** Values kept across launches (`Platform.setting`, `secret`): one JSON object in a file under the app's own directory
  * in XDG_CONFIG_HOME (~/.config/<app>/settings.json), read once and written again, through a file beside it moved
  * into place, at each change. */
object Settings {
  private var values: Map[String, String] = null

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

  private def loaded: Map[String, String] = {
    if (values == null) values =
      try {
        val f = file
        if (!f.isFile) Map.empty
        else JsonParser(new String(Files.readAllBytes(f.toPath), "UTF-8")) match {
          case o: Obj => o.value.collect { case (k, Str(v, _)) => k -> v }.toMap
          case _ => Map.empty
        }
      } catch { case _: Throwable => Map.empty }
    values
  }

  def get(name: String): String = loaded.getOrElse(name, "")

  /** `value` kept under `name`; "" forgets it. */
  def put(name: String, value: String): Unit = {
    val next = if (value.isEmpty) loaded - name else loaded + (name -> value)
    if (next != loaded) {
      values = next
      try {
        val json: Json = Obj(next.toSeq.sortBy(_._1).map((k, v) => k -> (Str(v): Json))*)
        val f = file
        val temp = new File(f.getParentFile, f.getName + ".new")
        Files.write(temp.toPath, JsonFormatter.Default(json).getBytes("UTF-8"))
        Files.move(temp.toPath, f.toPath, StandardCopyOption.REPLACE_EXISTING)
      } catch { case t: Throwable => System.err.println("[ui] settings not saved: " + t) }
    }
  }
}
