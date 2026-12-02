package everyui.seam

import everyui.FxSpec
import everyui.theme.{FocusLook, Theme}

/** What the looks and presentation of Seam Phase 2 cost an app that sets none of them: what a kind asks of them as it
  * is made (whether the focus look glows, how much a card grows) allocates nothing, so a kind adds nothing to what it
  * draws until the app asks. */
class LookCostSpec extends FxSpec {
  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  "The Phase 2 looks, with nothing set" should {
    "allocate nothing as they are asked, 200,000 times each" in {
      var sum = 0.0
      val asks: List[(String, () => Unit)] = List(
        "whether the focus look glows" -> (() => if (!FocusLook.glowing) sum += 1.0),
        "whether a card grows" -> (() => if (Theme.focusLook().grow.isEmpty) sum += 1.0),
        "whether the ring is set off" -> (() => if (!FocusLook.offset) sum += 1.0))
      asks.foreach { case (name, ask) =>
        def asked(): Unit = {
          var i = 0
          while (i < 200000) {
            ask()
            i += 1
          }
        }
        // warmed first, and the least of three runs, as SeamCostSpec does
        allocated(asked())
        val bytes = math.min(allocated(asked()), math.min(allocated(asked()), allocated(asked())))
        info(name + ", asked 200,000 times: " + bytes.toString + " bytes allocated")
        withClue(name + ": ")(bytes should be < 512L)
      }
      sum should be > 0.0
    }
  }
}
