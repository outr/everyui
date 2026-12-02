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
  * the layer counts nothing. The memory line counts the collections of its window (forced here) with their time and the
  * longest, and a slow frame a collection ran in says it (`gc=1 in <ms>ms`), Scala Native's collector and the JVM's
  * alike. */
class QtDebugSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private var heard: List[DebugLine] = Nil
  private val listening = Debug.lines.attach(l => heard = heard :+ l)
  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    Debug.toLog = false
  }
  override def afterAll(): Unit = {
    Debug.disable()
    Debug.toLog = true
    Debug.lines.reactions -= listening
    made.foreach(_.dispose())
    // the report timer Debug asked for as it was last turned on (`every`, 5 s) run out here, off: the loop pumped
    // until no timer of the program's waits, so none fires in a spec after this one (QtIdleSpec counted it in its quiet
    // seconds)
    val waits = "timers waiting ([0-9]+)".r
    val until = System.nanoTime() + ((Debug.every + 1.0) * 1e9).toLong
    while (waits.findFirstMatchIn(Host.census).exists(_.group(1) != "0") && System.nanoTime() < until)
      Abi.eui_test_pump(50.0)
    Abi.eui_window(0L, 0, 0, 0)
  }

  // a `gc` field's collections and their ms: `<n> in <ms>ms`
  private def collected(field: String): (Int, Double) = {
    val words = field.split(" ")
    (words(0).toInt, words(2).stripSuffix("ms").toDouble)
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
      // in use where the collector says it (the JVM's; Scala Native's collectors say none), committed always
      if (Set("immix", "commix", "boehm").exists(Os.collector().startsWith)) heap.field("used") shouldBe "?"
      else heap.field("used") should endWith("MB")
      heap.field("committed") should endWith("MB")
      heap.field("cap") should endWith("MB")
      heap.field("gc") should include("ms")
      val threads = heard.find(_.reason == "threads").get
      threads.field("count").toInt should be > 0
      DebugProbe.threads().map(_.name).filter(_.nonEmpty) should not be empty
      heard.find(_.reason == "summary").get.field("threads").toInt should be > 0
      Debug.disable()
    }
    "count the collections in the memory line, with their time and the longest" in {
      Debug.enable(DebugCategory.Memory)
      Debug.report()
      val before = DebugProbe.collectedMs()
      // garbage, collected three times over
      var made = 0
      (1 to 3).foreach { _ =>
        made += Array.fill(100000)(new Array[Byte](64)).length
        System.gc()
      }
      made shouldBe 300000
      // Commix adds a collection's time as its sweep, beside the program, is done
      val deadline = System.nanoTime() + 5000000000L
      while (DebugProbe.collectedMs() <= before && System.nanoTime() < deadline) Abi.eui_test_pump(20.0)
      heard = Nil
      Debug.report()
      Abi.eui_test_pump(50.0)
      val heap = heard.find(_.reason == "heap").get
      val (count, ms) = collected(heap.field("gc"))
      count should be >= 3
      ms should be > 0.0
      heap.field("longest").stripSuffix("ms").toDouble should be > 0.0
      // and none in a window with none
      heard = Nil
      Debug.report()
      Abi.eui_test_pump(50.0)
      collected(heard.find(_.reason == "heap").get.field("gc"))._1 shouldBe 0
      Debug.disable()
    }
    "say a slow frame a collection held, with the collection" in {
      Debug.enable(DebugCategory.Perf)
      heard = Nil
      Debug.frameBegan()
      System.gc()
      Debug.frameEnded(80.0, 1.0)
      Debug.frameBegan()
      Debug.frameEnded(80.0, 1.0)
      Debug.report()
      Abi.eui_test_pump(50.0)
      val slow = heard.filter(_.reason == "slow frame")
      slow.size shouldBe 2
      // counted as its marking ends: its time may come with the next look (Commix's, as its sweep is done)
      slow.head.field("gc").split(" ").head shouldBe "1"
      slow(1).field("gc") shouldBe ""
      heard.find(_.reason == "frames").get.field("gc") should startWith("1 frames, ")
      Debug.disable()
    }
    "read what the environment asks for" in {
      System.setProperty("everyui.debug", "perf")
      try DebugProbe.asked() should include("perf")
      finally System.clearProperty("everyui.debug")
    }
  }
}
