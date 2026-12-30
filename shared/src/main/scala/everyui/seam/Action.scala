package everyui.seam

import everyui.font.MaterialIcon
import everyui.keymap.Chord
import everyui.menu.MenuItem

/** Something that can be done to a part (a message, a block of Markdown, a row, a tab, a queued draft): `id` to find
  * it by, the words for it (its tooltip, or its words in a menu, and what a screen reader says of it unless `spoken`
  * says otherwise), a glyph, a line of `detail` under it in a menu, and the doing. `run` is handed a `finished` to
  * call, at once or later (an action that waits on the clipboard or a server), with whether it worked; where it did
  * and the action says what it has `done` ("Copied"), that is shown and said. `placement` says where it is offered
  * (`Placement`: by default where the list it is in puts its actions),
  * `chord` the key that does it where the part has the focus, `danger` that it destroys something (drawn in the
  * danger colour), `checked` that it turns something on or off, and which it is now: ticked in a menu, or not
  * (0.1.142).
  *
  * Its words follow a change of language where it is given them as words to read again (`words`, made by `worded`):
  * `said` reads them as they are shown, and what EveryUI draws for it binds to `said`. `label` is what they read when it
  * was made (or the plain words it was given), for an app that reads it as before.
  *
  * {{{
  *   Action.worded("share", Words("app.share"), MaterialIcon.Share)(() => share(m))   // follows the language
  *   Action.now("share", "Share", MaterialIcon.Share)(() => share(m))                  // words as given
  * }}} */
final case class Action(id: String, label: String, run: (Boolean => Unit) => Unit,
                        icon: MaterialIcon = MaterialIcon.Empty, detail: String = "", done: String = "",
                        spoken: String = "", placement: Placement = Placement.Default, enabled: Boolean = true,
                        danger: Boolean = false, chord: Option[Chord] = None,
                        words: Option[() => String] = None, checked: Option[Boolean] = None) {
  /** Done, and `finished` not waited for. */
  def perform(): Unit = run(_ => ())

  /** Its words as they read now: `words` read again where it was given them, else `label`. */
  def said: String = words match {
    case Some(w) => w()
    case None => label
  }

  /** It as a menu's entry: its words as they read now, glyph, detail, chord and tick, doing it when chosen. */
  def toMenuItem: MenuItem =
    MenuItem(said, () => perform(), icon, enabled, chord, detail = detail, checked = checked, danger = danger)
}

object Action {
  /** An action done at once, which always works. */
  def now(id: String, label: String, icon: MaterialIcon = MaterialIcon.Empty, done: String = "",
          placement: Placement = Placement.Default)(f: () => Unit): Action =
    Action(id, label, finished => {
      f()
      finished(true)
    }, icon, done = done, placement = placement)

  /** `now` with its words read again as they are shown (`said`), so words given as `Words` (a key's, or the app's
    * own) follow a change of language. */
  def worded(id: String, words: => String, icon: MaterialIcon = MaterialIcon.Empty, done: String = "",
             placement: Placement = Placement.Default)(f: () => Unit): Action =
    now(id, words, icon, done, placement)(f).copy(words = Some(() => words))
}
