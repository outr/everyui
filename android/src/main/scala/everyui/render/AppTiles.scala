package everyui.render

import android.app.{PendingIntent, StatusBarManager}
import android.content.{ComponentName, Context, SharedPreferences}
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.{Build, Handler, Looper}
import everyui.activity.ServiceRuntime
import everyui.async.Task
import everyui.launcher.{TileAnswer, TileLook}
import java.util.concurrent.ConcurrentHashMap
import scala.jdk.CollectionConverters.*

/** The app's quick settings tiles (`everyui.launcher.Tiles`): those its manifest declares, each a service of
  * EveryUI's (`LauncherTile`) under a name of its own, with its key and path as meta-data (sbt-everyui, `everyuiTiles`),
  * and what the app has them say since, kept among settings of their own. A tile is shown with the app's process
  * started for it alone, so nothing here needs more than a context. */
private[render] object AppTiles {
  private val keyMeta = "everyui.tile"
  private val pathMeta = "everyui.tile.path"

  private lazy val main = new Handler(Looper.getMainLooper)
  // the tiles in sight, by key: how each is drawn again
  private val listening = new ConcurrentHashMap[String, () => Unit]

  def declared: Vector[DeclaredTile] = declaredIn(ServiceRuntime.context)

  private def declaredIn(context: Context): Vector[DeclaredTile] = try {
    val packages = context.getPackageManager
    val services = packages.getPackageInfo(context.getPackageName,
      PackageManager.GET_SERVICES | PackageManager.GET_META_DATA).services
    Option(services).toVector.flatMap(_.toVector).flatMap { s =>
      Option(s.metaData).flatMap(m => Option(m.getString(keyMeta))).map(key =>
        DeclaredTile(key, new ComponentName(s.packageName, s.name), s.getIconResource,
          TileLook(s.loadLabel(packages).toString, "", Option(s.metaData.getString(pathMeta)).getOrElse(""))))
    }
  }
  catch { case t: Throwable =>
    Platform.logError("tiles: not read from the manifest", t)
    Vector.empty
  }

  /** The tile `service` is. */
  def of(context: Context, service: Class[?]): Option[DeclaredTile] =
    declaredIn(context).find(_.service.getClassName == service.getName)

  private def kept(context: Context): SharedPreferences =
    context.getSharedPreferences("everyui-tiles", Context.MODE_PRIVATE)

  /** What `tile` says and opens now: what the app set it to, over what is declared. */
  def look(context: Context, tile: DeclaredTile): TileLook = {
    val set = kept(context)
    def of(part: String): String = set.getString(tile.key + "." + part, "")
    TileLook(of("label"), of("subtitle"), of("path")).over(tile.look)
  }

  /** `tile` in sight, drawn again by `show` as it is set; and out of it. */
  def seen(tile: DeclaredTile, show: () => Unit): Unit = listening.put(tile.key, show)
  def unseen(tile: DeclaredTile): Unit = listening.remove(tile.key)

  def set(key: String, look: TileLook): Unit =
    if (!declared.exists(_.key == key)) Platform.log("tiles: none declared as " + key + " (everyuiTiles)")
    else {
      kept(ServiceRuntime.context).edit().putString(key + ".label", look.label)
        .putString(key + ".subtitle", look.subtitle).putString(key + ".path", look.path).apply()
      main.post(() => Option(listening.get(key)).foreach(show => show()))
    }

  def reset(): Unit = {
    // on disk before the person is gone
    kept(ServiceRuntime.context).edit().clear().commit()
    main.post(() => listening.values.asScala.toList.foreach(show => show()))
  }

  /** The app opened at `path` by `tile`, for Android 14 on, which takes no plain intent from a tile: told from the
    * other tiles' by its identifier, as an intent's extras do not. */
  def opening(context: Context, tile: DeclaredTile, path: String): PendingIntent = {
    val intent = WidgetViews.launching(context, path)
    if (Build.VERSION.SDK_INT >= 29) intent.setIdentifier("everyui.tile:" + tile.key)
    PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
  }

  def ask(key: String): Task[TileAnswer] =
    if (Build.VERSION.SDK_INT < 33) Task.pure(TileAnswer.Unsupported)
    else {
      val context = ServiceRuntime.context
      (declared.find(_.key == key), Option(context.getSystemService(classOf[StatusBarManager]))) match {
        case (Some(tile), Some(bar)) => Task.async[TileAnswer] { done =>
          try bar.requestAddTileService(tile.service, look(context, tile).label,
            Icon.createWithResource(context, tile.icon), context.getMainExecutor, (code: Integer) => {
              val answer = TileAnswer.of(code.intValue)
              if (answer == TileAnswer.NotAsked) Platform.log("tiles: " + key + " not asked for (" + code.toString + ")")
              done(answer)
            })
          catch { case t: Throwable =>
            Platform.logError("tiles: " + key + " not asked for", t)
            done(TileAnswer.NotAsked)
          }
        }
        case (tile, _) =>
          if (tile.isEmpty) Platform.log("tiles: none declared as " + key + " (everyuiTiles)")
          Task.pure(TileAnswer.Unsupported)
      }
    }
}
