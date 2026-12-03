import sbt.testing.{Runner, Task, TaskDef}

/** A runner whose `done` runs once, what it said kept for a later call (SpecDoneFramework). */
final class SpecDoneRunner(runner: Runner) extends Runner {
  private var said: Option[String] = None
  def args(): Array[String] = runner.args()
  def remoteArgs(): Array[String] = runner.remoteArgs()
  def tasks(taskDefs: Array[TaskDef]): Array[Task] = runner.tasks(taskDefs)
  def done(): String = synchronized {
    if (said.isEmpty) said = Some(runner.done())
    said.get
  }
}
