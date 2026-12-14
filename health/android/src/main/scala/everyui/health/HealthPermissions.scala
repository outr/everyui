package everyui.health

/** Health Connect's read permissions (HealthPermission's, written out so this is plain Scala): one a HealthType, one
  * a MedicalType, reading in the background, and reading history; what to ask for a request, and what the permissions
  * held grant. The build declares the same names from `everyuiHealth` (sbt-everyui's HealthUse), checked to agree. */
object HealthPermissions {
  val background: String = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
  val history: String = "android.permission.health.READ_HEALTH_DATA_HISTORY"

  def read(kind: HealthType): String = kind match {
    case HealthType.Sleep => "android.permission.health.READ_SLEEP"
    case HealthType.HeartRate => "android.permission.health.READ_HEART_RATE"
    case HealthType.RestingHeartRate => "android.permission.health.READ_RESTING_HEART_RATE"
    case HealthType.HeartRateVariability => "android.permission.health.READ_HEART_RATE_VARIABILITY"
    case HealthType.Steps => "android.permission.health.READ_STEPS"
    case HealthType.Weight => "android.permission.health.READ_WEIGHT"
    case HealthType.BloodPressure => "android.permission.health.READ_BLOOD_PRESSURE"
    case HealthType.BloodGlucose => "android.permission.health.READ_BLOOD_GLUCOSE"
    case HealthType.BodyTemperature => "android.permission.health.READ_BODY_TEMPERATURE"
    case HealthType.OxygenSaturation => "android.permission.health.READ_OXYGEN_SATURATION"
  }

  def medical(kind: MedicalType): String = kind match {
    case MedicalType.Allergies => "android.permission.health.READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES"
    case MedicalType.Conditions => "android.permission.health.READ_MEDICAL_DATA_CONDITIONS"
    case MedicalType.LabResults => "android.permission.health.READ_MEDICAL_DATA_LABORATORY_RESULTS"
    case MedicalType.Medications => "android.permission.health.READ_MEDICAL_DATA_MEDICATIONS"
    case MedicalType.PersonalDetails => "android.permission.health.READ_MEDICAL_DATA_PERSONAL_DETAILS"
    case MedicalType.PractitionerDetails => "android.permission.health.READ_MEDICAL_DATA_PRACTITIONER_DETAILS"
    case MedicalType.Pregnancy => "android.permission.health.READ_MEDICAL_DATA_PREGNANCY"
    case MedicalType.Procedures => "android.permission.health.READ_MEDICAL_DATA_PROCEDURES"
    case MedicalType.SocialHistory => "android.permission.health.READ_MEDICAL_DATA_SOCIAL_HISTORY"
    case MedicalType.Vaccines => "android.permission.health.READ_MEDICAL_DATA_VACCINES"
    case MedicalType.Visits => "android.permission.health.READ_MEDICAL_DATA_VISITS"
    case MedicalType.VitalSigns => "android.permission.health.READ_MEDICAL_DATA_VITAL_SIGNS"
  }

  /** The permissions a request for `types` and `medical`, and `history` where asked, needs (the background's is asked
    * on its own, after them). */
  def wanted(types: Set[HealthType], medical: Set[MedicalType], history: Boolean): Set[String] =
    types.map(read) ++ medical.map(this.medical) ++ (if (history) Set(this.history) else Set.empty[String])

  /** What the permissions `held` grant; any other Health Connect permission (a write, a type HealthType does not
    * cover) is passed over. */
  def grants(held: Set[String]): HealthGrants =
    HealthGrants(HealthType.values.toSet.filter(k => held.contains(read(k))),
      MedicalType.values.toSet.filter(k => held.contains(medical(k))), held.contains(background), held.contains(history))
}
