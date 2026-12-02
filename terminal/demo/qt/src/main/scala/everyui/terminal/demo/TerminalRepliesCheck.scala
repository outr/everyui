package everyui.terminal.demo

import everyui.qt.Host
import everyui.render.Platform
import everyui.terminal.{Terminal, TerminalOptions}
import everyui.ui

import java.io.{InputStream, OutputStream}

/** The demo's Qt launcher with `--check=replies`: a terminal filling the window, and in it a program (`script`, run
  * by bash over pipes) that asks what fish asks as it starts and reads each reply from its input with a timeout: the
  * terminal's attributes (DA, `ESC [ c`), its background colour (OSC 11, `ESC ] 11 ; ? ESC \`) and the cursor's place
  * (DSR, `ESC [ 6 n`). What the terminal sends goes to the program's input and what it writes to the terminal, as an
  * app joins a terminal to a pty. The program says how long each reply took, `replies <what> <ms>` (`late` past 500 ms),
  * then `replies clean`, or `replies extra` where anything came in the 1.5 s after the last: logged as `[ui] replies
  * ...` for a check reading them (QtTerminalRepliesSpec), and `replies done` as it ends, the app ending with it. With
  * `--hidden=1` the terminal is hidden once made, and the program starts a second later, out of sight. With
  * `--replay=1` a history holding the three queries is replayed first, and anything sent for it is logged as
  * `replies stale <length>`. */
object TerminalRepliesCheck {
  /** The program: bash, each query written and its reply read up to its last character within half a second of the
    * time it ran: read a character at a time in turns of 50 ms, each turn counted for no more than its pause and a
    * quarter of a second (FxSpec.waiting's rule), so a spell in which the machine ran none of it (a landing at a load
    * of 48 held DA 172 ms and OSC 11 past the half second, which takes 2 to 13 ms) is not counted as the terminal's,
    * and a reply truly slow still runs the half second out. */
  val script: String =
    """ask() {
      |  local last at c s counted=0 turn
      |  s=${EPOCHREALTIME/./}; last=$((s / 1000))
      |  printf "$2"
      |  while :; do
      |    c=""
      |    IFS= read -r -N 1 -t 0.05 c
      |    s=${EPOCHREALTIME/./}; at=$((s / 1000)); turn=$((at - last)); last=$at
      |    if (( turn > 300 )); then turn=300; fi
      |    counted=$((counted + turn))
      |    if [[ -n "$c" && "$c" == "$3" ]]; then echo "replies $1 $counted" >&2; return; fi
      |    if (( counted > 500 )); then echo "replies $1 late" >&2; return; fi
      |  done
      |}
      |ask da '\033[c' c
      |ask osc11 '\033]11;?\033\\' '\'
      |ask dsr '\033[6n' R
      |if IFS= read -r -t 1.5 -n 1 extra; then echo "replies extra" >&2; else echo "replies clean" >&2; fi
      |""".stripMargin

  def run(): Unit = {
    val term = new Terminal(TerminalOptions(fontSize = 13.0))
    term.size.width := ui.size.width()
    term.size.height := ui.size.height()
    ui.children += term
    // `--hidden=1`: the terminal made, then hidden, and the program started while it is out of sight, as a terminal in a
    // tab not in front is
    val hidden = Host.args.contains("hidden")
    // `--replay=1`: a history holding the same three queries replayed (`Terminal.replay`) before the terminal is made and
    // again once it is, a second before the program starts: anything the terminal sends meanwhile is logged as
    // `replies stale`, and would reach the program ahead of its own replies
    val replay = Host.args.contains("replay")
    val history = "old output \u001b[c\u001b]11;?\u001b\\\u001b[6n\r\n"
    var running = false
    if (replay) {
      term.replay(history)
      term.onInput.attach(data => if (!running) Platform.log("replies stale " + data.length.toString))
    }
    var started = false
    term.ready.attach(on => if (on && !started) {
      started = true
      Platform.log("replies ready")
      if (hidden) term.visible @= false
      if (replay) term.replay(history)
      def go(): Unit = {
        running = true
        start(term)
      }
      if (hidden || replay) Platform.after(1.0, () => go()) else go()
    })
  }

  private def start(term: Terminal): Unit = {
    val process = new ProcessBuilder("bash", "-c", script).start()
    val input: OutputStream = process.getOutputStream
    term.onInput.attach { data =>
      try {
        input.write(data.getBytes("UTF-8"))
        input.flush()
      } catch { case t: Throwable => Platform.log("replies input failed " + t) }
    }
    // the program's output to the terminal as it comes; what it says of the replies logged a line at a time
    offThread("replies-out", () => {
      val out: InputStream = process.getInputStream
      val buffer = new Array[Byte](4096)
      var n = out.read(buffer)
      while (n >= 0) {
        if (n > 0) {
          val bytes = java.util.Arrays.copyOf(buffer, n)
          Platform.later(() => term.writeBytes(bytes))
        }
        n = out.read(buffer)
      }
    })
    offThread("replies-err", () => {
      val lines = new java.io.BufferedReader(new java.io.InputStreamReader(process.getErrorStream, "UTF-8"))
      var line = lines.readLine()
      while (line != null) {
        val said = line
        Platform.later(() => Platform.log(said))
        line = lines.readLine()
      }
      Platform.later(() => {
        Platform.log("replies done")
        try input.close() catch { case _: Throwable => () }
        Platform.quit()
      })
    })
  }

  private def offThread(name: String, f: () => Unit): Unit = {
    val thread = new Thread(() => f(), name)
    thread.setDaemon(true)
    thread.start()
  }
}
