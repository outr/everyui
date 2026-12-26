package everyui.render

import android.view.WindowManager.LayoutParams
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A window the app marked secure is in no picture the app takes of itself (`SnapshotAccess.secure`): told by its flags,
  * whatever else they say. */
class SecureWindowSpec extends AnyWordSpec with Matchers {
  "A window" should {
    "be secure by FLAG_SECURE, among other flags or alone" in {
      SnapshotAccess.marked(LayoutParams.FLAG_SECURE) shouldBe true
      SnapshotAccess.marked(LayoutParams.FLAG_SECURE | LayoutParams.FLAG_KEEP_SCREEN_ON) shouldBe true
    }
    "not be by any other" in {
      SnapshotAccess.marked(0) shouldBe false
      SnapshotAccess.marked(LayoutParams.FLAG_KEEP_SCREEN_ON) shouldBe false
    }
  }
}
