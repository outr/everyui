package everyui.qt

import everyui.Window
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** Reactions run in the window that attached them (`Window.reactionsInWindows`, which the launcher turns on), on Qt:
  * two windows sharing a value, a change made in one runs both windows' reactions, each with its own window as
  * `Window.current`; the same for a channel, `changes` and `once`, a value worked out from the shared one, and a change
  * made on another thread (a socket's). With no window acting a reaction is plain. On both editions; WindowReactionsSpec
  * has the JavaFX desktop's, and the cost. */
class QtWindowReactionsSpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterAll {
  QtLayerSpec.started

  private var wa: Window = null
  private var wb: Window = null
  private var root: Long = 0L

  private def pump(ms: Double = 60.0): Unit = Abi.eui_test_pump(ms)

  override def beforeAll(): Unit = OnQtThread.run {
    wa = Window.all.head
    QtDesktop.content = () => ()
    wb = QtDesktop.opened("/b")
    root = QtWindow.of(wb).root
    Window.reactionsInWindows(true)
  }

  override def afterAll(): Unit = OnQtThread.run {
    Window.reactionsInWindows(false)
    wb.close()
    // let go of by the layer before the spec ends, so nothing of it is left to the spec after this one
    val end = System.nanoTime() + 10000000000L
    def gone: Boolean = {
      val at = new Array[Int](5)
      Abi.eui_window_geometry(root, at)
      at.forall(_ == 0)
    }
    while (!gone && System.nanoTime() < end) pump(20.0)
    pump(200.0)
    QtDesktop.content = () => ()
  }

  "A reaction attached in a window" should {
    "run in it, whichever window changed the value, the one acting left as it was" in OnQtThread.run {
      val shared = Var(0)
      var heard: List[(String, Int, Window)] = Nil
      wa.within(shared.attach(i => heard = heard :+ (("a", i, Window.current))))
      wb.within(shared.attach(i => heard = heard :+ (("b", i, Window.current))))
      wb.within(shared @= 1)
      val after = wb.within(Window.current)
      wa.within(shared @= 2)
      heard shouldBe List(("a", 1, wa), ("b", 1, wb), ("a", 2, wa), ("b", 2, wb))
      after shouldBe wb
    }

    "do so for a channel, `changes` and `once`" in OnQtThread.run {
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
      heard shouldBe List("first in " + wa.number, "once first in " + wb.number, "second in " + wa.number,
        "changed 0>3 in " + wb.number)
    }

    "work a value out again in the window it was first worked out in" in OnQtThread.run {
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
      worked shouldBe List((2, wb), (10, wb))
      heard shouldBe List((10, wa))
    }

    "run in it where the change is made on another thread, that thread's window its own again after" in {
      val shared = Var(0)
      val events = Channel[Int]
      var heard: List[(String, Int, Window)] = Nil
      val acting = OnQtThread.run {
        wa.within(shared.attach(i => heard = heard :+ (("a", i, Window.current))))
        wb.within(shared.attach(i => heard = heard :+ (("b", i, Window.current))))
        wb.within(events.attach(i => heard = heard :+ (("event", i, Window.current))))
        Window.asked
      }
      var afterwards: Window = null
      val socket = new Thread(() => {
        shared @= 7
        events @= 8
        afterwards = Window.asked
      }, "spec-socket")
      socket.start()
      socket.join(10000L)
      heard shouldBe List(("a", 7, wa), ("b", 7, wb), ("event", 8, wb))
      afterwards shouldBe acting
      OnQtThread.run(Window.asked) shouldBe acting
    }

    "keep nothing where no window acts" in OnQtThread.run {
      val v = Var(1)
      Window.within(null: Window)(v.attach(_ => ())) shouldBe a[reactify.reaction.FunctionReaction[?]]
      wa.within(v.attach(_ => ())) shouldBe a[reactify.reaction.ContextReaction[?]]
    }
  }
}
