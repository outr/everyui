package everyui.network

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Which addresses are on a pinned origin (`OriginAddress`, `PinnedOrigins`): the scheme, the host and the port the same,
  * however they are written, and nothing that only looks alike. */
class PinnedOriginsSpec extends AnyWordSpec with Matchers {
  private val plain = "A" * 43

  private def pinned(origins: String*): PinnedOrigins = {
    val all = new PinnedOrigins
    all @= origins.toList.map(o => PinnedOrigin(o, List(plain)))
    all
  }

  "An address" should {
    val home = pinned("https://192.168.1.20:8443")
    "be on the origin whatever its path, its query and its scheme's case" in {
      List("https://192.168.1.20:8443", "https://192.168.1.20:8443/", "HTTPS://192.168.1.20:8443/a/b.ts?c=d#e",
        "https://192.168.1.20:8443?x", "https://192.168.1.20:8443#x", " https://192.168.1.20:8443/a ",
        "https://192.168.1.20:08443/", "wss://192.168.1.20:8443/socket").foreach { url =>
        withClue(url)(home.address(url) shouldBe Some("https://192.168.1.20:8443"))
      }
    }
    "not be on it by how it begins, by a user's name, or at another port or scheme" in {
      List("https://192.168.1.2:8443/", "https://192.168.1.200:8443/", "https://192.168.1.20:84430/",
        "https://192.168.1.20:844/", "https://192.168.1.20/", "https://192.168.1.20:443/", "http://192.168.1.20:8443/",
        "ws://192.168.1.20:8443/", "https://192.168.1.20:8443.evil.example/", "https://192.168.1.20:8443@evil.example/",
        "https://192.168.1.20@evil.example:8443/", "https://evil.example/https://192.168.1.20:8443/",
        "https://evil.example\\@192.168.1.20:8443/", "https://evil.example?@192.168.1.20:8443/",
        "https://evil.example#@192.168.1.20:8443/", "https://192.168.1.20:8443:1/", "/a", "", "file:///a").foreach { url =>
        withClue(url)(home.address(url) shouldBe None)
      }
    }
    "be on it with a user's name before the host, which is where it goes" in {
      home.address("https://somebody:secret@192.168.1.20:8443/") shouldBe Some("https://192.168.1.20:8443")
    }
    "have 443 for the port it does not say, and its host in either case" in {
      val named = pinned("https://Media.Local")
      List("https://media.local/a", "https://MEDIA.LOCAL:443/a", "https://media.local:/a").foreach { url =>
        withClue(url)(named.address(url) shouldBe Some("https://media.local:443"))
      }
      named.address("https://media.local:8443/a") shouldBe None
      named.address("https://media.local.evil.example/a") shouldBe None
    }
    "be the same however an IPv6 host is written" in {
      val six = pinned("https://[FE80::1]:8443")
      List("https://[fe80::1]:8443/a", "https://[fe80:0:0:0:0:0:0:1]:8443/", "https://[fe80:0000::0001]:8443/")
        .foreach(url => withClue(url)(six.address(url).nonEmpty shouldBe true))
      List("https://[fe80::2]:8443/", "https://[fe80::1]/", "https://[fe80::1/", "https://[fe80::1::]:8443/",
        "https://[fe80:1]:8443/", "https://[1:fe80::1]:8443/").foreach { url =>
        withClue(url)(six.address(url) shouldBe None)
      }
    }
    "be what OkHttp connects to" in {
      List("https://192.168.1.20:8443/a", "https://192.168.1.20@evil.example/", "https://evil.example\\@192.168.1.20:8443/",
        "https://MEDIA.local/", "https://[FE80:0::1]:8443/", "https://user@media.local:443/").foreach { url =>
        withClue(url)(PinnedClients.address(okhttp3.HttpUrl.parse(url)) shouldBe OriginAddress.of(url))
      }
    }
  }

  "The origins" should {
    "refuse one that is not https, or more than an origin, and keep those there were" in {
      val all = pinned("https://192.168.1.20:8443")
      List("http://192.168.1.20:8443", "192.168.1.20:8443", "", "https://", "https://192.168.1.20:8443/library",
        "https://192.168.1.20:8443?a=b", "https://user:secret@192.168.1.20:8443", "https://192.168.1.20:0",
        "https://192.168.1.20:70000", "https://192.168.1.20:https", "https://a b/", "wss://192.168.1.20:8443",
        "https://[fe80::1").foreach { origin =>
        val refused = withClue(origin)(intercept[IllegalArgumentException](all @= List(PinnedOrigin(origin, List(plain)))))
        refused.getMessage should not include "secret"
        all.apply().map(_.origin) shouldBe List("https://192.168.1.20:8443")
      }
    }
    "refuse the same one twice" in {
      an[IllegalArgumentException] should be thrownBy pinned("https://media.local", "https://MEDIA.local:443/")
    }
    "refuse what is asked of one where the platform cannot pin, and nothing else" in {
      val all = pinned("https://192.168.1.20:8443")
      all.refuses("https://192.168.1.20:8443/a") shouldBe true
      all.refuses("https://example.com/a") shouldBe false
      all.held = true
      all.refuses("https://192.168.1.20:8443/a") shouldBe false
    }
    "keep a video's headers to its own pinned origin, and leave every other video as it was" in {
      val all = pinned("https://192.168.1.20:8443")
      val film = "https://192.168.1.20:8443/film.m3u8"
      all.mayCarry(film, "https://192.168.1.20:8443/film.bif") shouldBe true
      all.mayCarry(film, "https://example.com/film.bif") shouldBe false
      all.mayCarry(film, "http://192.168.1.20:8443/film.bif") shouldBe false
      all.mayCarry("", "https://example.com/film.bif") shouldBe false
      all.mayCarry("https://example.com/film.m3u8", "https://cdn.example.com/film.bif") shouldBe true
      (new PinnedOrigins).mayCarry("", "https://example.com/film.bif") shouldBe true
    }
    "say neither their headers nor their keys" in {
      PinnedOrigin("https://192.168.1.20:8443", List(plain), headers = () => List("Authorization" -> "secret")).toString shouldBe
        "PinnedOrigin(https://192.168.1.20:8443)"
    }
  }

  "The keys" should {
    val bytes = Array.tabulate[Byte](32)(i => (i * 37 + 200).toByte)
    "be read from base64url and base64, padded or not" in {
      List(java.util.Base64.getUrlEncoder.withoutPadding, java.util.Base64.getUrlEncoder,
        java.util.Base64.getEncoder.withoutPadding, java.util.Base64.getEncoder).foreach { encoder =>
        PinnedTrust.read(List(encoder.encodeToString(bytes))).map(_.toList) shouldBe List(bytes.toList)
      }
    }
    "be none where there are none, or one of them is no key" in {
      PinnedTrust.read(Nil) shouldBe Nil
      List("", "short", "not base64 at all", plain + plain).foreach { bad =>
        withClue(bad)(PinnedTrust.read(List(plain, bad)) shouldBe Nil)
      }
    }
  }
}
