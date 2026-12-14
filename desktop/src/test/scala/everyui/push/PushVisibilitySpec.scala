package everyui.push

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a notification shows on a locked screen (`NoticeVisibility`, `PushMessage.visibility`): its keys read and
  * written back through the typed helper, none named left as the platform's default, and the words a private one shows
  * while the device is locked. */
class PushVisibilitySpec extends AnyWordSpec with Matchers {
  import NoticeVisibility.*

  "A push's visibility" should {
    "be none where it names none, the platform's default, as before" in {
      PushMessage.of(Map("title" -> "Hi")).visibility shouldBe None
      PushMessage.of(Map("title" -> "Hi", "visibility" -> "hidden")).visibility shouldBe None
      PushMessage.of(Map("title" -> "Hi")).fields.keySet should not contain "visibility"
    }
    "be read from its keys, in any case, which are not its data" in {
      PushMessage.of(Map("title" -> "Hi", "visibility" -> "public")).visibility shouldBe Some(PublicNotice)
      PushMessage.of(Map("title" -> "Hi", "visibility" -> " SECRET ")).visibility shouldBe Some(SecretNotice)
      val m = PushMessage.of(Map("title" -> "Ann", "visibility" -> "Private", "publicTitle" -> "Voidcraft",
        "publicBody" -> "1 new message", "room" -> "7"))
      m.visibility shouldBe Some(PrivateNotice(Some("Voidcraft"), Some("1 new message")))
      m.data shouldBe Map("room" -> "7")
    }
    "read a private one's public words only where they are not blank" in {
      PushMessage.of(Map("title" -> "Ann", "visibility" -> "private", "publicTitle" -> " ", "publicBody" -> ""))
        .visibility shouldBe Some(PrivateNotice())
    }
    "be written back as it was sent, by the typed helper too" in {
      val sent = Map("title" -> "Ann", "body" -> "hi", "visibility" -> "private", "publicTitle" -> "Voidcraft")
      PushMessage.of(sent).fields shouldBe sent
      List[NoticeVisibility](PublicNotice, SecretNotice, PrivateNotice(), PrivateNotice(None, Some("New message")))
        .foreach { v =>
          val m = PushMessage("Ann", "hi", None, visibility = Some(v))
          PushMessage.of(m.fields).visibility shouldBe Some(v)
        }
      PushMessage("Ann", "hi", None, visibility = Some(SecretNotice)).fields("visibility") shouldBe "secret"
    }
  }

  "A private notification on a locked screen" should {
    "show its public words, else the app's name and 'New notification'" in {
      val both = PrivateNotice(Some("Voidcraft"), Some("1 new message"))
      (publicTitle(both, "App"), publicBody(both, "New notification")) shouldBe ("Voidcraft", "1 new message")
      val none = PrivateNotice()
      (publicTitle(none, "App"), publicBody(none, "New notification")) shouldBe ("App", "New notification")
      val titled = PrivateNotice(Some("Voidcraft"))
      (publicTitle(titled, "App"), publicBody(titled, "New notification")) shouldBe ("Voidcraft", "")
      val bodied = PrivateNotice(None, Some("Something new"))
      (publicTitle(bodied, "App"), publicBody(bodied, "New notification")) shouldBe ("App", "Something new")
    }
  }
}
