package everyui

/** FxSpec's waiting (`eventually` is ten seconds of it): its bound is waiting this process did, not the clock. A spell
  * in which the process does not run (here a look held up 1.5 s, as a stopped process, a collection or pages read back
  * from swap hold up every thread) is not counted, so the bound does not run out in it and leave one look, made at
  * once, before what is waited for has run again; what never comes still ends it. */
class WaitingSpec extends FxSpec {
  "Waiting" should {
    "not count a spell in which the process did not run" in {
      val started = System.nanoTime()
      var looks = 0
      // what is waited for comes 200 ms after the stall, which outlasts the whole bound
      val got = waiting(1000L, 10L) {
        looks += 1
        if (looks == 2) Thread.sleep(1500L)
        (System.nanoTime() - started) / 1000000L > 1700L
      }
      got shouldBe true
    }
    "still end for what never comes, after its bound" in {
      val started = System.nanoTime()
      waiting(300L, 10L)(false) shouldBe false
      ((System.nanoTime() - started) / 1000000L) should be >= 300L
    }
  }
}
