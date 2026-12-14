package everyui.push

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A picture inside a message's notification (`NoticeImage`, `PushMessage.picture`): its keys read and written back
  * through the typed helper, so an app's server writes none by hand; the types a device shows, as servers name them;
  * the words a message with a picture and none of its own shows; and a conversation's line that carries one, kept on
  * the notification and read back, a line without one written as it was before pictures. */
class PushPictureSpec extends AnyWordSpec with Matchers {
  private val photo = Map("title" -> "Ann", "body" -> "Look", "noticeImage" -> "https://x.io/s/p.jpg?sig=1",
    "noticeImageType" -> "image/jpeg")

  "A push's picture" should {
    "be read from its keys, which are not its data" in {
      val m = PushMessage.of(photo ++ Map("room" -> "7"))
      m.picture shouldBe Some(NoticeImage("https://x.io/s/p.jpg?sig=1", Some("image/jpeg")))
      m.data shouldBe Map("room" -> "7")
      m.fetchedImage.map(_.url) shouldBe Some("https://x.io/s/p.jpg?sig=1")
    }
    "be written back as it was sent, and read back the same" in {
      val m = PushMessage.of(photo)
      m.fields shouldBe photo
      PushMessage.of(m.fields) shouldBe m
    }
    "be written by the typed helper, its type only where it names one" in {
      PushMessage("Ann", "", None, picture = Some(NoticeImage("https://x.io/a.png"))).fields shouldBe
        Map("title" -> "Ann", "noticeImage" -> "https://x.io/a.png")
      val sent = PushMessage("Ann", "hi", Some("/chats/team"),
        conversation = Some(PushConversation("team", senderName = "Ann")),
        picture = Some(NoticeImage("https://x.io/a.webp", Some("image/webp"))))
      sent.fields("noticeImageType") shouldBe "image/webp"
      PushMessage.of(sent.fields) shouldBe sent
    }
    "be none without a noticeImage, trimmed where there is one" in {
      PushMessage.of(Map("title" -> "Hi")).picture shouldBe None
      PushMessage.of(Map("title" -> "Hi", "noticeImage" -> "  ")).picture shouldBe None
      PushMessage.of(Map("title" -> "Hi", "noticeImageType" -> "image/png")).picture shouldBe None
      PushMessage.of(Map("title" -> "Hi", "noticeImage" -> " https://x.io/a.gif ", "noticeImageType" -> " "))
        .picture shouldBe Some(NoticeImage("https://x.io/a.gif"))
    }
    "be fetched only over http or https" in {
      NoticeImage("https://x.io/a.png").fetchable shouldBe true
      NoticeImage("http://x.io/a.png").fetchable shouldBe true
      NoticeImage("file:///sdcard/a.png").fetchable shouldBe false
      NoticeImage("content://x/a.png").fetchable shouldBe false
      NoticeImage("https:///a.png").fetchable shouldBe false
      PushMessage.of(Map("title" -> "Hi", "noticeImage" -> "ftp://x.io/a.png")).fetchedImage shouldBe None
    }
  }

  "A picture's type" should {
    "be one of JPEG, PNG, WebP and GIF, however a server writes it" in {
      NoticeImage.typeNamed("image/jpeg") shouldBe Some("image/jpeg")
      NoticeImage.typeNamed(" IMAGE/PNG ") shouldBe Some("image/png")
      NoticeImage.typeNamed("image/webp; charset=binary") shouldBe Some("image/webp")
      NoticeImage.typeNamed("image/gif") shouldBe Some("image/gif")
      NoticeImage.typeNamed("image/jpg") shouldBe Some("image/jpeg")
      NoticeImage.typeNamed("image/pjpeg") shouldBe Some("image/jpeg")
    }
    "be none for anything else" in {
      List("image/svg+xml", "image/heic", "image/avif", "text/html", "application/octet-stream", "", "jpeg")
        .map(NoticeImage.typeNamed) shouldBe List.fill(7)(None)
      NoticeImage("https://x.io/a", Some("image/tiff")).namedType shouldBe None
      NoticeImage("https://x.io/a", Some("image/JPEG")).namedType shouldBe Some("image/jpeg")
    }
    "cap a picture at 8 MB" in {
      NoticeImage.most shouldBe 8 * 1024 * 1024
    }
  }

  "A message's words" should {
    "be its body, else 'Sent a picture' where it carries one, else its title" in {
      PushMessage.of(photo).pictureText("Sent a picture") shouldBe "Look"
      PushMessage.of(photo - "body").pictureText("Sent a picture") shouldBe "Sent a picture"
      PushMessage.of(Map("title" -> "Ann")).pictureText("Sent a picture") shouldBe "Ann"
      PushMessage.of(Map("title" -> "Ann", "body" -> "**hi**", "format" -> "markdown")).pictureText("x") shouldBe "hi"
    }
  }

  "A conversation's line with a picture" should {
    "carry the file it is kept in and its type, and its words" in {
      val m = PushMessage.of(photo - "body" ++ Map("noticeConversation" -> "team", "noticeSenderName" -> "Ann"))
      ConversationLine.withImage(m, 5L, "p1-1.jpg", "image/jpeg", "Sent a picture") shouldBe
        ConversationLine("Ann", "", "Sent a picture", 5L, image = "p1-1.jpg", imageType = "image/jpeg")
      ConversationLine.withImage(PushMessage.of(photo), 5L, "p1-1.jpg", "image/jpeg", "Sent a picture").text shouldBe
        "Look"
    }
    "be kept on the notification and read back, one without a picture written as before" in {
      val pictured = ConversationLine("Ann", "https://x.io/a.png", "Look", 7L, image = "p7-2.png", imageType = "image/png")
      ConversationLine.decoded(pictured.encoded) shouldBe Some(pictured)
      val plain = ConversationLine("Ann", "", "hi", 8L)
      plain.encoded shouldBe "[\"Ann\",\"\",\"hi\",8,false]"
      ConversationLine.decoded(plain.encoded) shouldBe Some(plain)
      ConversationLine.decoded("""["Ann","","hi",8,false,"p.png"]""") shouldBe None
      ConversationLine.decoded("""["Ann","","hi",8,false,"p.png",3]""") shouldBe None
    }
  }
}
