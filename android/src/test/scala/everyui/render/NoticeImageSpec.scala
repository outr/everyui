package everyui.render

import everyui.push.{NoticeImage, NoticeVisibility}
import java.io.{ByteArrayInputStream, InputStream}
import java.util.concurrent.{CountDownLatch, Executors, TimeUnit}
import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The plain rules of a picture inside a push's notification on Android, apart from Android's classes: a fetch refused
  * past 8 MB, said or found as it is read, and for a type other than JPEG, PNG, WebP and GIF; the type from the push's
  * key, else the Content-Type, else the first bytes; a photo sampled down to the size it is shown; the notice posted
  * without the picture where it is late (the fetch a stand-in that waits); the look chosen (a conversation's picture
  * inside its message, a plain notice's under its words); the address the shade reads a file at, as a conversation's
  * message names it (`Message.setData`); the files let go of as notifications go; and what a locked screen shows. */
class NoticeImageSpec extends AnyWordSpec with Matchers {
  private val jpeg = Array[Byte](0xff.toByte, 0xd8.toByte, 0xff.toByte, 0xe0.toByte, 0, 16)
  private val png = Array[Byte](0x89.toByte, 'P'.toByte, 'N'.toByte, 'G'.toByte, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0)
  private val gif = "GIF89a....".getBytes("ISO-8859-1")
  private val webp = "RIFF\u0000\u0001\u0000\u0000WEBPVP8 ".getBytes("ISO-8859-1")

  /** A response of `bytes`, counting how many were read from it. */
  private class Answer(bytes: Array[Byte], val status: Int = 200, said: Option[Long] = None,
                       val contentType: String = "") extends NoticeImageBytes.Response {
    val opened = new AtomicInteger()
    val read = new AtomicInteger()
    def length: Long = said.getOrElse(bytes.length.toLong)
    def body(): InputStream = {
      opened.incrementAndGet()
      new ByteArrayInputStream(bytes) {
        override def read(b: Array[Byte], off: Int, len: Int): Int = {
          val n = super.read(b, off, len)
          if (n > 0) Answer.this.read.addAndGet(n)
          n
        }
      }
    }
  }

  "A picture's fetch" should {
    "answer its bytes and type" in {
      NoticeImageBytes.fetched(new Answer(jpeg), None).map(r => (r._1.toList, r._2)) shouldBe
        Right((jpeg.toList, "image/jpeg"))
    }
    "be refused past 8 MB where its length says so, without reading it" in {
      val big = new Answer(jpeg, said = Some(NoticeImage.most.toLong + 1L))
      NoticeImageBytes.fetched(big, None).isLeft shouldBe true
      big.opened.get shouldBe 0
    }
    "be refused past 8 MB where it says no length, and stop reading just past it" in {
      val body = new Array[Byte](NoticeImage.most + 200000)
      System.arraycopy(jpeg, 0, body, 0, jpeg.length)
      val unsaid = new Answer(body, said = Some(-1L))
      NoticeImageBytes.fetched(unsaid, None).isLeft shouldBe true
      unsaid.read.get should be <= (NoticeImage.most + 16384)
      // exactly 8 MB is not past it
      val whole = new Array[Byte](NoticeImage.most)
      System.arraycopy(jpeg, 0, whole, 0, jpeg.length)
      NoticeImageBytes.fetched(new Answer(whole, said = Some(-1L)), None).map(_._2) shouldBe Right("image/jpeg")
    }
    "be refused on a status other than 200" in {
      NoticeImageBytes.fetched(new Answer(jpeg, status = 404), None).isLeft shouldBe true
      NoticeImageBytes.fetched(new Answer(jpeg, status = 302), None).isLeft shouldBe true
    }
    "be refused where it is none of the four types" in {
      NoticeImageBytes.fetched(new Answer("<html>".getBytes("UTF-8"), contentType = "text/html"), None).isLeft shouldBe true
      NoticeImageBytes.fetched(new Answer("<svg/>".getBytes("UTF-8"), contentType = "image/svg+xml"), None)
        .isLeft shouldBe true
    }
  }

  "A picture's type" should {
    "be the push's key's, else the Content-Type, else what its bytes say" in {
      NoticeImageBytes.typeOf(Some("image/png"), Some("image/jpeg"), jpeg) shouldBe Some("image/png")
      NoticeImageBytes.typeOf(None, Some("image/webp; q=1"), jpeg) shouldBe Some("image/webp")
      NoticeImageBytes.typeOf(Some("image/tiff"), Some("application/octet-stream"), gif) shouldBe Some("image/gif")
      NoticeImageBytes.typeOf(None, None, png) shouldBe Some("image/png")
      NoticeImageBytes.typeOf(None, Some(""), Array[Byte](1, 2, 3)) shouldBe None
    }
    "be read from the first bytes of each of the four" in {
      NoticeImageBytes.sniffed(jpeg) shouldBe Some("image/jpeg")
      NoticeImageBytes.sniffed(png) shouldBe Some("image/png")
      NoticeImageBytes.sniffed(gif) shouldBe Some("image/gif")
      NoticeImageBytes.sniffed("GIF87a".getBytes("ISO-8859-1")) shouldBe Some("image/gif")
      NoticeImageBytes.sniffed(webp) shouldBe Some("image/webp")
      NoticeImageBytes.sniffed("RIFF....WAVE".getBytes("ISO-8859-1")) shouldBe None
      NoticeImageBytes.sniffed(Array[Byte]()) shouldBe None
      NoticeImageBytes.sniffed(Array[Byte](0xff.toByte, 0xd8.toByte)) shouldBe None
    }
  }

  "A photo's decoding" should {
    "be sampled down by the largest power of two that keeps it as large as it is shown" in {
      NoticeImageBytes.sample(4000, 3000, 1080, 700) shouldBe 4
      NoticeImageBytes.sample(8000, 6000, 1080, 700) shouldBe 8
      NoticeImageBytes.sample(1000, 600, 1080, 700) shouldBe 1
      NoticeImageBytes.sample(12000, 500, 1080, 700) shouldBe 8
      // never smaller than it is drawn: the sampled size still covers the fitted one
      List((4000, 3000), (8000, 6000), (3024, 4032), (12000, 500)).foreach { (w, h) =>
        val s = NoticeImageBytes.sample(w, h, 1080, 700)
        val (fw, fh) = NoticeImageBytes.fitted(w, h, 1080, 700)
        (w / s) should be >= fw
        (h / s) should be >= fh
      }
    }
    "fit the box, never past the picture's own size" in {
      NoticeImageBytes.fitted(4000, 3000, 1080, 700) shouldBe ((933, 700))
      NoticeImageBytes.fitted(3024, 4032, 1080, 700) shouldBe ((525, 700))
      NoticeImageBytes.fitted(400, 300, 1080, 700) shouldBe ((400, 300))
    }
  }

  "A notice waiting for its picture" should {
    "have it where it comes in time" in {
      val pool = Executors.newCachedThreadPool()
      try NoticeImageBytes.within(pool, 2000L, () => Some("picture"), _ => ()) shouldBe Some("picture")
      finally pool.shutdownNow()
    }
    "be posted without it where it is late, once the time is up and no later, the fetch stopped" in {
      val pool = Executors.newCachedThreadPool()
      val stopped = new CountDownLatch(1)
      var why = ""
      try {
        val began = System.nanoTime()
        val got = NoticeImageBytes.within(pool, 300L, () => {
          try { Thread.sleep(10000L); Some("late") }
          catch { case e: InterruptedException => stopped.countDown(); throw e }
        }, w => why = w)
        val took = (System.nanoTime() - began) / 1000000L
        got shouldBe None
        took should be >= 290L
        took should be < 3000L
        why should include("Timeout")
        stopped.await(5, TimeUnit.SECONDS) shouldBe true
      }
      finally pool.shutdownNow()
    }
    "be posted without it where the fetch fails or gives none" in {
      val pool = Executors.newCachedThreadPool()
      try {
        NoticeImageBytes.within[String](pool, 2000L, () => throw new java.io.IOException("refused"), _ => ()) shouldBe None
        NoticeImageBytes.within[String](pool, 2000L, () => None, _ => ()) shouldBe None
        // a deadline already past waits for nothing
        NoticeImageBytes.within(pool, -5L, () => { Thread.sleep(2000L); Some("x") }, _ => ()) shouldBe None
      }
      finally pool.shutdownNow()
    }
  }

  "A notice's look" should {
    "put a conversation's picture inside its message, and a plain notice's under its words" in {
      NoticeLook.of(conversation = true, summaryLines = false, picture = true) shouldBe NoticeLook.Conversation
      NoticeLook.of(conversation = false, summaryLines = false, picture = true) shouldBe NoticeLook.Picture
      NoticeLook.of(conversation = false, summaryLines = false, picture = false) shouldBe NoticeLook.Words
      NoticeLook.of(conversation = false, summaryLines = true, picture = true) shouldBe NoticeLook.Lines
    }
  }

  "The files of the pictures" should {
    "be read by the shade at the provider's content URI, which a conversation's message names" in {
      NoticeFileRules.authority("app.voidcraft") shouldBe "app.voidcraft.everyui.notices"
      NoticeFileRules.uri("app.voidcraft", "p17-3.jpg") shouldBe "content://app.voidcraft.everyui.notices/p17-3.jpg"
    }
    "be named for their type, and only such names handed out" in {
      NoticeFileRules.name(17L, 3, "image/jpeg") shouldBe "p17-3.jpg"
      NoticeFileRules.name(17L, 4, "image/png") shouldBe "p17-4.png"
      NoticeFileRules.typeOf("p17-3.jpg") shouldBe "image/jpeg"
      NoticeFileRules.typeOf("p17-4.png") shouldBe "image/png"
      List("p17-3.jpg", "p17-4.png").forall(NoticeFileRules.valid) shouldBe true
      List("", "../x.jpg", ".x.jpg", "a/b.jpg", "p.jpg/..", "p..jpg", "p.gif", "p.jpg\u0000", "%2e%2e.jpg")
        .exists(NoticeFileRules.valid) shouldBe false
    }
    "be deleted as the notification that showed them is replaced or taken away, unless still shown" in {
      // a plain notice posted again with another picture: the old one goes
      NoticeFileRules.dropped(Set("a.jpg"), Set("b.jpg")) shouldBe Set("a.jpg")
      // posted again with the same (a reply's, from the kept picture): it stays
      NoticeFileRules.dropped(Set("a.jpg"), Set("a.jpg")) shouldBe Set.empty
      // a conversation's eleventh message: the first's picture falls out with it, the others stay
      NoticeFileRules.dropped(Set("1.jpg", "2.jpg", "3.jpg"), Set("2.jpg", "3.jpg", "11.jpg")) shouldBe Set("1.jpg")
      // taken away: all of them
      NoticeFileRules.dropped(Set("1.jpg", "2.jpg"), Set.empty) shouldBe Set("1.jpg", "2.jpg")
    }
    "be swept where nothing shown names them, past a minute old, or past a day where what is shown is not known" in {
      val now = 10L * 24L * 60L * 60L * 1000L
      val files = List("shown.jpg" -> (now - 2L * NoticeFileRules.oldest), "fresh.jpg" -> (now - 1000L),
        "orphan.jpg" -> (now - 2L * 60L * 1000L), "old.png" -> (now - NoticeFileRules.oldest - 1L))
      NoticeFileRules.swept(files, Some(Set("shown.jpg")), now) shouldBe List("orphan.jpg", "old.png")
      NoticeFileRules.swept(files, None, now) shouldBe List("shown.jpg", "old.png")
      NoticeFileRules.swept(Nil, Some(Set.empty), now) shouldBe Nil
    }
  }

  "A notice on a locked screen" should {
    "be left at the platform's default where the push names no visibility" in {
      NoticeLock.level(None) shouldBe None
      NoticeLock.publicVersion(None, "Voidcraft", "New notification") shouldBe None
    }
    "be public, private or secret at the framework's levels" in {
      NoticeLock.level(Some(NoticeVisibility.PublicNotice)) shouldBe Some(1)
      NoticeLock.level(Some(NoticeVisibility.PrivateNotice())) shouldBe Some(0)
      NoticeLock.level(Some(NoticeVisibility.SecretNotice)) shouldBe Some(-1)
    }
    "have a public version where it is private, neutral where the push names none, and none otherwise" in {
      NoticeLock.publicVersion(Some(NoticeVisibility.PrivateNotice(Some("Voidcraft"), Some("1 new message"))), "App",
        "New notification") shouldBe Some(("Voidcraft", "1 new message"))
      NoticeLock.publicVersion(Some(NoticeVisibility.PrivateNotice()), "Voidcraft", "New notification") shouldBe
        Some(("Voidcraft", "New notification"))
      NoticeLock.publicVersion(Some(NoticeVisibility.PublicNotice), "App", "New notification") shouldBe None
      NoticeLock.publicVersion(Some(NoticeVisibility.SecretNotice), "App", "New notification") shouldBe None
    }
  }
}
