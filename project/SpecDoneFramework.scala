import sbt.testing.{Fingerprint, Framework, Runner}

/** A test framework of Scala Native's adapter whose runners are kept (`runs`), so the run's cleanup can end each run
  * (`done`) before it closes the adapter and waits for the process to end (SpecExit): sbt 2 asks a runner's `done` only
  * after the cleanup, and the adapter, closed with a run not done, ended the process with the run's own end unheard. */
final class SpecDoneFramework(framework: Framework, runs: SpecDoneFramework.Runs) extends Framework {
  def name(): String = framework.name()
  def fingerprints(): Array[Fingerprint] = framework.fingerprints()
  def runner(args: Array[String], remoteArgs: Array[String], testClassLoader: ClassLoader): Runner =
    runs.add(new SpecDoneRunner(framework.runner(args, remoteArgs, testClassLoader)))
}

object SpecDoneFramework {
  /** The runners of an adapter's. */
  final class Runs {
    private var runners = List.empty[SpecDoneRunner]
    def add(r: SpecDoneRunner): SpecDoneRunner = synchronized {
      runners ::= r
      r
    }
    /** Each run ended (`done`, once: sbt's own call later has what it said). */
    def done(): Unit = synchronized(runners).foreach(_.done())
  }
}
