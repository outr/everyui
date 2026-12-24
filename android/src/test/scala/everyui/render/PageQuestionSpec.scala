package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A thread of the engine's asking the main one of a navigation (PageQuestion): its answer, and what stands for one. */
class PageQuestionSpec extends AnyWordSpec with Matchers {
  "PageQuestion" should {
    "answer what was said on the other thread" in {
      def onAnother(f: () => Unit): Unit = {
        val thread = new Thread(() => f())
        thread.setDaemon(true)
        thread.start()
      }
      new PageQuestion(onAnother, 60.0).answered(() => true) should be(true)
      new PageQuestion(onAnother, 60.0).answered(() => false) should be(false)
    }
    "stop the navigation where nothing answers, and not ask after" in {
      var turn: () => Unit = () => ()
      var asked = 0
      new PageQuestion(f => turn = f, 0.0).answered { () => asked += 1; false } should be(true)
      turn()
      asked should be(0)
    }
    "stop the navigation where the asking throws" in {
      def here(f: () => Unit): Unit = try f() catch { case _: IllegalStateException => () }
      new PageQuestion(here, 60.0).answered(() => throw new IllegalStateException("no")) should be(true)
    }
  }
}
