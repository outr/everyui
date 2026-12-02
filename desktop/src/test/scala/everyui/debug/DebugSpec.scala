package everyui.debug

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.component.{Component, Container, TextView}
import everyui.log.NetworkTrace
import everyui.motion.{Keyframe, Track}
import everyui.network.{HttpCall, Network, SocketTrace}
import everyui.task.Frames
import everyui.{FxSpec, ui}

import java.net.InetSocketAddress

/** Debug logging (`Debug`), on the JavaFX desktop: off, it listens to nothing, runs no timer and allocates nothing in
  * the hooks EveryUI calls on every frame, change and post; turned on and off at runtime, by name or by category; and
  * each category says what it is for, naming its owner and its reason: a slow frame with its layout and the change
  * that asked for it, a component left undisposed and a large picture with the path to them, a motion running out of
  * sight with why, the heap, the threads with what each is for, a request and a socket's frames, and the summary. */
class DebugSpec extends FxSpec {
  private var heard: List[DebugLine] = Nil
  private var listening: reactify.reaction.Reaction[DebugLine] = null

  private val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
  server.createContext("/big", (x: HttpExchange) => {
    val body = Array.fill[Byte](600000)('a'.toByte)
    x.sendResponseHeaders(200, body.length.toLong)
    x.getResponseBody.write(body)
    x.close()
  })
  server.start()
  private val base = "http://127.0.0.1:" + server.getAddress.getPort.toString

  override def afterAll(): Unit = {
    fx {
      Debug.disable()
      Debug.toLog = true
      if (listening != null) Debug.lines.reactions -= listening
    }
    server.stop(0)
    super.afterAll()
  }

  /** The lines `f` (on the FX thread) and the turns after it said. */
  private def said(f: => Unit): List[DebugLine] = {
    fx {
      heard = Nil
      if (listening == null) listening = Debug.lines.attach(l => heard = heard :+ l)
    }
    fx(f)
    fx(())
    fx(())
    fx(heard)
  }

  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  "Debug, off" should {
    "listen to nothing and run no timer" in {
      fx {
        Debug.disable()
        Debug.enabled() shouldBe empty
        Debug.any shouldBe false
        Frames.watched shouldBe false
        NetworkTrace.on shouldBe false
        Debug.reportingNow shouldBe false
        Debug.lines.reactions() shouldBe empty
      }
    }
    "allocate nothing in the hooks EveryUI calls" in {
      val box = fx(new Container)
      val hooks = () => {
        var i = 0
        while (i < 200000) {
          if (Debug.perf) Debug.frameBegan()
          if (Debug.any) Debug.frameEnded(16.0, 2.0)
          if (Debug.events) DebugEvents.later()
          if (Debug.events) DebugEvents.after(1.0)
          if (Debug.perf) DebugPerf.because(box, "children changed")
          if (Debug.perf) DebugPerf.placedOne(box, 1.0)
          if (Debug.perf) DebugPerf.measured(1.0)
          if (Debug.memory) DebugMemory.madeOne()
          if (Debug.memory) Debug.held(1 << 20, "a buffer")
          if (NetworkTrace.on) NetworkTrace.heard("request", "GET /", Nil)
          i += 1
        }
      }
      // warmed first, so the JIT has made what it makes; and the least of three runs, as SeamCostSpec counts: a run the
      // JIT compiles or deoptimises in the middle of (on a loaded machine, later than the warm-up) counts the objects it
      // makes then, which the code never makes (3,712 bytes in one landing run, none in the others)
      allocated(hooks())
      val bytes = math.min(allocated(hooks()), math.min(allocated(hooks()), allocated(hooks())))
      info("the hooks, 200,000 times each, off: " + bytes.toString + " bytes allocated")
      bytes should be < 512L
    }
    "allocate nothing more in the work around them: changes, posts, layout and words fitted" in {
      val box = fx {
        val c = new Container
        ui.children += c
        c
      }
      def work(): Unit = {
        var i = 0
        while (i < 200) {
          box.position.left @= (i % 7).toDouble
          everyui.render.Platform.later(() => ())
          i += 1
        }
      }
      allocated(work())
      val off = allocated(work())
      fx(Debug.enable(DebugCategory.Events))
      allocated(work())
      val on = allocated(work())
      fx(Debug.disable())
      allocated(work())
      val offAgain = allocated(work())
      info("200 changes and posts: " + off.toString + " bytes off, " + on.toString + " on, " + offAgain.toString +
        " off again")
      // on, each post is counted by where it came from; off again, the work allocates what it did before
      on should be > off
      offAgain.toDouble should be <= off.toDouble * 1.05 + 1024.0
      fx(box.dispose())
    }
  }

  "Debug's switches" should {
    "turn categories on and off at runtime, by name, by `all`, `idle` and the Var" in {
      fx {
        Debug.disable()
        Debug.enable(DebugCategory.Perf)
        Debug.perf shouldBe true
        Frames.watched shouldBe true
        Debug.reportingNow shouldBe true
        Debug.enableNamed("memory,network,every=2,slowMs=40,largeKb=256")
        Debug.enabled() shouldBe Set(DebugCategory.Perf, DebugCategory.Memory, DebugCategory.Network)
        NetworkTrace.on shouldBe true
        Debug.every shouldBe 2.0
        Debug.slowMs shouldBe 40.0
        Debug.largeBytes shouldBe 256.0 * 1024.0
        Debug.disable(DebugCategory.Perf)
        Debug.perf shouldBe false
        Frames.watched shouldBe false
        // the String overload beside the varargs one is enableNamed
        Debug.enable("threads,every=3")
        Debug.enabled() shouldBe Set(DebugCategory.Memory, DebugCategory.Network, DebugCategory.Threads)
        Debug.every shouldBe 3.0
        Debug.enabled @= Set(DebugCategory.Summary)
        Debug.summary shouldBe true
        Debug.memory shouldBe false
        NetworkTrace.on shouldBe false
        Debug.parse("idle") shouldBe Set(DebugCategory.Events, DebugCategory.Memory, DebugCategory.Threads,
          DebugCategory.Summary)
        Debug.parse("all") shouldBe DebugCategory.values.toSet
        Debug.enableNamed("nonsense")
        Debug.enabled() shouldBe Set(DebugCategory.Summary)
        Debug.disable()
        Debug.any shouldBe false
        Debug.reportingNow shouldBe false
        Debug.every = 5.0
        Debug.slowMs = 50.0
        Debug.largeBytes = 524288.0
      }
    }
    "read what the environment asks for: EVERYUI_DEBUG, the system property, the idle audit's" in {
      System.setProperty("everyui.debug", "perf,threads")
      try everyui.render.DebugProbe.asked() should include("perf,threads")
      finally System.clearProperty("everyui.debug")
    }
    "say each line to the platform's log as `[debug <category>] reason | owner | fields`" in {
      val line = DebugLine(DebugCategory.Perf, "slow frame", "HomeScreen > Column#2", List("ms" -> "84.3"), 0L)
      line.line shouldBe "[debug perf] slow frame | HomeScreen > Column#2 | ms=84.3"
      line.field("ms") shouldBe "84.3"
    }
  }

  "Each category" should {
    "say a slow frame with its layout and what asked for it (perf)" in {
      fx(Debug.toLog = false)
      val panel = fx {
        val c = everyui.component.Column()()
        ui.children += c
        c
      }
      fx(Debug.enable(DebugCategory.Perf))
      val lines = said {
        // a change of children asks for the frame, which runs its layout
        panel.children ++= (1 to 40).map(i => TextView("Line " + i.toString))
        Debug.frameBegan()
        everyui.layout.LayoutPass.flush()
        Debug.frameEnded(80.0, 60.0)
      }
      val slow = lines.find(_.reason == "slow frame").get
      slow.category shouldBe DebugCategory.Perf
      slow.owner should startWith("ui > Container")
      slow.field("cause") shouldBe "children changed"
      slow.field("ms") shouldBe "80.0"
      slow.field("draw") shouldBe "20.0"
      slow.field("placed").toInt should be > 0
      slow.field("heaviest") should include("Container")
      val window = said(Debug.report()).find(_.reason == "frames").get
      window.field("frames") shouldBe "1"
      window.field("causes") should include("children changed of ui > Container")
      fx {
        Debug.disable()
        panel.dispose()
      }
    }
    "say a component taken out and left undisposed, with where it was taken from (memory)" in {
      val (panel, row) = fx {
        val p = new Container
        val r = new Container
        p.children += r
        ui.children += p
        (p, r)
      }
      fx(Debug.enable(DebugCategory.Memory))
      val lines = said(panel.children -= row)
      val suspect = lines.find(_.reason == "undisposed").get
      suspect.owner should startWith("ui > Container")
      suspect.owner should endWith("> Container (taken out)")
      suspect.field("fix") should include("dispose()")
      // one disposed of is no suspect
      said {
        val again = new Container
        panel.children += again
        panel.children -= again
        again.dispose()
      }.filter(_.reason == "undisposed") shouldBe Nil
      fx {
        row.dispose()
        panel.dispose()
      }
    }
    "say the heap, the components by kind and a large picture with what holds it (memory)" in {
      val view = fx(new everyui.component.ImageView())
      val lines = said {
        DebugMemory.decoded(view, 4000.0, 3000.0, "/images/backdrop.jpg")
        Debug.large("string", 2.0e6, "ChatView", "a file as base64")
        Debug.large("string", 10.0, "ChatView", "small: not said")
        Debug.report()
      }
      val picture = lines.find(_.reason == "large picture").get
      picture.owner shouldBe "(detached) > ImageView"
      picture.field("bytes") shouldBe "45.8 MB"
      picture.field("why") should include("4000x3000")
      lines.filter(_.reason == "large string").map(_.owner) shouldBe List("ChatView")
      val heap = lines.find(_.reason == "heap").get
      heap.field("used") should endWith("MB")
      heap.field("cap") should endWith("MB")
      heap.field("gc") should include("ms")
      val components = lines.find(_.reason == "components").get
      components.field("live").toInt should be > 0
      components.field("kinds") should not be empty
      // the ten kinds alive the most are said; the view made here is among those counted
      fx(Component.liveByKind().getOrElse("ImageView", 0)) should be > 0
      fx {
        view.dispose()
        Debug.disable()
      }
    }
    "say a motion set, and one running out of sight with why (events)" in {
      val (clip, inside, outside, hidden) = fx {
        val c = new Container
        c.clipsToBox @= Some(true)
        c.size.width @= 200.0
        c.size.height @= 100.0
        val in = new Container
        in.size.width @= 20.0
        in.size.height @= 20.0
        // scrolled out of the box that clips it
        val out = new Container
        out.size.width @= 20.0
        out.size.height @= 20.0
        out.position.top @= 400.0
        val off = new Container
        off.size.width @= 20.0
        off.size.height @= 20.0
        off.visible @= false
        c.children ++= List(in, out, off)
        ui.children += c
        (c, in, out, off)
      }
      fx(Debug.enable(DebugCategory.Events))
      val spin = List(Track(Track.Rotation, 1.0, List(Keyframe(0.0, 0.0), Keyframe(1.0, 6.283))))
      val set = said {
        inside.motion @= spin
        outside.motion @= spin
        hidden.motion @= spin
      }
      set.count(_.reason == "motion started") shouldBe 3
      set.head.field("tracks") shouldBe "rotation"
      val lines = said(Debug.report())
      // of this spec's three (what other specs left under `ui` may be said beside them): the two out of sight, with why
      val ours = fx(List(inside, outside, hidden).map(c => Debug.owner(c)))
      val unseen = lines.filter(l => l.reason == "motion off-screen" && ours.contains(l.owner))
      unseen.map(_.owner) shouldBe ours.drop(1)
      unseen.head.field("why") should include("which clips it (scrolled out of view)")
      unseen(1).field("why") shouldBe "hidden: itself"
      lines.find(_.reason == "motions").get.field("unseen").toInt should be >= 2
      fx(DebugEvents.hidden(inside)) shouldBe ""
      lines.find(_.reason == "wakeups").get.field("perSecond") should not be empty
      lines.find(_.reason == "frame loop") should not be empty
      val stopped = said(outside.motion @= Nil)
      stopped.map(_.reason) should contain("motion stopped")
      fx {
        Debug.disable()
        clip.dispose()
      }
    }
    "say where timers and posted calls were asked from (events)" in {
      fx(Debug.enable(DebugCategory.Events))
      val lines = said {
        everyui.render.Platform.after(30.0, () => ())
        everyui.render.Platform.later(() => ())
        Debug.report()
      }
      lines.find(_.reason == "timers asked").get.field("by") should include("Spec")
      lines.find(_.reason == "calls posted").get.field("by") should include("Spec")
      fx(Debug.disable())
    }
    "say the threads, each pool with what it is for (threads)" in {
      fx(Debug.enable(DebugCategory.Threads))
      val line = said(Debug.report()).find(_.reason == "threads").get
      line.field("count").toInt should be > 1
      line.field("pools") should include("JavaFX Application Thread x1 (JavaFX's drawing thread)")
      DebugThreads.pool("rapid-12") shouldBe "rapid-*"
      DebugThreads.purpose("rapid-3") shouldBe "rapid's task pool"
      DebugThreads.purpose("spice-curl") should include("spice")
      fx(Debug.disable())
    }
    "say a request with its sizes and time, a large body under memory, and a socket's frames (network)" in {
      fx(Debug.enableNamed("network,memory"))
      fx { heard = Nil }
      // said on the network's thread, and heard on the drawing thread's next turn
      Network.http(HttpCall("GET", base + "/big?token=secret")).sync()
      fx(())
      fx(())
      val lines = fx(heard)
      val request = lines.find(_.reason == "request").get
      request.owner shouldBe "GET " + base + "/big"
      request.field("status") shouldBe "200"
      request.field("got") shouldBe "600000"
      lines.find(_.reason == "large response body").get.owner shouldBe "GET " + base + "/big"
      // a socket's frames, a window at a time
      val ws = new DebugSpec.Socket
      new SocketTrace("ws://example.test/live?token=secret", ws)
      val framed = said {
        ws.opened()
        ws.receive.text @= "x" * 1200
        ws.receive.text @= "y" * 300
        ws.send.text @= "z" * 40
        Debug.report()
      }
      framed.find(_.reason == "socket open").get.owner shouldBe "ws://example.test/live"
      val frames = framed.find(_.reason == "socket frames").get
      frames.field("heard") shouldBe "2"
      frames.field("heardBytes") shouldBe "1500"
      frames.field("largestHeard") shouldBe "1200"
      frames.field("sent") shouldBe "1"
      fx(Debug.disable())
    }
    "say the summary: frames, wakeups, heap, components and threads (summary)" in {
      fx(Debug.enableNamed("summary,events"))
      val line = said(Debug.report()).find(_.reason == "summary").get
      line.fields.map(_._1) shouldBe List("fps", "frames", "wakeups", "heap", "components", "threads")
      line.field("heap") should endWith(" MB")
      fx(Debug.disable())
    }
  }
}

object DebugSpec {
  /** A socket that opens when told, for `SocketTrace` to watch. */
  final class Socket extends spice.http.WebSocket {
    def opened(): Unit = _status @= spice.http.ConnectionStatus.Open
    override def connect(): rapid.Task[spice.http.ConnectionStatus] = rapid.Task.pure(spice.http.ConnectionStatus.Open)
    override def disconnect(): Unit = _status @= spice.http.ConnectionStatus.Closed
  }
}
