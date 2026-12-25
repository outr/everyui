package everyui.render

import android.os.Build
import android.service.quicksettings.{Tile, TileService}

/** A quick settings tile of the app's (`everyui.launcher.Tiles`), Android 7 and later. sbt-everyui declares one for
  * each the build names (`everyuiTiles`), under a name of its own (everyui.launcher.generated).
  *
  * Android starts it as the quick settings open, often in a process started for it alone, so it has only its context:
  * what it says is the manifest's, or what the app set last (`AppTiles`). A press unlocks the device where it is
  * locked (Android 14 and later do so themselves, and lose the app where they are asked to while a first unlock ends),
  * closes the shade and opens the app at the tile's path, as a widget's tap does. */
class LauncherTile extends TileService {
  private lazy val tile: Option[DeclaredTile] = AppTiles.of(this, getClass)

  override def onStartListening(): Unit = {
    super.onStartListening()
    tile.foreach(t => AppTiles.seen(t, () => show()))
    show()
  }

  override def onStopListening(): Unit = {
    tile.foreach(AppTiles.unseen)
    super.onStopListening()
  }

  override def onDestroy(): Unit = {
    tile.foreach(AppTiles.unseen)
    super.onDestroy()
  }

  override def onClick(): Unit = {
    super.onClick()
    if (Build.VERSION.SDK_INT < 34 && isLocked) unlockAndRun(() => open()) else open()
  }

  private def show(): Unit = for (t <- tile; shown <- Option(getQsTile)) try {
    val look = AppTiles.look(this, t)
    shown.setLabel(look.label)
    if (Build.VERSION.SDK_INT >= 29) shown.setSubtitle(if (look.subtitle.isEmpty) null else look.subtitle)
    // a button, neither on nor off, which can be pressed
    shown.setState(Tile.STATE_INACTIVE)
    shown.updateTile()
  }
  catch { case e: Throwable => Platform.logError("tile " + t.key + " not shown", e) }

  // the Intent form, whose successor is Android 14's
  @annotation.nowarn("cat=deprecation")
  private def open(): Unit = tile.foreach { t =>
    try {
      val path = AppTiles.look(this, t).path
      if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(AppTiles.opening(this, t, path))
      else startActivityAndCollapse(WidgetViews.launching(this, path))
    }
    catch { case e: Throwable => Platform.logError("tile " + t.key + " opened nothing", e) }
  }
}
