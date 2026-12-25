package everyui.render

import android.os.Build
import everyui.async.Task
import everyui.launcher.{LauncherShortcut, ShortcutOutcome, ShortcutsShown, TileAnswer, TileLook}

/** The launcher's shortcuts (`everyui.launcher.LauncherShortcuts`: `AppShortcuts`) and quick settings' tiles
  * (`Tiles`: `AppTiles`) on Android. */
object LauncherAccess {
  def supported: Boolean = AppShortcuts.supported

  def limit: Int = AppShortcuts.limit

  def set(shortcuts: Vector[LauncherShortcut]): Task[ShortcutsShown] = AppShortcuts.set(shortcuts)

  def update(shortcut: LauncherShortcut): Task[ShortcutOutcome] = AppShortcuts.update(shortcut)

  def disable(ids: Vector[String], words: String): Unit = AppShortcuts.disable(ids, words)

  def enable(ids: Vector[String]): Unit = AppShortcuts.enable(ids)

  def clear(words: String): Unit = AppShortcuts.clear(words)

  def canPin: Boolean = AppShortcuts.canPin

  def pin(shortcut: LauncherShortcut): Task[Boolean] = AppShortcuts.pin(shortcut)

  def pinned: Vector[String] = AppShortcuts.pinned

  def tiles: Boolean = Build.VERSION.SDK_INT >= 24 && AppTiles.declared.nonEmpty

  def setTile(key: String, look: TileLook): Unit = AppTiles.set(key, look)

  def resetTiles(): Unit = AppTiles.reset()

  def askTile(key: String): Task[TileAnswer] = AppTiles.ask(key)
}
