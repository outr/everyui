package everyui.sbt

/** The JVM options every tool the plugin runs in a `java` of its own is given: R8, L8 and bundletool (AndroidApk),
  * EveryUI's compiler (RokuChannel, AppleApp). With none, a JVM takes up to a quarter of the machine's memory, and R8
  * grew to 21.5 GB on a 124 GB machine building an app that needs a fraction of that, where the kernel then killed
  * what else was running. Bounded by default (`-Xmx8g`); `-Deveryui.toolJavaOptions=...` or the environment's
  * `EVERYUI_TOOL_JAVA_OPTIONS` (words split on spaces) say otherwise for a whole build, and a call's own `javaOptions`
  * for one tool. */
object ToolJava {
  /** What a tool's `java` is given unless a call says otherwise. */
  def options: Seq[String] = {
    val said = sys.props.get("everyui.toolJavaOptions").orElse(sys.env.get("EVERYUI_TOOL_JAVA_OPTIONS"))
    said.map(_.trim.split("\\s+").toSeq.filter(_.nonEmpty)).getOrElse(Seq("-Xmx8g"))
  }

  /** `java` with `javaOptions`, then `rest`. */
  def command(rest: Seq[String], javaOptions: Seq[String] = options): Seq[String] = ("java" +: javaOptions) ++ rest
}
