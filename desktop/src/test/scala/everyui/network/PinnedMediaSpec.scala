package everyui.network

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a pinned origin is refused where a platform can hold a server to a key for its calls, its sockets and its pictures
  * but not for its player (`PinnedOrigins.heldMedia`, as in an Apple app built without VLCKit): the video alone. */
class PinnedMediaSpec extends AnyWordSpec with Matchers {
  private val here = "https://192.168.1.20:8443/film.m3u8"
  private val elsewhere = "https://example.com/film.m3u8"

  private def pinned(held: Boolean, media: Boolean): PinnedOrigins = {
    val all = new PinnedOrigins
    all @= List(PinnedOrigin("https://192.168.1.20:8443", List("A" * 43)))
    all.held = held
    all.heldMedia = media
    all
  }

  "A pinned origin" should {
    "have everything asked of it where the player can be held to a key too, as it is unless a backend says otherwise" in {
      (new PinnedOrigins).heldMedia shouldBe true
      val all = pinned(held = true, media = true)
      all.unpinnable(here) shouldBe false
      all.refuses(here) shouldBe false
    }
    "have only its videos refused where the player cannot" in {
      val all = pinned(held = true, media = false)
      all.unpinnable(here) shouldBe false
      all.refuses(here) shouldBe true
    }
    "have both refused where nothing can be pinned, whatever is said of the player" in {
      List(true, false).foreach { media =>
        val all = pinned(held = false, media = media)
        all.unpinnable(here) shouldBe true
        all.refuses(here) shouldBe true
      }
    }
    "leave every other address alone" in {
      for (held <- List(true, false); media <- List(true, false)) {
        val all = pinned(held, media)
        all.unpinnable(elsewhere) shouldBe false
        all.refuses(elsewhere) shouldBe false
      }
    }
  }
}
