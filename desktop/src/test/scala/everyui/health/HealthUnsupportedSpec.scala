package everyui.health

import everyui.async.Task
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** `Health` where there is no health store (the desktop's backend, as the web's, Qt's, a Roku's and an Apple TV's):
  * Unsupported, nothing offered, every call answering HealthUnsupported at once, and nothing opened. */
class HealthUnsupportedSpec extends AnyWordSpec with Matchers {
  private def now[T](task: Task[T]): T = {
    var got: Option[T] = None
    task.map(t => got = Some(t)).start()
    got.getOrElse(fail("the task did not answer at once"))
  }

  "Health with no store" should {
    "be unsupported, offering nothing" in {
      now(Health.availability) shouldBe HealthAvailability.Unsupported
      now(Health.features) shouldBe HealthFeatures.none
    }

    "answer every call HealthUnsupported" in {
      val unsupported = Left(HealthFailure.HealthUnsupported)
      now(Health.granted) shouldBe unsupported
      now(Health.request(Set(HealthType.Sleep), Set(MedicalType.Conditions), background = true, history = true)) shouldBe
        unsupported
      now(Health.read(HealthType.HeartRate, 0L, 1000L)) shouldBe unsupported
      now(Health.readMedical(MedicalType.LabResults)) shouldBe unsupported
      now(Health.changesToken(Set(HealthType.Steps))) shouldBe unsupported
      now(Health.changes("token")) shouldBe unsupported
    }

    "open nothing" in {
      noException should be thrownBy {
        Health.openUpdate()
        Health.openSettings()
      }
    }
  }
}
