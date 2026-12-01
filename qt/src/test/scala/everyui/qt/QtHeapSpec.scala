package everyui.qt

import everyui.debug.{Debug, DebugCategory, DebugLine}
import everyui.render.DebugProbe
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The heap as `DebugProbe.heap` and debug logging's memory line say it on the Qt backend, on both editions: the heap
  * committed apart from what the last collection left (`afterGc`), which follows what the program holds as committed
  * does not (48 MB held and let go again); in use only where the collector says it (the JVM's; Scala Native's Commix
  * says none, where it said the heap committed); and the collections since the start (`gcTotal`) beside the window's,
  * so a window with none still shows them. */
class QtHeapSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private var heard: List[DebugLine] = Nil
  private val listening = Debug.lines.attach(l => heard = heard :+ l)
  // what the program holds while it is measured
  private var held: Array[Array[Byte]] = null
  private val mb = 1048576.0
  private val native = Set("immix", "commix", "boehm", "none").exists(Os.collector().startsWith)

  override def beforeAll(): Unit = Debug.toLog = false
  override def afterAll(): Unit = {
    Debug.disable()
    Debug.toLog = true
    Debug.lines.reactions -= listening
    held = null
  }

  /** A collection run and done, its sweep too, with none running after it (Commix sweeps beside the program, and the
    * last collection's figure is read between its sweep and the next collection), then the heap as it says it. */
  private def collected(): everyui.debug.DebugHeap = {
    val n = Os.collections()
    System.gc()
    val deadline = System.nanoTime() + 20000000000L
    def done = {
      val c = Os.collections()
      c > n && Os.collectionsDone() >= c
    }
    while (!done && System.nanoTime() < deadline) Abi.eui_test_pump(20.0)
    done shouldBe true
    DebugProbe.heap()
  }

  /** 48 MB in small arrays, as an app holds its data, made and let go of in calls of their own: Scala Native's
    * collectors read the stack conservatively, and a word left in the test's own frame would hold it. */
  private def hold(): Unit = held = Array.fill(750000)(new Array[Byte](64))
  private def letGo(): Unit = held = null

  private def lineOf(reason: String): DebugLine = {
    heard = Nil
    Debug.report()
    Abi.eui_test_pump(50.0)
    heard.find(_.reason == reason).get
  }

  "The heap on Qt" should {
    "say what is committed, what the last collection left and what is in use, each for what it is" in {
      val heap = collected()
      heap.committed should be > 0.0
      heap.cap should be >= heap.committed
      heap.afterGc should be > 0.0
      heap.afterGc should be <= heap.committed
      // Scala Native's collector says nothing in use; the JVM's does
      if (native) heap.used shouldBe -1.0 else heap.used should be > 0.0
    }
    "follow what the program holds after a collection, where the heap committed does not" in {
      val before = collected()
      hold()
      val holding = collected()
      (holding.afterGc - before.afterGc) / mb should be >= 40.0
      holding.committed should be >= holding.afterGc
      letGo()
      val after = collected()
      (holding.afterGc - after.afterGc) / mb should be >= 40.0
      // Scala Native's heap, grown to hold it, is not given back: committed is no measure of what is alive
      if (native) {
        after.committed should be >= holding.committed
        (after.committed - after.afterGc) / mb should be >= 40.0
      }
    }
    "say them in the memory line, with the collections since the start beside the window's" in {
      Debug.enable(DebugCategory.Memory, DebugCategory.Summary)
      lineOf("heap")
      collected()
      val total = DebugProbe.collections()
      val heap = lineOf("heap")
      heap.field("committed") should endWith(" MB")
      heap.field("afterGc") should endWith(" MB")
      heap.field("cap") should endWith(" MB")
      if (native) heap.field("used") shouldBe "?" else heap.field("used") should endWith(" MB")
      heap.field("gc").split(" ").head.toInt should be >= 1
      // a window with none says none, and the collections since the start still
      val quiet = lineOf("heap")
      quiet.field("gc").split(" ").head.toInt shouldBe 0
      val words = quiet.field("gcTotal").split(" ")
      words(0).toDouble should be >= total
      words(1) shouldBe "in"
      words(2).stripSuffix("ms").toDouble should be > 0.0
      // the summary says the heap committed where none is said in use
      val summary = lineOf("summary").field("heap")
      if (native) summary should endWith(" MB committed") else summary should endWith(" MB")
      Debug.disable()
    }
  }
}
