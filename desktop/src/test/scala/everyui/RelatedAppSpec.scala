package everyui

import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The site's own apps as a browser names them (RelatedApp.of), and a platform that cannot say. */
class RelatedAppSpec extends AnyWordSpec with Matchers {
  "A related app" should {
    "be read by its id and version" in {
      RelatedApp.of(Some("com.example.app"), Some("1.4.2")) shouldBe Some(RelatedApp("com.example.app", "1.4.2"))
    }
    "do without a version" in {
      RelatedApp.of(Some("com.example.app"), None) shouldBe Some(RelatedApp("com.example.app", ""))
    }
    "be none without an id" in {
      RelatedApp.of(None, Some("1.0")) shouldBe None
      RelatedApp.of(Some(""), None) shouldBe None
    }
  }

  "The desktop" should {
    "not know which are installed" in {
      var answer: Option[Option[List[RelatedApp]]] = None
      Platform.relatedApps().map(a => answer = Some(a)).start()
      answer shouldBe Some(None)
    }
  }
}
