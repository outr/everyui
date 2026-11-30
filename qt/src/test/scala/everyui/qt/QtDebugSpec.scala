package everyui.qt

import everyui.debug.{Debug, DebugCategory, DebugLine}
import everyui.render.{DebugProbe, Nodes, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Debug logging (`everyui.debug.Debug`) on the Qt backend, on both editions: the idle audit's categories (`idle`,
  * which `--idleAudit=1` and `EVERYUI_IDLE_AUDIT=1` ask for) say the layer's own count of its loop (frames, timers,
  * effects, posted calls, motions, then its events by what each was for), the handlers per kind of node, the
  * collector's heap with its cap and collections, and the threads by the system's names with what each is for; off,
  * the layer counts nothing. */
class QtDebugSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private var heard: List[DebugLine] = Nil
  private val listening = Debug.lines.attach(l => heard = heard :+ l)
  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]

  override def beforeAll(): Unit = {
    Abi.eui_window(800, 600, 1)
    Debug.toLog = false
  }
  override def afterAll(): Unit = {
    Debug.disable()
    Debug.toLog = true
    Debug.lines.reactions -= listening
    made.foreach(_.dispose())
    Abi.eui_window(0, 0, 0)
  }

  "Debug on Qt" should {
    "count nothing in the layer while it is off" in {
      Debug.disable()
      Debug.any shouldBe false
      Abi.eui_test_pump(200.0)
      Abi.eui_audit_report()
      val box = Nodes.container()
      box.setWidth(100)
      box.setHeight(100)
      box.setBackgroundColor("#ff0000")
      made += box
      QtLayerSpec.rootNode.append(box)
      Abi.eui_test_pump(500.0)
      // the layer's events are counted only while the audit is on: off, the report has its totals and nothing else
      Abi.eui_audit_report().split('\n').toList.filter(_.nonEmpty).drop(1).filter(_.contains(" paint ")) shouldBe Nil
    }
    "say the idle audit's categories: the loop, the handlers, the heap and the threads" in {
      Debug.enableNamed("idle")
      Debug.enabled() shouldBe Set(DebugCategory.Events, DebugCategory.Memory, DebugCategory.Threads,
        DebugCategory.Summary)
      val box = Nodes.container()
      box.setX(200)
      box.setWidth(120)
      box.setHeight(80)
      box.setBackgroundColor("#3366cc")
      made += box
      QtLayerSpec.rootNode.append(box)
      Abi.eui_test_pump(600.0)
      heard = Nil
      Debug.report()
      Abi.eui_test_pump(50.0)
      val loop = heard.filter(_.reason == "platform loop").map(_.field("events"))
      loop.head should include("frames ")
      loop.head should include("motions ")
      loop.head should include("timers ")
      heard.find(_.reason == "handlers").get.field("nodes") should include("pointers ")
      val heap = heard.find(_.reason == "heap").get
      heap.field("used") should endWith("MB")
      heap.field("cap") should endWith("MB")
      heap.field("gc") should include("ms")
      val threads = heard.find(_.reason == "threads").get
      threads.field("count").toInt should be > 0
      DebugProbe.threads().map(_.name).filter(_.nonEmpty) should not be empty
      heard.find(_.reason == "summary").get.field("threads").toInt should be > 0
      Debug.disable()
    }
    "read what the environment asks for" in {
      System.setProperty("everyui.debug", "perf")
      try DebugProbe.asked() should include("perf")
      finally System.clearProperty("everyui.debug")
    }
  }
}
