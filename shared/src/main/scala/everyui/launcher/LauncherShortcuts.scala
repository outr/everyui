package everyui.launcher

import everyui.async.Task
import everyui.render.LauncherAccess

/** The app's shortcuts on Android's launcher: a list shown by a long press on the app's icon, any of which a person can
  * pin on the home screen as an icon of its own (or `pin` asks them to). A press opens the app at the shortcut's path,
  * as a widget's tap does, with the app closed or open. The other platforms have none: `supported` is false there, and
  * the rest does nothing.
  *
  * {{{
  *   LauncherShortcuts.set(personas.map(p => LauncherShortcut(p.id, p.name, Some("Chat with " + p.name),
  *     WidgetPicture.Url(p.face), "/chat/new/" + p.id))).start()
  * }}}
  *
  * A launcher takes only so many (15 for most, conversations' among them: `limit`) and shows the first four or five.
  * Changes are made one after another, in the order they are asked for, off the thread that draws. */
object LauncherShortcuts {
  /** Whether the app can have shortcuts here: Android 7.1 and later. */
  def supported: Boolean = LauncherAccess.supported

  /** The most `set` shows: what the launcher takes, less the manifest's own and a few places left for conversations'
    * notices (`Push`, Android 11 and later). 0 where there are none. */
  def limit: Int = LauncherAccess.limit

  /** `shortcuts` shown, in order, in place of those the app set before: as many as `limit`, and the answer says which.
    * One pinned stays on the home screen though it is no longer in the list; one that was disabled is enabled again by
    * being set. */
  def set(shortcuts: Vector[LauncherShortcut]): Task[ShortcutsShown] = LauncherAccess.set(shortcuts)

  /** The shortcut of this one's id made as it says, in the list or only pinned, its place kept. */
  def update(shortcut: LauncherShortcut): Task[ShortcutOutcome] = LauncherAccess.update(shortcut)

  /** The shortcuts of `ids` taken out of the list, and those pinned greyed, `words` shown as one is pressed (what it was
    * for is gone: only the person can take it off their home screen). Some launchers say so in words of their own instead,
    * Pixels' among them. */
  def disable(ids: Vector[String], words: String): Unit = LauncherAccess.disable(ids, words)

  /** Pinned shortcuts disabled before working again, though not in the list until `set`. */
  def enable(ids: Vector[String]): Unit = LauncherAccess.enable(ids)

  /** The person signed out: the list emptied before this returns, and nothing asked for before it shown after; those
    * pinned disabled, `words` shown as one is pressed, with the app's own name and icon in place of what they had. As
    * someone signs in, `set` brings back those it names, and `update` with `enable` any others `pinned`. */
  def clear(words: String): Unit = LauncherAccess.clear(words)

  /** Whether the launcher can be asked to pin a shortcut: Android 8 and later, where the launcher does it. */
  def canPin: Boolean = LauncherAccess.canPin

  /** Ask for `shortcut`, in the list or not, to be pinned on the home screen: the launcher asks the person, who may say
    * no. Whether it was asked, which it is only with the app in front; `pinned` has it once they have said yes. */
  def pin(shortcut: LauncherShortcut): Task[Boolean] = LauncherAccess.pin(shortcut)

  /** The ids of those pinned, the disabled among them. */
  def pinned: Vector[String] = LauncherAccess.pinned
}
