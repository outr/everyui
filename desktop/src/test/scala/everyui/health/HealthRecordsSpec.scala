package everyui.health

import everyui.health.HealthRecord.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Health Connect's records, as read off the client library (ConnectRecord), made into HealthRecords (HealthRecords):
  * each type's values in its plain unit, its times, its origin (the writing app, the device, how it was taken), the
  * library's codes as EveryUI's enums with a code it does not know as Unknown, the medical types' and FHIR types'
  * codes, and the units a record is shown in (HealthUnits). */
class HealthRecordsSpec extends AnyWordSpec with Matchers {
  private val watch = Some(ConnectDevice(1, Some("Google"), Some("Pixel Watch 3")))

  private def record(kind: HealthType, start: Long = 1000L, end: Long = 1000L): ConnectRecord =
    ConnectRecord(kind, "id-" + kind, start, end, "com.example.tracker", watch, 2, 5000L)

  "A Health Connect record" should {
    "keep its id, its times and where it came from" in {
      val r = HealthRecords.of(record(HealthType.Steps, 1000L, 61000L).copy(amount = 1234.0))
      r shouldBe StepsRecord("id-Steps", 1000L, 61000L, 1234L,
        HealthOrigin("com.example.tracker", Some(HealthDevice(HealthDeviceKind.Watch, Some("Google"), Some("Pixel Watch 3"))),
          HealthRecording.Automatic, 5000L))
      r.kind shouldBe HealthType.Steps
      r.start shouldBe 1000L
      r.end shouldBe 61000L
    }

    "leave out a device it was not given, and the device's empty names" in {
      HealthRecords.of(record(HealthType.Weight).copy(device = None, amount = 70.5)).origin.device shouldBe None
      HealthRecords.device(ConnectDevice(3, Some(""), None)) shouldBe HealthDevice(HealthDeviceKind.Scale, None, None)
    }

    "read a sleep session with its stages, title and notes" in {
      val r = HealthRecords.of(record(HealthType.Sleep, 0L, 8L * 3600000L).copy(
        stages = List(ConnectStage(0L, 600000L, 1), ConnectStage(600000L, 3600000L, 4), ConnectStage(3600000L, 5400000L, 5),
          ConnectStage(5400000L, 7200000L, 6), ConnectStage(7200000L, 7300000L, 7), ConnectStage(7300000L, 7400000L, 3),
          ConnectStage(7400000L, 7500000L, 2), ConnectStage(7500000L, 7600000L, 0), ConnectStage(7600000L, 7700000L, 42)),
        title = Some("Night"), notes = Some("restless")))
      r match {
        case s: SleepRecord =>
          s.stages.map(_.kind) shouldBe List(SleepStageKind.Awake, SleepStageKind.Light, SleepStageKind.Deep,
            SleepStageKind.Rem, SleepStageKind.AwakeInBed, SleepStageKind.OutOfBed, SleepStageKind.Sleeping,
            SleepStageKind.Unknown, SleepStageKind.Unknown)
          s.stages.head shouldBe SleepStage(0L, 600000L, SleepStageKind.Awake)
          s.title shouldBe Some("Night")
          s.notes shouldBe Some("restless")
          s.kind shouldBe HealthType.Sleep
        case other => fail("not a sleep record: " + other)
      }
    }

    "read a heart rate series as its samples in beats a minute" in {
      HealthRecords.of(record(HealthType.HeartRate, 0L, 120000L).copy(
        samples = List(ConnectSample(0L, 61.0), ConnectSample(60000L, 64.0)))) match {
        case h: HeartRateRecord => h.samples shouldBe List(HeartRateSample(0L, 61.0), HeartRateSample(60000L, 64.0))
        case other => fail("not a heart rate record: " + other)
      }
    }

    "read a measurement taken at one moment with its time as its start and end" in {
      val r = HealthRecords.of(record(HealthType.RestingHeartRate, 7000L, 7000L).copy(amount = 58.0))
      r shouldBe a[RestingHeartRateRecord]
      r.asInstanceOf[RestingHeartRateRecord].bpm shouldBe 58.0
      r.start shouldBe 7000L
      r.end shouldBe 7000L
      HealthRecords.of(record(HealthType.HeartRateVariability).copy(amount = 42.5)).asInstanceOf[HeartRateVariabilityRecord]
        .rmssdMillis shouldBe 42.5
      HealthRecords.of(record(HealthType.Weight).copy(amount = 70.5)).asInstanceOf[WeightRecord].kilograms shouldBe 70.5
      HealthRecords.of(record(HealthType.OxygenSaturation).copy(amount = 97.0)).asInstanceOf[OxygenSaturationRecord]
        .percent shouldBe 97.0
    }

    "read a blood pressure as systolic over diastolic, with how and where it was taken" in {
      HealthRecords.of(record(HealthType.BloodPressure).copy(amount = 128.0, second = 84.0, codes = List(2, 3))) shouldBe
        BloodPressureRecord("id-BloodPressure", 1000L, 128.0, 84.0, BloodPressurePosition.Sitting,
          BloodPressureSite.LeftUpperArm, HealthRecords.of(record(HealthType.Weight)).origin)
      val bare = HealthRecords.of(record(HealthType.BloodPressure).copy(amount = 120.0, second = 80.0))
        .asInstanceOf[BloodPressureRecord]
      bare.position shouldBe BloodPressurePosition.Unknown
      bare.site shouldBe BloodPressureSite.Unknown
    }

    "read a blood glucose in mmol/L and mg/dL, with its meal and specimen" in {
      val g = HealthRecords.of(record(HealthType.BloodGlucose).copy(amount = 5.5, codes = List(2, 2)))
        .asInstanceOf[BloodGlucoseRecord]
      g.mmolPerLitre shouldBe 5.5
      g.mgPerDecilitre shouldBe 99.0 +- 1e-9
      g.meal shouldBe GlucoseMeal.Fasting
      g.specimen shouldBe GlucoseSpecimen.CapillaryBlood
      HealthRecords.meal(4) shouldBe GlucoseMeal.AfterMeal
      HealthRecords.specimen(1) shouldBe GlucoseSpecimen.InterstitialFluid
      HealthRecords.specimen(6) shouldBe GlucoseSpecimen.WholeBlood
    }

    "read a body temperature in degrees Celsius, with where it was taken" in {
      val t = HealthRecords.of(record(HealthType.BodyTemperature).copy(amount = 37.2, codes = List(6)))
        .asInstanceOf[BodyTemperatureRecord]
      t.celsius shouldBe 37.2
      t.site shouldBe TemperatureSite.TemporalArtery
      HealthRecords.temperatureSite(10) shouldBe TemperatureSite.Vagina
      HealthRecords.temperatureSite(11) shouldBe TemperatureSite.Unknown
    }

    "round a step count Health Connect gave as a whole number" in {
      HealthRecords.of(record(HealthType.Steps).copy(amount = 9999.0)).asInstanceOf[StepsRecord].count shouldBe 9999L
    }

    "make every type the record of its own kind" in {
      HealthType.values.foreach(k => HealthRecords.of(record(k)).kind shouldBe k)
    }
  }

  "The library's codes" should {
    "read as EveryUI's enums, a code a later library adds as Unknown" in {
      (0 to 9).map(HealthRecords.deviceKind) shouldBe Seq(HealthDeviceKind.Unknown, HealthDeviceKind.Watch,
        HealthDeviceKind.Phone, HealthDeviceKind.Scale, HealthDeviceKind.Ring, HealthDeviceKind.HeadMounted,
        HealthDeviceKind.FitnessBand, HealthDeviceKind.ChestStrap, HealthDeviceKind.SmartDisplay, HealthDeviceKind.Unknown)
      (0 to 4).map(HealthRecords.recording) shouldBe Seq(HealthRecording.Unknown, HealthRecording.Active,
        HealthRecording.Automatic, HealthRecording.Manual, HealthRecording.Unknown)
      HealthRecords.position(4) shouldBe BloodPressurePosition.Reclining
      HealthRecords.pressureSite(2) shouldBe BloodPressureSite.RightWrist
    }

    "name each medical type by its own code, and back" in {
      MedicalType.values.map(HealthRecords.medicalCode).toSet shouldBe (1 to 12).toSet
      MedicalType.values.foreach(k => HealthRecords.medicalType(HealthRecords.medicalCode(k)) shouldBe Some(k))
      HealthRecords.medicalCode(MedicalType.Vaccines) shouldBe 1
      HealthRecords.medicalCode(MedicalType.LabResults) shouldBe 6
      HealthRecords.medicalType(13) shouldBe None
    }

    "name the FHIR resource types" in {
      HealthRecords.resourceType(1) shouldBe "Immunization"
      HealthRecords.resourceType(3) shouldBe "Observation"
      HealthRecords.resourceType(9) shouldBe "Patient"
      HealthRecords.resourceType(14) shouldBe "Organization"
      HealthRecords.resourceType(99) shouldBe "Unknown"
    }
  }

  "A medical resource" should {
    "keep its JSON and find its source, or know the source by its id alone" in {
      val source = MedicalSource("src-1", "com.example.clinic", "Example Clinic", "https://fhir.example.com/r4", "4.0.1",
        Some(9000L))
      val r = ConnectMedical("cond-7", 7, "src-1", 4, """{"resourceType":"Condition","id":"cond-7"}""", "4.0.1")
      HealthRecords.medical(r, MedicalType.Conditions, Map("src-1" -> source)) shouldBe
        MedicalRecord("cond-7", MedicalType.Conditions, "Condition", """{"resourceType":"Condition","id":"cond-7"}""",
          "4.0.1", source)
      HealthRecords.medical(r.copy(source = "src-2"), MedicalType.Conditions, Map("src-1" -> source)).source shouldBe
        MedicalSource.known("src-2")
      // a type code a later library adds reads as the type it was asked as
      HealthRecords.medical(r.copy(kindCode = 40), MedicalType.Visits, Map.empty).kind shouldBe MedicalType.Visits
    }
  }

  "The units" should {
    "convert blood glucose, temperature, weight and a fraction" in {
      HealthUnits.mgPerDecilitre(5.5) shouldBe 99.0 +- 1e-9
      HealthUnits.mmolPerLitre(180.0) shouldBe 10.0 +- 1e-9
      HealthUnits.fahrenheit(37.0) shouldBe 98.6 +- 1e-9
      HealthUnits.celsius(212.0) shouldBe 100.0 +- 1e-9
      HealthUnits.kilograms(1.0) shouldBe 0.45359237 +- 1e-12
      HealthUnits.pounds(HealthUnits.kilograms(150.0)) shouldBe 150.0 +- 1e-9
      HealthUnits.percent(0.97) shouldBe 97.0 +- 1e-9
    }
  }
}
