package everyui.render

import everyui.activity.ActivityPresence
import everyui.app.Presence
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Whether somebody can see the app (`ActivityPresence.inSight`), which an update that would end it, or ask over it, goes
  * by. */
class AppInSightSpec extends AnyWordSpec with Matchers {
  "An app" should {
    "be in sight from its first activity until that stops, and again as it is resumed" in {
      var asAway: Option[Boolean] = None
      lazy val presence: ActivityPresence = new ActivityPresence(new Presence(
        () => asAway = Some(presence.inSight), () => ()))
      presence.inSight shouldBe false
      val activity = new Object
      presence.created(activity)
      presence.inSight shouldBe true
      presence.stopped(activity)
      presence.inSight shouldBe false
      // already so for whoever is told
      asAway shouldBe Some(false)
      presence.resumed(activity)
      presence.inSight shouldBe true
    }
  }
}
