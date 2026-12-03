package everyui.qt

import sbt.testing.{Runner, Task, TaskDef}

/** ScalaTest's runner, whose run's end (`done`, in every process of the run's) lets the layer go on its thread, its
  * players first, as an app's loop lets it go (QtLayerSpec.end), before the process exits. */
class QtSpecRunner(scalatest: Runner) extends Runner {
  def args: Array[String] = scalatest.args
  def remoteArgs(): Array[String] = scalatest.remoteArgs()
  def tasks(taskDefs: Array[TaskDef]): Array[Task] = scalatest.tasks(taskDefs)
  def done(): String = {
    val said = scalatest.done()
    QtLayerSpec.end()
    said
  }
  def receiveMessage(msg: String): Option[String] = scalatest.receiveMessage(msg)
  def serializeTask(task: Task, serializer: TaskDef => String): String = scalatest.serializeTask(task, serializer)
  def deserializeTask(task: String, deserializer: String => TaskDef): Task =
    scalatest.deserializeTask(task, deserializer)
}
