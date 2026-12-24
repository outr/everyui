import sbt.testing.{Event, EventHandler, Framework, Logger, Status, Task, TaskDef, TestSelector}

import java.io.{File, PrintWriter}

/** Specs run by ScalaTest's framework `framework` in this process (SpecShardJvm) or in a Scala Native binary's
  * (SpecShardNative), as sbt runs them, one after another in the order asked, and what each came to written to `out` as
  * it ends, a line each, tabs between:
  *
  *   - `test <suite> <status> <milliseconds> <test> <what went wrong, or why it was skipped>`;
  *   - `suite <suite> done <milliseconds>` once a spec asked for is over, which one the process died in never says. */
final class SpecRun(framework: Framework, loader: ClassLoader, out: File) {
  private val to = new PrintWriter(new java.io.FileOutputStream(out, true), true, java.nio.charset.StandardCharsets.UTF_8)
  @volatile private var bad = 0

  /** `what` run: a spec, and of its tests those named (all where none is). Whether every one passed (a test skipped
    * passes: `out` says why it was). */
  def apply(what: Seq[(String, Seq[String])]): Boolean = {
    val runner = framework.runner(Array.empty, Array.empty, loader)
    val fingerprint = framework.fingerprints().head
    what.foreach { case (suite, tests) =>
      val began = System.nanoTime()
      println("== " + java.time.LocalTime.now().withNano(0) + " " + suite)
      val asked = if (tests.isEmpty) new TaskDef(suite, fingerprint, false, Array(new sbt.testing.SuiteSelector))
        else new TaskDef(suite, fingerprint, true, tests.map(t => new TestSelector(t)).toArray)
      runner.tasks(Array(asked)).foreach(run)
      to.println(Seq("suite", suite, "done", since(began).toString).mkString("\t"))
    }
    println(runner.done())
    to.close()
    bad == 0
  }

  private def run(task: Task): Unit = task.execute(new EventHandler {
    def handle(e: Event): Unit = {
      if (e.status == Status.Failure || e.status == Status.Error) bad += 1
      val name = e.selector match {
        case t: TestSelector => t.testName
        case other => "(" + other + ")"
      }
      val why = if (e.throwable.isDefined) String.valueOf(e.throwable.get.getMessage) else ""
      to.println(Seq("test", e.fullyQualifiedName, e.status.toString, e.duration.toString, flat(name), flat(why).take(400))
        .mkString("\t"))
    }
  }, Array(SpecRun.log)).foreach(run)

  private def since(began: Long): Long = (System.nanoTime() - began) / 1000000L
  private def flat(s: String): String = s.replaceAll("\\s+", " ")
}

object SpecRun {
  private val log: Logger = new Logger {
    def ansiCodesSupported(): Boolean = false
    def error(msg: String): Unit = println(msg)
    def warn(msg: String): Unit = println(msg)
    def info(msg: String): Unit = println(msg)
    def debug(msg: String): Unit = ()
    def trace(t: Throwable): Unit = println(t)
  }

  /** What a shard's file asks for (tools/full/plan.awk): a spec's name on a line, a tab and a test's name after it
    * where only that test is wanted, a spec's tests on lines one after another. */
  def asked(file: File): Seq[(String, Seq[String])] = {
    val lines = new String(java.nio.file.Files.readAllBytes(file.toPath), "UTF-8").linesIterator.filter(_.nonEmpty)
      .map(_.split("\t", 2)).toSeq
    lines.map(_.head).distinct.map(s => s -> lines.filter(_.head == s).filter(_.length == 2).map(_(1)))
  }
}
