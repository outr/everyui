package everyui.list

import everyui.event.KeyEvent
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}

/** A list's keys as commands (`VirtualList.keys`): its kind's unless rebound, unbound or added to here, and, as before
  * the seam, a press asked of them as a function (`apply`), and one function seeing every press first (`legacy`). */
final class ListKeys(list: VirtualList[?], kind: Keys[VirtualList.KeyCtx]) extends Keys[VirtualList.KeyCtx](Some(kind)) {
  /** What the list's commands do with `e`, the "legacy" one (`VirtualList.keys_=`) aside: a function given in its
    * place may hand on to what was there before it. */
  def apply(e: KeyEvent): Option[() => Unit] = {
    val ctx = new VirtualList.KeyCtx(list, e)
    var found: Option[() => Unit] = None
    var left = all
    while (found.isEmpty && left.nonEmpty) {
      val c = left.head
      if (c.id != ListKeys.legacyId && Keys.any(chords(c.id), e) && c.when()) found = c.run(ctx)
      left = left.tail
    }
    found
  }

  /** `f` answering every press before the list's other keys, as the "legacy" command, in place of any before it. */
  def legacy(f: KeyEvent => Option[() => Unit]): Unit = {
    val before = commands().filterNot(_.id == ListKeys.legacyId)
    commands @= new KeyCommand[VirtualList.KeyCtx](ListKeys.legacyId, () => ListKeys.legacyId, List(Chord.any),
      c => f(c.event)) :: before
  }
}

object ListKeys {
  /** The id of the command a list's keys given as one function are (`VirtualList.keys_=`). */
  val legacyId: String = "legacy"
}
