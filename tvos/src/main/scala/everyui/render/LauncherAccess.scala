package everyui.render

import everyui.async.Task
import everyui.launcher.{LauncherShortcut, ShortcutOutcome, ShortcutsShown, TileAnswer, TileLook}

/** The launcher's shortcuts (`everyui.launcher.LauncherShortcuts`) and quick settings' tiles (`Tiles`). An Apple TV has neither,
  * so nothing is supported and the rest does nothing. */
object LauncherAccess {
  def supported: Boolean = false

  def limit: Int = 0

  def set(shortcuts: Vector[LauncherShortcut]): Task[ShortcutsShown] =
    Task.pure(ShortcutsShown(Vector.empty, shortcuts.map(_.id), ShortcutOutcome.Unsupported))

  def update(shortcut: LauncherShortcut): Task[ShortcutOutcome] = Task.pure(ShortcutOutcome.Unsupported)

  def disable(ids: Vector[String], words: String): Unit = ()

  def enable(ids: Vector[String]): Unit = ()

  def clear(words: String): Unit = ()

  def canPin: Boolean = false

  def pin(shortcut: LauncherShortcut): Task[Boolean] = Task.pure(false)

  def pinned: Vector[String] = Vector.empty

  def tiles: Boolean = false

  def setTile(key: String, look: TileLook): Unit = ()

  def resetTiles(): Unit = ()

  def askTile(key: String): Task[TileAnswer] = Task.pure(TileAnswer.Unsupported)
}
