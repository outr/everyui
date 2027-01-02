package everyui.debug

/** Where on the stack a call came from, as a line names it: the first frames that are the app's or EveryUI's
  * components', not `Debug`'s, the frame loop's, the platform layer's or the libraries' plumbing. What a platform with
  * a stack to read (the JVM, Scala Native, Scala.js) gives `DebugProbe.caller`. */
object DebugStack {
  private val plumbing: List[String] = List("everyui.debug.", "everyui.render.DebugProbe", "everyui.render.IdleAudit",
    "everyui.task.Frames", "everyui.task.Delayed", "everyui.render.Platform", "everyui.qt.Host", "everyui.component.types.Prop",
    "everyui.component.types.PropWrite", "everyui.component.types.SizeProperty", "reactify.", "scala.", "java.",
    "jdk.", "sun.", "javafx.", "com.sun.", "android.", "com.android.", "dalvik.", "<none>", "$c_Ljava", "$c_Lscala",
    "$c_Lreactify")

  /** The first `n` of `frames` (each `StackTraceElement.toString`) that are not plumbing, joined by " < ". */
  def pick(frames: List[String], n: Int = 3): String =
    frames.filterNot(f => plumbing.exists(p => f.startsWith(p))).take(n).map(short).mkString(" < ")

  /** A frame with its file named by its last part alone: a script's `(file:///srv/app/main.js:55281:5)` is
    * `(main.js:55281:5)`; one with no file (Scala Native's `(Unknown Source)`) by its method alone; a shrunk
    * Android build's `(r8-map-id-<id>:12)` as `(:12)`, retraced with that build's mapping. */
  def short(frame: String): String = {
    val open = frame.lastIndexOf("(")
    val slash = frame.lastIndexOf("/")
    val r8 = frame.indexOf("(r8-map-id-")
    if (frame.endsWith("(Unknown Source)")) frame.substring(0, frame.length - 16)
    // a shrunk build's (R8's): the line alone, its map the build's
    else if (r8 >= 0 && frame.indexOf(':', r8) > 0) frame.substring(0, r8 + 1) + frame.substring(frame.indexOf(':', r8))
    else if (open >= 0 && slash > open) frame.substring(0, open + 1) + frame.substring(slash + 1)
    else frame
  }
}
