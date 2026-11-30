package everyui.chat

import everyui.focus.Focus
import everyui.{FxSpec, LeakPaths, ui}
import reactify.*

import java.lang.ref.WeakReference

/** A conversation shown in a `ChatView` and left for another, as an app's chat screen does when the person changes
  * conversation, leaves nothing of the view behind: its entries (which live on, the app's) hold none of its rows,
  * bubbles or spinners, and neither does anything else that lives on. The chat soak found a view's worth of memory
  * kept at every change (`--demo=chatsoak`: about 350 KB a change on the Qt backend, until a 64 MB heap was full). */
class ChatViewDisposeSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val coder = Participant("agent-coder", "Coder")

  "A ChatView taken apart" should {
    "leave nothing of itself held by its conversation or anything else" in {
      val text = "Here is the fix, with a spec:\n\n- one\n- two\n\n```scala\nval x = 1\n```\n"
      val done = ChatEntry.activity("done", "Ran the test suite", ActivityStatus.Succeeded,
        Some(ChatEntry.textDetails("sbt test", "[info] 412 tests passed")), Some(1790000016000L))
      done.expanded @= true
      val entries: Var[Vector[ChatEntry]] = Var((0 until 12).toVector.map { i =>
        if (i % 2 == 0) ChatEntry.message("y" + i.toString, ada, self = true, "And the Android side?", Some(1790000000000L + i * 1000L))
        else ChatEntry.message("c" + i.toString, coder, self = false, text, Some(1790000000000L + i * 1000L))
      } ++ Vector(
        ChatEntry.activity("run", "Running the tests", ActivityStatus.Running, time = Some(1790000015000L)),
        done,
        ChatEntry.message("live", coder, self = false, "Still writ", Some(1790000020000L), streaming = true)))
      entries().collectFirst { case m: ChatEntry.Message if m.id == "c1" => m }
        .foreach(_.reactions @= List(ChatReaction("\ud83d\udc4d", 1, mine = true, List("Ada"))))
      def show(): ChatView = fx {
        val v = new ChatView(entries)
        v.size.width @= 900.0
        v.size.height @= 700.0
        ui.children.clear()
        ui.children += v
        v
      }
      val held = (0 until 6).toList.map { _ =>
        val v = show()
        eventually(v.transcript.list.rows.nonEmpty) shouldBe true
        Thread.sleep(300L)
        fx {
          ui.children -= v
          v.dispose()
        }
        new WeakReference(v)
      }
      val last = show()
      def count = held.count(_.get() != null)
      // in a window, whose pulse empties JavaFX's list of the nodes changed in the scene, which a scene once in a
      // window keeps until then (FxSpec.onStage): a pulse asked for, then a collection, until none is held. The bound
      // is FxSpec's, for what never comes: on a busy machine five seconds passed with the views let go and the pulse
      // that let them go not yet come before the last collection (all six still held, nothing holding them)
      onStage()
      try {
        val until = System.currentTimeMillis() + 10000L
        while (count > 0 && System.currentTimeMillis() < until) {
          fx(javafx.application.Platform.requestNextPulse())
          fx(())
          System.gc()
          Thread.sleep(50L)
        }
        if (count > 0) LeakPaths.find(held.flatMap(r => Option(r.get()))).foreach(p => info("held: " + p))
        count shouldBe 0
      } finally {
        fx {
          ui.children.clear()
          last.dispose()
          Focus.focused @= None
        }
        offStage()
      }
    }
  }
}
