package everyui.launcher

import everyui.async.Task
import everyui.render.LauncherAccess

/** The app's tiles among Android's quick settings, declared in the build (`everyuiTiles`, sbt-everyui): a press closes
  * the shade and opens the app at the tile's path, as a widget's tap does, once the device is unlocked. What a tile
  * says and opens can be changed as the app runs, and is kept. The other platforms have none: `supported` is false
  * there, and the rest does nothing.
  *
  * {{{
  *   Tiles.set("quick_chat", "Chat with Ada", "A short one", "/chat/new/ada")
  *   Tiles.ask("quick_chat").map(answer => settings.tile @= answer).start()
  * }}} */
object Tiles {
  /** Whether the build declares a tile and Android has quick settings for it: Android 7 and later. */
  def supported: Boolean = LauncherAccess.tiles

  /** Tile `key` as it says from now on, across restarts: its label, the line under it (Android 10 and later) and the
    * path a press opens; an empty label or path is the build's. Shown at once with the quick settings open, and
    * otherwise as they are next opened. */
  def set(key: String, label: String = "", subtitle: String = "", path: String = ""): Unit =
    LauncherAccess.setTile(key, TileLook(label, subtitle, path))

  /** Every tile as the build declares it (the person signed out). */
  def reset(): Unit = LauncherAccess.resetTiles()

  /** Ask the person to add tile `key` to their quick settings (Android 13 and later), with the app in front. */
  def ask(key: String): Task[TileAnswer] = LauncherAccess.askTile(key)
}
