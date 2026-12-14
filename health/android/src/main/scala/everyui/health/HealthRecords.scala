package everyui.health

import everyui.health.HealthRecord.*

/** Health Connect's records (as ConnectRecord) made into HealthRecords, and its codes into EveryUI's enums. The codes
  * are the client library's constants (connect-client 1.1.0), written out so this is plain Scala; a code a later
  * library adds reads as Unknown. */
object HealthRecords {
  def of(r: ConnectRecord): HealthRecord = {
    val origin = HealthOrigin(r.app, r.device.map(device), recording(r.recording), r.modified)
    val first = r.codes.headOption.getOrElse(0)
    val next = r.codes.drop(1).headOption.getOrElse(0)
    r.kind match {
      case HealthType.Sleep =>
        SleepRecord(r.id, r.start, r.end, r.stages.map(s => SleepStage(s.start, s.end, stage(s.code))), r.title, r.notes,
          origin)
      case HealthType.HeartRate =>
        HeartRateRecord(r.id, r.start, r.end, r.samples.map(s => HeartRateSample(s.time, s.value)), origin)
      case HealthType.RestingHeartRate => RestingHeartRateRecord(r.id, r.start, r.amount, origin)
      case HealthType.HeartRateVariability => HeartRateVariabilityRecord(r.id, r.start, r.amount, origin)
      case HealthType.Steps => StepsRecord(r.id, r.start, r.end, math.round(r.amount), origin)
      case HealthType.Weight => WeightRecord(r.id, r.start, r.amount, origin)
      case HealthType.BloodPressure =>
        BloodPressureRecord(r.id, r.start, r.amount, r.second, position(first), pressureSite(next), origin)
      case HealthType.BloodGlucose =>
        BloodGlucoseRecord(r.id, r.start, r.amount, HealthUnits.mgPerDecilitre(r.amount), meal(first), specimen(next),
          origin)
      case HealthType.BodyTemperature => BodyTemperatureRecord(r.id, r.start, r.amount, temperatureSite(first), origin)
      case HealthType.OxygenSaturation => OxygenSaturationRecord(r.id, r.start, r.amount, origin)
    }
  }

  def device(d: ConnectDevice): HealthDevice =
    HealthDevice(deviceKind(d.kind), d.manufacturer.filter(_.nonEmpty), d.model.filter(_.nonEmpty))

  /** Device.TYPE_*: unknown 0, watch 1, phone 2, scale 3, ring 4, head-mounted 5, fitness band 6, chest strap 7, smart
    * display 8. */
  def deviceKind(code: Int): HealthDeviceKind = code match {
    case 1 => HealthDeviceKind.Watch
    case 2 => HealthDeviceKind.Phone
    case 3 => HealthDeviceKind.Scale
    case 4 => HealthDeviceKind.Ring
    case 5 => HealthDeviceKind.HeadMounted
    case 6 => HealthDeviceKind.FitnessBand
    case 7 => HealthDeviceKind.ChestStrap
    case 8 => HealthDeviceKind.SmartDisplay
    case _ => HealthDeviceKind.Unknown
  }

  /** Metadata.RECORDING_METHOD_*: unknown 0, actively recorded 1, automatically recorded 2, manual entry 3. */
  def recording(code: Int): HealthRecording = code match {
    case 1 => HealthRecording.Active
    case 2 => HealthRecording.Automatic
    case 3 => HealthRecording.Manual
    case _ => HealthRecording.Unknown
  }

  /** SleepSessionRecord.STAGE_TYPE_*: unknown 0, awake 1, sleeping 2, out of bed 3, light 4, deep 5, REM 6, awake in
    * bed 7. */
  def stage(code: Int): SleepStageKind = code match {
    case 1 => SleepStageKind.Awake
    case 2 => SleepStageKind.Sleeping
    case 3 => SleepStageKind.OutOfBed
    case 4 => SleepStageKind.Light
    case 5 => SleepStageKind.Deep
    case 6 => SleepStageKind.Rem
    case 7 => SleepStageKind.AwakeInBed
    case _ => SleepStageKind.Unknown
  }

  /** BloodPressureRecord.BODY_POSITION_*: unknown 0, standing up 1, sitting down 2, lying down 3, reclining 4. */
  def position(code: Int): BloodPressurePosition = code match {
    case 1 => BloodPressurePosition.Standing
    case 2 => BloodPressurePosition.Sitting
    case 3 => BloodPressurePosition.Lying
    case 4 => BloodPressurePosition.Reclining
    case _ => BloodPressurePosition.Unknown
  }

  /** BloodPressureRecord.MEASUREMENT_LOCATION_*: unknown 0, left wrist 1, right wrist 2, left upper arm 3, right upper
    * arm 4. */
  def pressureSite(code: Int): BloodPressureSite = code match {
    case 1 => BloodPressureSite.LeftWrist
    case 2 => BloodPressureSite.RightWrist
    case 3 => BloodPressureSite.LeftUpperArm
    case 4 => BloodPressureSite.RightUpperArm
    case _ => BloodPressureSite.Unknown
  }

  /** BloodGlucoseRecord.RELATION_TO_MEAL_*: unknown 0, general 1, fasting 2, before a meal 3, after a meal 4. */
  def meal(code: Int): GlucoseMeal = code match {
    case 1 => GlucoseMeal.General
    case 2 => GlucoseMeal.Fasting
    case 3 => GlucoseMeal.BeforeMeal
    case 4 => GlucoseMeal.AfterMeal
    case _ => GlucoseMeal.Unknown
  }

  /** BloodGlucoseRecord.SPECIMEN_SOURCE_*: unknown 0, interstitial fluid 1, capillary blood 2, plasma 3, serum 4,
    * tears 5, whole blood 6. */
  def specimen(code: Int): GlucoseSpecimen = code match {
    case 1 => GlucoseSpecimen.InterstitialFluid
    case 2 => GlucoseSpecimen.CapillaryBlood
    case 3 => GlucoseSpecimen.Plasma
    case 4 => GlucoseSpecimen.Serum
    case 5 => GlucoseSpecimen.Tears
    case 6 => GlucoseSpecimen.WholeBlood
    case _ => GlucoseSpecimen.Unknown
  }

  /** BodyTemperatureMeasurementLocation.MEASUREMENT_LOCATION_*: unknown 0, armpit 1, finger 2, forehead 3, mouth 4,
    * rectum 5, temporal artery 6, toe 7, ear 8, wrist 9, vagina 10. */
  def temperatureSite(code: Int): TemperatureSite = code match {
    case 1 => TemperatureSite.Armpit
    case 2 => TemperatureSite.Finger
    case 3 => TemperatureSite.Forehead
    case 4 => TemperatureSite.Mouth
    case 5 => TemperatureSite.Rectum
    case 6 => TemperatureSite.TemporalArtery
    case 7 => TemperatureSite.Toe
    case 8 => TemperatureSite.Ear
    case 9 => TemperatureSite.Wrist
    case 10 => TemperatureSite.Vagina
    case _ => TemperatureSite.Unknown
  }

  /** MedicalResource.MEDICAL_RESOURCE_TYPE_* of `kind`: vaccines 1, allergies and intolerances 2, pregnancy 3, social
    * history 4, vital signs 5, laboratory results 6, conditions 7, procedures 8, medications 9, personal details 10,
    * practitioner details 11, visits 12. */
  def medicalCode(kind: MedicalType): Int = kind match {
    case MedicalType.Vaccines => 1
    case MedicalType.Allergies => 2
    case MedicalType.Pregnancy => 3
    case MedicalType.SocialHistory => 4
    case MedicalType.VitalSigns => 5
    case MedicalType.LabResults => 6
    case MedicalType.Conditions => 7
    case MedicalType.Procedures => 8
    case MedicalType.Medications => 9
    case MedicalType.PersonalDetails => 10
    case MedicalType.PractitionerDetails => 11
    case MedicalType.Visits => 12
  }

  /** The medical type of a MEDICAL_RESOURCE_TYPE_* code, None for one a later library adds. */
  def medicalType(code: Int): Option[MedicalType] = MedicalType.values.find(k => medicalCode(k) == code)

  /** FhirResource.FHIR_RESOURCE_TYPE_* as the FHIR resource type it names: immunization 1, allergy intolerance 2,
    * observation 3, condition 4, procedure 5, medication 6, medication request 7, medication statement 8, patient 9,
    * practitioner 10, practitioner role 11, encounter 12, location 13, organization 14. The JSON's own resourceType
    * says the same; this is for a code alone. */
  def resourceType(code: Int): String = code match {
    case 1 => "Immunization"
    case 2 => "AllergyIntolerance"
    case 3 => "Observation"
    case 4 => "Condition"
    case 5 => "Procedure"
    case 6 => "Medication"
    case 7 => "MedicationRequest"
    case 8 => "MedicationStatement"
    case 9 => "Patient"
    case 10 => "Practitioner"
    case 11 => "PractitionerRole"
    case 12 => "Encounter"
    case 13 => "Location"
    case 14 => "Organization"
    case _ => "Unknown"
  }

  /** A medical resource as a MedicalRecord read as `asked`, its source among `sources` (by id), or known by its id
    * alone where it is not. */
  def medical(r: ConnectMedical, asked: MedicalType, sources: Map[String, MedicalSource]): MedicalRecord =
    MedicalRecord(r.id, medicalType(r.kindCode).getOrElse(asked), resourceType(r.fhirType), r.json, r.fhirVersion,
      sources.getOrElse(r.source, MedicalSource.known(r.source)))
}
