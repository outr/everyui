package everyui.error

import everyui.FxSpec
import everyui.async.Task
import everyui.render.Platform

import java.util.concurrent.ConcurrentLinkedQueue
import scala.jdk.CollectionConverters.*

/** A callback the platform runs for the app on a turn of its own (`Platform.later`, `after`, `offThread`, which runs
  * `Task.off`'s work) that throws is caught where it is run, told to `Errors.onCallbackThrow` with where it was and the
  * throwable itself (an `OutOfMemoryError` too), and to `onProblem` as that place's, and the app goes on: what is
  * asked after it runs. A hook that throws is not told of it, and one stopped hears nothing more. */
class CallbackThrowSpec extends FxSpec {
  private val thrown = new ConcurrentLinkedQueue[(String, Throwable)]()

  private def hooked[T](test: => T): T = {
    thrown.clear()
    val stop = Errors.onCallbackThrow((where, t) => thrown.add(where -> t))
    try test finally stop()
  }

  private def heard: List[(String, Throwable)] = thrown.asScala.toList

  "Errors.onCallbackThrow" should {
    "hear a throw out of Platform.later, with where and the throwable, and the next callback still run" in hooked {
      @volatile var after = false
      val boom = new IllegalStateException("later threw")
      Platform.later(() => throw boom)
      Platform.later(() => after = true)
      eventually(after && heard.exists(_._2 eq boom)) shouldBe true
      heard.filter(_._2 eq boom) shouldBe List("Platform.later" -> boom)
    }
    "hear an OutOfMemoryError out of Platform.after, and go on" in hooked {
      @volatile var after = false
      val boom = new OutOfMemoryError("Failed to allocate a 37710296 byte allocation")
      Platform.after(0.01, () => throw boom)
      Platform.after(0.05, () => after = true)
      eventually(after && heard.exists(_._2 eq boom)) shouldBe true
      heard.filter(_._2 eq boom).map(_._1) shouldBe List("Platform.after")
    }
    "hear Task.off's work that throws as Platform.offThread's, the task never completing" in hooked {
      @volatile var completed = false
      val boom = new RuntimeException("off threw")
      Task.off[Int](throw boom).map(_ => completed = true).start()
      eventually(heard.exists(_._2 eq boom)) shouldBe true
      heard.filter(_._2 eq boom) shouldBe List("Platform.offThread" -> boom)
      completed shouldBe false
    }
    "tell onProblem's listeners as well, as that place's problem" in hooked {
      val problems = new ConcurrentLinkedQueue[Problem]()
      val stop = Errors.onProblem(p => problems.add(p))
      try {
        Platform.later(() => throw new IllegalArgumentException("told twice"))
        eventually(problems.asScala.exists(_.where == "Platform.later")) shouldBe true
        problems.asScala.find(_.where == "Platform.later").get.message should include("told twice")
      } finally stop()
    }
    "go on past a hook that throws, and tell a stopped hook nothing more" in {
      thrown.clear()
      val stopBad = Errors.onCallbackThrow((_, _) => throw new IllegalStateException("the hook threw"))
      val stop = Errors.onCallbackThrow((where, t) => thrown.add(where -> t))
      try {
        Platform.later(() => throw new RuntimeException("first"))
        eventually(heard.exists(_._2.getMessage == "first")) shouldBe true
      } finally {
        stopBad()
        stop()
      }
      @volatile var after = false
      Platform.later(() => throw new RuntimeException("second"))
      Platform.later(() => after = true)
      eventually(after) shouldBe true
      heard.map(_._2.getMessage).filter(m => m == "first" || m == "second") shouldBe List("first")
    }
  }
}
