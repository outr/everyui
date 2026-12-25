package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Whether pictures reach a surface a player was moved to (`SurfaceWatch`): one that played on into a view that stayed
  * black said it was rendering all the while, and nobody noticed. */
class SurfaceWatchSpec extends AnyWordSpec with Matchers {
  import SurfaceWatch.{Again, Dark, Done}

  // a player on its second surface, the looks begun
  private def moved(stamp: Long = 0L): SurfaceWatch = {
    val watch = new SurfaceWatch
    watch.moved(0L, drawn = false)
    watch.moved(stamp, drawn = true)
    watch.begin() shouldBe true
    watch
  }

  private def looks(watch: SurfaceWatch, count: Int, playing: Boolean = true, shown: Boolean = true,
                    stamp: Long = 0L): List[String] = List.fill(count)(watch.look(playing, shown, stamp))

  "A surface given to a player" should {
    "not be looked at when it is the first: a video opening" in {
      val watch = new SurfaceWatch
      watch.moved(0L, drawn = false)
      watch.begin() shouldBe false
    }
    "be looked at when something was drawn before it, or it is not the first" in {
      val turned = new SurfaceWatch
      turned.moved(0L, drawn = true)
      turned.begin() shouldBe true
      val second = new SurfaceWatch
      second.moved(0L, drawn = false)
      second.moved(0L, drawn = false)
      second.begin() shouldBe true
    }
    "be looked at by one round of looks at a time" in {
      moved().begin() shouldBe false
    }
  }

  "A video playing in sight" should {
    "be looked at no more once a picture has arrived" in {
      val watch = moved()
      watch.rendered()
      looks(watch, 2) shouldBe List(Again, Again)
      watch.look(playing = true, shown = true, stamp = 7L) shouldBe Done
      watch.begin() shouldBe false
    }
    "be dark, once, when the player says it rendered and nothing arrived" in {
      val watch = moved()
      watch.rendered()
      looks(watch, SurfaceWatch.Handed) shouldBe List.fill(SurfaceWatch.Handed - 1)(Again) :+ Dark
      watch.begin() shouldBe false
      watch.look(playing = true, shown = true, stamp = 0L) shouldBe Done
    }
    "be given longer where the player has not said it rendered" in {
      looks(moved(), SurfaceWatch.Unsaid) shouldBe List.fill(SurfaceWatch.Unsaid - 1)(Again) :+ Dark
    }
    "be dark on a surface put back that still holds its last picture and gets no other" in {
      val watch = moved(stamp = 5L)
      looks(watch, SurfaceWatch.Unsaid, stamp = 5L).last shouldBe Dark
    }
    "be looked at afresh for another surface given meanwhile" in {
      val watch = moved()
      watch.rendered()
      looks(watch, SurfaceWatch.Handed - 1)
      watch.moved(0L, drawn = true)
      watch.begin() shouldBe false
      watch.rendered()
      looks(watch, SurfaceWatch.Handed - 1).toSet shouldBe Set(Again)
    }
  }

  "A video not to be judged" should {
    "be left alone while paused, and looked at from the start once it plays" in {
      val watch = moved()
      watch.rendered()
      looks(watch, SurfaceWatch.Handed - 1)
      watch.look(playing = false, shown = true, stamp = 0L) shouldBe Done
      watch.begin() shouldBe true
      looks(watch, SurfaceWatch.Handed) shouldBe List.fill(SurfaceWatch.Handed - 1)(Again) :+ Dark
    }
    "be waited for while out of sight, however long" in {
      val watch = moved()
      watch.rendered()
      looks(watch, SurfaceWatch.Handed - 1)
      looks(watch, 100, shown = false).toSet shouldBe Set(Again)
      watch.look(playing = true, shown = true, stamp = 0L) shouldBe Again
    }
  }
}
