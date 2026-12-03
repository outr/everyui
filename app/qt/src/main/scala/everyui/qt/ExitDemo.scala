package everyui.qt

import everyui.component.{AudioPlayer, VideoView}
import everyui.render.Platform
import everyui.ui

/** `--demo=exit` (the Qt example only): players made and playing, then the app ended as `--end=` says, for the check that
  * an app with players ends cleanly however it ends (QtExitSpec): its exit code its own, no SIGSEGV, no hs_err. A video
  * and a sound, muted and looping, of `--src=` (a file's address); once both have said `ready` (logged `exit players
  * ready`), `exit ending <how>` is logged and the app ends:
  *
  * {{{
  *   quit     it quits (Platform.quit): its loop ends and lets go of the players, the windows and Qt
  *   exit     System.exit on a thread of its own while the loop runs: the JVM's hook ends the loop and waits for it
  *   handler  System.exit on the drawing thread, in a handler of the app's: its loop never comes back to end Qt
  *   early    System.exit as soon as the players are made, before the loop has run (`run`, on the drawing thread)
  *   throw    an exception thrown as soon as the players are made, out of `run` and the program's main (which ends 1)
  *   close    its window closed as its close button closes it (the last window: its loop ends)
  *   term     nothing of its own: the check sends it SIGTERM once it has said so
  *   stay     nothing: the players play on until the walk ends the app (QtPdfLazySpec: players with Qt PDF hidden)
  * }}} */
object ExitDemo {
  def run(): Unit = {
    val how = Host.args.getOrElse("end", "quit")
    val source = Host.args.getOrElse("src", "")
    ui.backgroundColor @= everyui.Color.fromHex("#203040")
    val video = new VideoView
    video.position.left @= 20.0
    video.position.top @= 20.0
    video.size.width @= 320.0
    video.size.height @= 180.0
    val sound = new AudioPlayer
    var ready = Set.empty[String]
    def heard(name: String)(e: String): Unit = if (e == "ready" && !ready.contains(name)) {
      ready += name
      if (ready.size == 2) {
        Platform.log("exit players ready")
        if (how != "stay") Platform.after(0.5, () => end(how))
      }
    }
    video.events(heard("video"))
    sound.events(heard("sound"))
    List(video, sound).foreach { p =>
      p.muted @= true
      p.loop @= true
      p.source @= source
    }
    ui.children ++= List(video, sound)
    if (how == "early" || how == "throw") end(how)
  }

  private def end(how: String): Unit = {
    Platform.log("exit ending " + how)
    how match {
      case "exit" => new Thread(() => System.exit(0), "exit-demo").start()
      case "handler" | "early" => System.exit(0)
      case "close" => Abi.eui_window(0L, 0, 0, 4)
      case "term" => ()
      case "throw" => throw new IllegalStateException("the exit demo's app threw as it started")
      case _ => Platform.quit()
    }
  }
}
