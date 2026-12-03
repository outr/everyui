package everyui.window

import everyui.{FxSpec, Window}
import everyui.desktop.Desktop
import reactify.*

/** Reactions run in the window that attached them (`Window.reactionsInWindows`, which the desktop's launchers turn on):
  * two windows sharing a value, a change made in one runs both windows' reactions, each with its own window as
  * `Window.current`, and the one acting is the same after; the same for a channel, `changes` and `once`, a value worked
  * out from the shared one, and a change made on another thread (a socket's). With no window acting a reaction is
  * plain, and costs what it did; where the app has one window (every platform but the desktop) nothing is captured. */
class WindowReactionsSpec extends FxSpec {
  private var wa: Window = null
  private var wb: Window = null

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      javafx.application.Platform.setImplicitExit(false)
      wa = Window.current
      wa.root
      Desktop.content = () => ()
      wb = Desktop.opened("/b")
      Window.reactionsInWindows(true)
    }
  }

  override def afterAll(): Unit = {
    fx {
      Window.reactionsInWindows(false)
      wb.close()
    }
    eventually(!wb.isOpen)
    super.afterAll()
  }

  "A reaction attached in a window" should {
    "run in it, whichever window changed the value, the one acting left as it was" in {
      val (heard, after) = fx {
        val shared = Var(0)
        var heard: List[(String, Int, Window)] = Nil
        wa.within(shared.attach(i => heard = heard :+ (("a", i, Window.current))))
        wb.within(shared.attach(i => heard = heard :+ (("b", i, Window.current))))
        wb.within(shared @= 1)
        val after = wb.within(Window.current)
        wa.within(shared @= 2)
        (heard, after)
      }
      heard shouldBe List(("a", 1, wa), ("b", 1, wb), ("a", 2, wa), ("b", 2, wb))
      after shouldBe wb
    }

    "do so for a channel, `changes` and `once`" in {
      val heard = fx {
        val events = Channel[String]
        val shared = Var(0)
        var heard: List[String] = Nil
        wa.within(events.attach(e => heard = heard :+ (e + " in " + Window.current.number)))
        wb.within(events.once(e => heard = heard :+ ("once " + e + " in " + Window.current.number)))
        wb.within(shared.changes((x, y) => heard = heard :+ ("changed " + x + ">" + y + " in " + Window.current.number)))
        wa.within {
          events @= "first"
          events @= "second"
          shared @= 3
        }
        heard
      }
      heard shouldBe List("first in " + wa.number, "once first in " + wb.number, "second in " + wa.number,
        "changed 0>3 in " + wb.number)
    }

    "work a value out again in the window it was first worked out in" in {
      val (worked, heard) = fx {
        val shared = Var(1)
        var worked: List[(Int, Window)] = Nil
        val doubled = wb.within(Val {
          val n = shared() * 2
          worked = worked :+ ((n, Window.current))
          n
        })
        var heard: List[(Int, Window)] = Nil
        wa.within(doubled.attach(n => heard = heard :+ ((n, Window.current))))
        wa.within(shared @= 5)
        (worked, heard)
      }
      worked shouldBe List((2, wb), (10, wb))
      heard shouldBe List((10, wa))
    }

    "run in it where the change is made on another thread, that thread's window its own again after" in {
      val shared = Var(0)
      val events = Channel[Int]
      var heard: List[(String, Int, Window)] = Nil
      fx {
        wa.within(shared.attach(i => heard.synchronized { heard = heard :+ (("a", i, Window.current)) }))
        wb.within(shared.attach(i => heard.synchronized { heard = heard :+ (("b", i, Window.current)) }))
        wb.within(events.attach(i => heard.synchronized { heard = heard :+ (("event", i, Window.current)) }))
      }
      val acting = fx(Window.asked)
      var afterwards: Window = null
      val socket = new Thread(() => {
        shared @= 7
        events @= 8
        afterwards = Window.asked
      }, "spec-socket")
      socket.start()
      socket.join(10000L)
      heard shouldBe List(("a", 7, wa), ("b", 7, wb), ("event", 8, wb))
      // that thread's own window none again, and the drawing thread's acting untouched
      afterwards shouldBe acting
      fx(Window.asked) shouldBe acting
    }

    "keep nothing where no window acts, and cost what a plain reaction costs" in {
      val (kept, plain, captured) = fx {
        val v = Var(1)
        val f = (_: Int) => ()
        val kept = Window.within(null: Window)(v.attach(f))
        v.reactions -= kept
        val bean = java.lang.management.ManagementFactory.getThreadMXBean
          .asInstanceOf[com.sun.management.ThreadMXBean]
        def once(): Long = {
          val before = bean.getCurrentThreadAllocatedBytes
          var i = 0
          while (i < 20000) {
            val r = v.attach(f)
            v @= 1 + (i & 1)
            v.reactions -= r
            i += 1
          }
          bean.getCurrentThreadAllocatedBytes - before
        }
        def off(): Long = {
          Window.reactionsInWindows(false)
          try once() finally Window.reactionsInWindows(true)
        }
        // Each way measured in turn until both read as they did the turn before: what the loop allocates depends on how
        // far the JIT has compiled it (64 bytes a turn under C1 alone, 48 under C2 alone, 24 once C2 has inlined
        // reactify's calls and taken their short-lived objects away), so a way measured while a compile was still to
        // come read more than the other measured after it (504,576 bytes against 480,000 once in a loaded run, the
        // way with no window acting measured first). Read alike, both are what the same compiled code makes.
        var none = Window.within(null: Window)(once())
        var offs = off()
        var settled = false
        var turns = 0
        while (!settled && turns < 200) {
          val n = Window.within(null: Window)(once())
          val o = off()
          settled = n == none && o == offs
          none = n
          offs = o
          turns += 1
        }
        info("20,000 attached, fired and taken out: " + none + " bytes with no window acting, " + offs +
          " with nothing installed, read alike " + (if (settled) "after " + turns + " turns" else "never in 200 turns"))
        (kept, settled && none <= offs, v.attach(f))
      }
      kept shouldBe a[reactify.reaction.FunctionReaction[?]]
      plain shouldBe true
      captured shouldBe a[reactify.reaction.ContextReaction[?]]
    }
  }
}
