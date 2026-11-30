package everyui.sbt

/** The JVM options every tool the plugin runs in a `java` of its own is given: R8, L8 and bundletool (AndroidApk),
  * EveryUI's compiler (RokuChannel, AppleApp). With none, a JVM takes up to a quarter of the machine's memory, and R8
  * grew to 21.5 GB on a 124 GB machine building an app that needs a fraction of that, where the kernel then killed
  * what else was running. Bounded by default (`-Xmx8g`), and collected by four threads rather than the JVM's choice for
  * the machine (23 on 32 cores, which spend more than they save on a heap this size); `-Deveryui.toolJavaOptions=...`
  * or the environment's `EVERYUI_TOOL_JAVA_OPTIONS` (words split on spaces) say otherwise for a whole build, and a
  * call's own `javaOptions` for one tool. EveryUI's own APK shrinks in 1.5 GB and its emitters run in 512 MB. */
object ToolJava {
  /** What a tool's `java` is given unless a build or a call says otherwise. */
  val defaults: Seq[String] = Seq("-Xmx8g", "-XX:+UseParallelGC", "-XX:ParallelGCThreads=4")

  /** What a tool's `java` is given unless a call says otherwise. */
  def options: Seq[String] = {
    val said = sys.props.get("everyui.toolJavaOptions").orElse(sys.env.get("EVERYUI_TOOL_JAVA_OPTIONS"))
    said.map(_.trim.split("\\s+").toSeq.filter(_.nonEmpty)).getOrElse(defaults)
  }

  /** The threads R8 shrinks with: four unless `-Deveryui.r8Threads=n` or `EVERYUI_R8_THREADS` says otherwise. Left to
    * itself R8 takes every core, and on 32 it spent 830 CPU-seconds on EveryUI's APK for the 600 that four spend, a
    * quarter of a minute sooner. */
  def r8Threads: Int = sys.props.get("everyui.r8Threads").orElse(sys.env.get("EVERYUI_R8_THREADS"))
    .flatMap(_.trim.toIntOption).filter(_ > 0).getOrElse(4)

  /** `java` with `javaOptions`, then `rest`. */
  def command(rest: Seq[String], javaOptions: Seq[String] = options): Seq[String] = ("java" +: javaOptions) ++ rest
}
