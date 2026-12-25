package everyui.sbt

/** What an Android app needs for its quick settings tiles, written from its build (`everyuiTiles`) rather than by hand:
  * a service for each (EveryUI's `LauncherTile` under a name of its own, as Android tells one tile from another by its
  * service), the manifest's entries for them, which only the system may bind, and the shrinker's rules for what the
  * manifest names. Nothing below Android 7, which has no tiles, ever starts one.
  *
  * The plugin's tasks put these together (EveryUIPlugin); what is here is the text of each. */
object AndroidTiles {
  /** The package the services are written in. */
  val servicePackage: String = "everyui.launcher.generated"

  /** A tile's service: "quick_chat" is `everyui.launcher.generated.QuickChatTile`. */
  def serviceName(key: String): String = key.split('_').filter(_.nonEmpty).map(_.capitalize).mkString + "Tile"
  def serviceClass(key: String): String = servicePackage + "." + serviceName(key)

  /** What is wrong with the tiles as declared, each said; none where they can be written. */
  def problems(tiles: Seq[AndroidTile]): Seq[String] = {
    val doubled = tiles.groupBy(t => serviceName(t.key)).values.filter(_.size > 1).map(ts =>
      s"tiles ${ts.map(t => "\"" + t.key + "\"").mkString(" and ")} would have one service, ${serviceName(ts.head.key)}")
    doubled.toSeq.sorted ++ tiles.flatMap { t =>
      val key = if (t.key.matches("[a-z][a-z0-9_]*")) Nil
        else Seq(s"tile \"${t.key}\": a key is lower case letters, digits and _, from a letter")
      val label = if (t.label.trim.nonEmpty) Nil else Seq(s"tile \"${t.key}\" has no label")
      val icon = if (t.icon.matches("@(drawable|mipmap)/[a-z0-9_]+")) Nil
        else Seq(s"tile \"${t.key}\": its icon is a drawable among the app's resources (\"@drawable/${t.key}\"), " +
          s"not \"${t.icon}\"")
      val path = if (t.path.startsWith("/")) Nil
        else Seq(s"tile \"${t.key}\": the path it opens is from the app's root (\"/chat/new\"), not \"${t.path}\"")
      key ++ label ++ icon ++ path
    }
  }

  private def xml(s: String): String = s.flatMap {
    case '&' => "&amp;"
    case '<' => "&lt;"
    case '>' => "&gt;"
    case '"' => "&quot;"
    case '\'' => "&apos;"
    case c => c.toString
  }

  /** A tile's service, as Scala: EveryUI's own under its name. */
  def serviceSource(tile: AndroidTile): String =
    s"""package $servicePackage
       |
       |/** The quick settings tile "${tile.key}"'s service, written by sbt-everyui from everyuiTiles: EveryUI's own
       |  * (everyui.render.LauncherTile) under a name of its own, as Android tells tiles apart by their services. */
       |class ${serviceName(tile.key)} extends everyui.render.LauncherTile
       |""".stripMargin

  /** The manifest's entries: each tile's service, exported for the system to bind and for nothing else (its
    * permission), with its key and path as meta-data. */
  def entries(tiles: Seq[AndroidTile]): String =
    "    <!-- quick settings tiles, written by sbt-everyui from everyuiTiles -->\n" + tiles.map { t =>
      s"""    <service android:name="${serviceClass(t.key)}" android:label="${xml(t.label)}" android:icon="${xml(t.icon)}"
         |      android:exported="true" android:permission="android.permission.BIND_QUICK_SETTINGS_TILE">
         |      <intent-filter>
         |        <action android:name="android.service.quicksettings.action.QS_TILE" />
         |      </intent-filter>
         |      <meta-data android:name="everyui.tile" android:value="${xml(t.key)}" />
         |      <meta-data android:name="everyui.tile.path" android:value="${xml(t.path)}" />
         |    </service>
         |""".stripMargin
    }.mkString

  /** `manifest` with the entries put at the end of its application, or as it is with no tiles. It must have an
    * application, and must not name EveryUI's tiles itself as well (one of the app's own making is its own affair). */
  def manifest(manifest: String, tiles: Seq[AndroidTile]): Either[String, String] = {
    val end = manifest.lastIndexOf("</application>")
    if (tiles.isEmpty) Right(manifest)
    else if (end < 0) Left("the app's AndroidManifest.xml has no </application> to put the tiles' entries in")
    else if (manifest.contains("\"everyui.tile\"") || manifest.contains("everyui.render.LauncherTile"))
      Left("the app's AndroidManifest.xml declares EveryUI's tiles itself: leave them to everyuiTiles")
    else {
      // at the start of the line </application> is on, so it keeps its indent
      val line = manifest.lastIndexOf('\n', end) + 1
      val at = if (manifest.substring(line, end).trim.isEmpty) line else end
      Right(manifest.substring(0, at) + entries(tiles) + manifest.substring(at))
    }
  }

  /** The shrinker's rules for what the manifest names: each tile's service. */
  def rules(tiles: Seq[AndroidTile]): String =
    "# Quick settings tiles, written by sbt-everyui from everyuiTiles: the services the manifest names.\n" +
      tiles.map(t => s"-keep class ${serviceClass(t.key)} { *; }\n").mkString
}
