package everyui.seam

import everyui.font.MaterialIcon
import everyui.keymap.Chord
import everyui.menu.MenuItem

/** Something that can be done to a part (a message, a block of Markdown, a row, a tab, a queued draft): `id` to find
  * it by, the words for it (its tooltip, or its words in a menu, and what a screen reader says of it unless `spoken`
  * says otherwise), a glyph, a line of `detail` under it in a menu, and the doing. `run` is handed a `finished` to
  * call, at once or later (an action that waits on the clipboard or a server), with whether it worked; where it did
  * and the action says what it has `done` ("Copied"), that is shown and said. `placement` says where it is offered,
  * `chord` the key that does it where the part has the focus, `danger` that it destroys something (drawn in the
  * danger colour).
  *
  * {{{
  *   Action.now("share", Words("app.share"), MaterialIcon.Share)(() => share(m))
  * }}} */
final case class Action(id: String, label: String, run: (Boolean => Unit) => Unit,
                        icon: MaterialIcon = MaterialIcon.Empty, detail: String = "", done: String = "",
                        spoken: String = "", placement: Placement = Placement.Menu, enabled: Boolean = true,
                        danger: Boolean = false, chord: Option[Chord] = None) {
  /** Done, and `finished` not waited for. */
  def perform(): Unit = run(_ => ())

  /** It as a menu's entry: its words, glyph, detail and chord, doing it when chosen. */
  def toMenuItem: MenuItem = MenuItem(label, () => perform(), icon, enabled, chord, detail = detail, danger = danger)
}

object Action {
  /** An action done at once, which always works. */
  def now(id: String, label: String, icon: MaterialIcon = MaterialIcon.Empty, done: String = "",
          placement: Placement = Placement.Menu)(f: () => Unit): Action =
    Action(id, label, finished => {
      f()
      finished(true)
    }, icon, done = done, placement = placement)
}
