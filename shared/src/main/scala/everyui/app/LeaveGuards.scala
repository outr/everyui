package everyui.app

import everyui.Window
import everyui.async.Task
import reactify.*

/** What has the app asked before it is left (`Platform.leaveGuard`): the guards it holds, and the question. Leaving is
  * guarded while any guard answers true. Each platform asks in its own way: the web's page through the browser's own
  * "Leave site?", the desktop's window and Android's Back from the first screen with `ask`; a Roku and an Apple TV do
  * not ask. Each window has its own (`WindowGuards`), and what is here is the window acting's: a guard added as a
  * window's content is made asks as that window closes. */
object LeaveGuards {
  private def here: WindowGuards = Window.current.guards

  /** Whether a guard of the window acting might answer true now (`WindowGuards.armed`). */
  def armed: Var[Boolean] = here.armed

  /** `guard` asked whenever the window acting is about to be left; what removes it. */
  def add(guard: () => Boolean): () => Unit = here.add(guard)

  /** The window acting guarded while `flag` is set; what removes it. */
  def addWhile(flag: Val[Boolean]): () => Unit = here.addWhile(flag)

  /** Whether leaving the window acting now should be asked: a guard answering true. */
  def guarded(): Boolean = here.guarded()

  /** The question, Stay or Leave, in the window acting: true to leave (`WindowGuards.ask`). */
  def ask(): Task[Boolean] = here.ask()
}
