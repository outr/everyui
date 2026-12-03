package everyui.qt

import everyui.debug.Debug
import everyui.render.{Nodes, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a window at rest allocates, as the JDK counts every thread's allocation (the JVM's edition: Scala Native counts
  * none), over two seconds of its loop run here (`eui_test_pump`): a window of boxes and words with nothing moving
  * allocates next to nothing, debug logging on (perf, memory and summary, as an app turns it on) adds nothing while no
  * report is due, and a report of the three costs a bounded amount (about 115 KB; the summary's count of threads read
  * every thread's stat and status from /proc, 750 KB a report, every five seconds). Bytes, never the clock: garbage at rest fills the
  * heap until a collection, which on a machine short of memory reads the heap back from swap (DESIGN.md). */
class QtIdleAllocSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]

  // each thread's count after the last `allocated`, the threads that allocated in it named with their bytes
  private var byThread = ""

  /** The bytes every thread allocated while `f` ran; `byThread` says which threads, and how much each (the calling
    * thread's with the few KB of the count itself). A full run of the specs once counted 35 KB here, which this names. */
  private def allocated(f: => Unit): Long = {
    def counts: Map[Long, Long] = {
      val ids = bean.getAllThreadIds
      ids.zip(bean.getThreadAllocatedBytes(ids)).toMap
    }
    val each = counts
    val before = bean.getTotalThreadAllocatedBytes
    f
    val total = bean.getTotalThreadAllocatedBytes - before
    val grew = counts.map { case (id, now) => id -> (now - each.getOrElse(id, 0L)) }.filter(_._2 > 0L)
    byThread = grew.toList.sortBy(-_._2).map { case (id, b) =>
      Option(bean.getThreadInfo(id)).map(_.getThreadName).getOrElse("thread " + id.toString) + " " + b.toString
    }.mkString(", ")
    total
  }

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    Debug.toLog = false
    (0 until 12).foreach { i =>
      val row = Nodes.container()
      row.setY(10.0 + i * 40.0)
      row.setX(10.0)
      row.setWidth(600.0)
      row.setHeight(36.0)
      row.setBackgroundColor("#203040")
      val words = Nodes.text()
      words.setText("A message at rest, number " + i.toString)
      row.append(words)
      made += words
      made += row
      QtLayerSpec.rootNode.append(row)
    }
    // the loop's own first turns, its classes loaded and compiled
    Abi.eui_test_pump(2000.0)
  }
  override def afterAll(): Unit = {
    Debug.disable()
    Debug.toLog = true
    made.foreach(_.dispose())
    Abi.eui_window(0L, 0, 0, 0)
  }

  "A window at rest" should {
    "allocate next to nothing over two seconds" in {
      val bytes = allocated(Abi.eui_test_pump(2000.0))
      info(bytes.toString + " bytes (" + byThread + ")")
      withClue("by thread: " + byThread + "\n") { bytes should be < 16L * 1024L }
    }
    "allocate no more with debug logging on, and a bounded amount for a report" in {
      Debug.enableNamed("perf,memory,summary")
      Abi.eui_test_pump(200.0)
      val resting = allocated(Abi.eui_test_pump(2000.0))
      val restingBy = byThread
      // a report after its first, which loads what it reads with
      Debug.report()
      val report = allocated(Debug.report())
      info(resting.toString + " bytes at rest (" + restingBy + "), " + report.toString + " for a report")
      withClue("by thread: " + restingBy + "\n") { resting should be < 16L * 1024L }
      report should be < 256L * 1024L
      Debug.disable()
    }
  }
}
