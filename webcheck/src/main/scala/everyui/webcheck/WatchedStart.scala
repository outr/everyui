package everyui.webcheck

/** A program started so that it ends with the process that starts it, however that ends (SIGKILL among it, where no
  * hook runs), and so that what watches it ends with it: the build's displays (project/QtXvfb.scala), the Qt specs'
  * (QtOnDisplay.xvfb) and the browsers of the Qt specs and the web checks (ChromePage, DevTools), one text for all of
  * them (this file is compiled into the build and the Qt specs too: project/plugins.sbt, build.sbt).
  *
  * The shell started becomes the program (`exec`: the process started is the program, which `destroy` stops) and leaves
  * a watcher that reads the pipe of its standard input: the pipe closes as the starter dies or closes it, and the
  * watcher then stops the program where it is still there. The pipe's closing alone does not say it, though. Scala
  * Native starts a program with every descriptor it has open handed on, the write ends of its other programs' pipes
  * among them: of five displays started at once each one's watcher held the write ends of the other four's, so with
  * all else gone the five waited on each other for days, and an app started beside a display held that display's. So
  * the shell first lets go of every descriptor but its own three, which nothing here is handed on purpose, and the
  * watcher looks every two seconds as well whether the program is still there and still its starter's child (it is
  * handed to another parent as its starter dies), whoever else holds the pipe.
  *
  * bash by name: a plain sh may take no descriptor above 9 in a redirection. Without /proc (macOS) nothing is listed or
  * looked at, and the watcher waits for the pipe alone. */
object WatchedStart {
  // descriptors above the three a program is given closed; then, beside what the shell becomes, the watcher: `here`,
  // whether the program is there (not ended and only not yet reaped) and its parent is who started it ($PPID, the
  // shell's own parent, in the watcher too); `named`, whether the pid is still a program of that name
  private def script(comm: String, after: String): String =
    "exec 3<&0; " +
      "for f in /proc/$$/fd/*; do f=${f##*/}; case $f in [0-3]|*[!0-9]*) ;; *) eval \"exec $f>&-\";; esac; done; " +
      "(here() { read -r s </proc/$$/stat || return 1; case \"${s##*) }\" in " +
      "[ZX]*) return 1;; ?\" $PPID \"*) return 0;; esac; return 1; }; " +
      "named() { read -r c </proc/$$/comm && case \"$c\" in " + comm + ") return 0;; esac; return 1; }; " +
      "if [ -r /proc/$$/stat ]; then while here; do read -r -t 2 _ <&3; [ $? -gt 128 ] || break; done; " +
      "else read -r _ <&3; fi; " + after + ") >/dev/null 2>&1 </dev/null & exec \"$@\" </dev/null 3<&-"

  /** Xvfb's command, `args` its own, its one monitor as large as its screen: from X.Org's 26.1 it is 1280 by 1024
    * whatever the screen is, and Qt keeps a window on the monitor, unless `-crtcs` is given, after the screen's size;
    * a server before that has no such option, and a monitor of the screen's size. */
  def xvfb(args: String*): List[String] =
    List("bash", "-c", script("Xvfb", "named && kill $$"), "xvfb", "Xvfb") ++ args ++ wholeMonitor

  private lazy val wholeMonitor: List[String] = {
    val asked = new ProcessBuilder("Xvfb", "-help").redirectErrorStream(true).start()
    asked.getOutputStream.close()
    val said = scala.io.Source.fromInputStream(asked.getInputStream, "UTF-8").mkString
    asked.waitFor()
    if (said.contains("-crtcs")) List("-crtcs", "1") else Nil
  }

  /** What goes before a browser's command: it is stopped (killed, where it has not gone three seconds on), and `profile`
    * removed once it has. */
  def browser(profile: String): List[String] = List("bash", "-c", script("chrom*|headless*",
    "if named; then kill $$; sleep 3; named && kill -9 $$; fi; rm -rf \"$0\""), profile)
}
