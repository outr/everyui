package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.util.concurrent.{CountDownLatch, TimeUnit}

/** What a notification passes as it is posted (`NoticeGate`): not one whose person signed out, nor one that came before
  * all were closed, though its picture was still being fetched; and a close waits for the one being posted. */
class NoticeGateSpec extends AnyWordSpec with Matchers {
  "A notification" should {
    "be posted while it is wanted, and be said not to have been where it is not" in {
      val gate = new NoticeGate
      var posted = 0
      gate.pass(gate.now, wanted = true) { posted += 1 } shouldBe true
      gate.pass(gate.now, wanted = false) { posted += 1 } shouldBe false
      posted shouldBe 1
    }
    "not be posted once all were closed since it came, and one that came after is" in {
      val gate = new NoticeGate
      var posted = List.empty[String]
      val before = gate.now
      gate.close(())
      gate.pass(before) { posted :+= "before" } shouldBe false
      gate.pass(gate.now) { posted :+= "after" } shouldBe true
      posted shouldBe List("after")
    }
    "not be posted once the person here signed out since it came, which is counted apart" in {
      val gate = new NoticeGate
      var posted = 0
      val before = gate.now
      gate.close(())
      gate.departures shouldBe 0
      gate.leave(())
      gate.departures shouldBe 1
      gate.pass(before) { posted += 1 } shouldBe false
      posted shouldBe 0
    }
  }

  "A close" should {
    "wait for the one being posted, so it takes that away too" in {
      val gate = new NoticeGate
      val posting = new CountDownLatch(1)
      val go = new CountDownLatch(1)
      val order = new java.util.concurrent.ConcurrentLinkedQueue[String]
      val poster = new Thread(() => {
        gate.pass(gate.now) {
          posting.countDown()
          go.await()
          order.add("posted")
        }
        ()
      })
      val closer = new Thread(() => gate.close { order.add("closed"); () })
      poster.start()
      posting.await(60, TimeUnit.SECONDS) shouldBe true
      closer.start()
      // held at the gate, not merely not begun
      while (closer.getState != Thread.State.BLOCKED && closer.isAlive) Thread.onSpinWait()
      go.countDown()
      poster.join()
      closer.join()
      order.toArray.toList shouldBe List("posted", "closed")
    }
  }
}
