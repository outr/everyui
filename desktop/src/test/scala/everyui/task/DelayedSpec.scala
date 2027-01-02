package everyui.task

import everyui.FxSpec

/** A call to come that can be taken back (`Delayed`), on the desktop's own timers. */
class DelayedSpec extends FxSpec {
  // every call asked for with no more than `seconds` to wait has come: the timers are one thread's, in order
  private def past(seconds: Double): Unit = {
    val done = new java.util.concurrent.CountDownLatch(1)
    fx(everyui.render.Platform.after(seconds, () => done.countDown()))
    done.await(60, java.util.concurrent.TimeUnit.SECONDS) shouldBe true
  }

  // a call an hour off and what it holds, seen weakly: made in a frame of its own, as a running method's locals hold what
  // was put in them until it ends
  private def waiting(): (java.lang.ref.WeakReference[Array[Byte]], () => Unit) = {
    val held = new Array[Byte](1024)
    (new java.lang.ref.WeakReference(held), fx(Delayed(3600.0, () => held(0) = 1)))
  }

  "A delayed call" should {
    "come once, and cancelling it then do nothing" in {
      var ran = 0
      val cancel = fx(Delayed(0.01, () => ran += 1))
      past(0.02)
      fx(ran) shouldBe 1
      fx(cancel())
      past(0.02)
      fx(ran) shouldBe 1
    }

    "never come once it is taken back, however often that is said" in {
      var ran = 0
      val cancel = fx {
        val c = Delayed(0.01, () => ran += 1)
        c()
        c()
        c
      }
      past(0.02)
      fx(cancel())
      fx(ran) shouldBe 0
    }

    "be taken back from within another, and ask for another from within itself" in {
      var said = List.empty[String]
      fx {
        val second = Delayed(0.05, () => said = said :+ "second")
        Delayed(0.01, () => {
          said = said :+ "first"
          second()
          Delayed(0.01, () => said = said :+ "third")
        })
      }
      past(0.02)
      past(0.1)
      fx(said) shouldBe List("first", "third")
    }

    "let go of what it holds as it is taken back, long before it was to come" in {
      val (seen, cancel) = waiting()
      fx(cancel())
      var tries = 0
      while (seen.get != null && tries < 50) {
        System.gc()
        Thread.sleep(20)
        tries += 1
      }
      seen.get shouldBe null
    }
  }
}
