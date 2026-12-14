package everyui.health

import everyui.sbt.HealthUse
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Health Connect's read permissions (HealthPermissions): one a type and a medical type, each its own, what a request
  * asks, what the permissions held grant, and the same names the build declares from `everyuiHealth` (HealthUse),
  * type by type; and Health Connect's state on the device (ConnectStatus). */
class HealthPermissionsSpec extends AnyWordSpec with Matchers {
  "The permissions" should {
    "be Health Connect's read permission for each type and medical type, none shared" in {
      HealthPermissions.read(HealthType.Sleep) shouldBe "android.permission.health.READ_SLEEP"
      HealthPermissions.read(HealthType.HeartRateVariability) shouldBe "android.permission.health.READ_HEART_RATE_VARIABILITY"
      HealthPermissions.read(HealthType.OxygenSaturation) shouldBe "android.permission.health.READ_OXYGEN_SATURATION"
      HealthPermissions.medical(MedicalType.LabResults) shouldBe "android.permission.health.READ_MEDICAL_DATA_LABORATORY_RESULTS"
      HealthPermissions.medical(MedicalType.Allergies) shouldBe "android.permission.health.READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES"
      val all = HealthType.values.map(HealthPermissions.read).toSeq ++ MedicalType.values.map(HealthPermissions.medical) ++
        Seq(HealthPermissions.background, HealthPermissions.history)
      all.distinct.size shouldBe all.size
      all.foreach(_ should startWith("android.permission.health.READ_"))
    }

    "ask for the types, the medical types and history, but never the background with them" in {
      HealthPermissions.wanted(Set(HealthType.Sleep, HealthType.Steps), Set(MedicalType.Conditions), history = true) shouldBe
        Set("android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS",
          "android.permission.health.READ_MEDICAL_DATA_CONDITIONS", "android.permission.health.READ_HEALTH_DATA_HISTORY")
      HealthPermissions.wanted(Set(HealthType.Weight), Set.empty, history = false) shouldBe
        Set("android.permission.health.READ_WEIGHT")
      HealthPermissions.wanted(Set.empty, Set.empty, history = false) shouldBe empty
    }

    "grant what is held, each on its own, passing over what is not a read of these" in {
      val held = Set("android.permission.health.READ_SLEEP", "android.permission.health.READ_BLOOD_GLUCOSE",
        "android.permission.health.READ_MEDICAL_DATA_VACCINES", "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND",
        "android.permission.health.WRITE_SLEEP", "android.permission.health.READ_EXERCISE")
      val grants = HealthPermissions.grants(held)
      grants shouldBe HealthGrants(Set(HealthType.Sleep, HealthType.BloodGlucose), Set(MedicalType.Vaccines),
        background = true, history = false)
      grants.has(HealthType.Sleep) shouldBe true
      grants.has(HealthType.Steps) shouldBe false
      grants.hasMedical(MedicalType.Vaccines) shouldBe true
      HealthPermissions.grants(Set.empty) shouldBe HealthGrants.none
      HealthGrants.none.isEmpty shouldBe true
    }

    "be the same the build declares, type by type, by the enums' names" in {
      HealthUse.readPermissions.keySet shouldBe HealthType.values.map(_.toString).toSet
      HealthUse.medicalPermissions.keySet shouldBe MedicalType.values.map(_.toString).toSet
      HealthType.values.foreach(k => HealthUse.readPermissions(k.toString) shouldBe HealthPermissions.read(k))
      MedicalType.values.foreach(k => HealthUse.medicalPermissions(k.toString) shouldBe HealthPermissions.medical(k))
      HealthUse.backgroundPermission shouldBe HealthPermissions.background
      HealthUse.historyPermission shouldBe HealthPermissions.history
    }
  }

  "Health Connect's state" should {
    "be none before Android 9, whatever the library says" in {
      ConnectStatus.availability(27, 3) shouldBe HealthAvailability.Unsupported
      ConnectStatus.availability(23, 2) shouldBe HealthAvailability.Unsupported
    }

    "be installed, needing an update, or not there, by the SDK status" in {
      ConnectStatus.availability(28, 3) shouldBe HealthAvailability.Installed
      ConnectStatus.availability(34, 3) shouldBe HealthAvailability.Installed
      ConnectStatus.availability(30, 2) shouldBe HealthAvailability.NeedsUpdate
      ConnectStatus.availability(30, 1) shouldBe HealthAvailability.Unsupported
      ConnectStatus.availability(30, 0) shouldBe HealthAvailability.Unsupported
    }

    "offer each feature by its own status" in {
      ConnectStatus.features(_ => 2) shouldBe HealthFeatures(medical = true, background = true, history = true)
      ConnectStatus.features(_ => 1) shouldBe HealthFeatures.none
      ConnectStatus.features(f => if (f == 1) 2 else 1) shouldBe
        HealthFeatures(medical = false, background = true, history = false)
      ConnectStatus.features(f => if (f == 6) 2 else 1) shouldBe
        HealthFeatures(medical = true, background = false, history = false)
    }
  }
}
