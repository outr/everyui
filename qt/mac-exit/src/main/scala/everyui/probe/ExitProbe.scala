package everyui.probe

import scala.scalanative.unsafe.*

/** The cases of QtExitSpec on macOS (`qt/macExitCheck`): Qt up with a window of words drawn, then the program ended as its
  * one argument says, as ExitDemo ends an app:
  *
  * {{{
  *   quit     its loop asked to end (eui_quit): the loop lets go of the window and Qt, and main returns
  *   exit     System.exit on a thread of its own while the loop runs
  *   handler  System.exit on Qt's thread, in a handler in its loop, which never comes back to end Qt
  *   early    System.exit before the loop has run
  *   throw    an exception thrown out of main before the loop has run (main ends 1)
  *   main     main returning before the loop has run, Qt still up
  *   atexit-early  System.exit before the loop, a handler of C's exit that lets Qt go registered before Qt started (as
  *                 Scala Native registers its shutdown hooks' when the first is added: what ended the specs' Qt late)
  *   atexit-init   the same, the handler registered as Qt started, before its window was drawn (the way out weighed
  *                 against the layer's own exit)
  * }}}
  *
  * It says `probe up <how>` once Qt is up, `probe ending <how>` as it ends and `probe loop over <code>` where the loop
  * came back; the layer's exit says where it guarded the exit (`ended without Qt's own teardown`). */
object ExitProbe {
  private var how = "quit"

  private def say(line: String): Unit = {
    System.err.println(line)
    System.err.flush()
  }

  def main(args: Array[String]): Unit = {
    how = args.headOption.getOrElse("quit")
    if (how == "atexit-early") ProbeLib.probe_end_at_exit()
    if (ProbeLib.probe_init() != 0) {
      say("probe: Qt did not start")
      System.exit(2)
    }
    if (how == "atexit-init") ProbeLib.probe_end_at_exit()
    ProbeLib.probe_settle()
    say("probe up " + how)
    how match {
      case "early" | "throw" | "atexit-early" | "atexit-init" => end()
      case "main" => say("probe ending main")
      case _ =>
        ProbeLib.probe_after(300, CFuncPtr0.fromScalaFunction(() => ExitProbe.end()))
        say("probe loop over " + ProbeLib.probe_run().toString)
    }
  }

  private def end(): Unit = {
    say("probe ending " + how)
    how match {
      case "exit" => new Thread(() => System.exit(0), "exit-probe").start()
      case "handler" | "early" | "atexit-early" | "atexit-init" => System.exit(0)
      case "throw" => throw new IllegalStateException("the exit probe threw as it started")
      case _ => ProbeLib.eui_quit()
    }
  }
}
