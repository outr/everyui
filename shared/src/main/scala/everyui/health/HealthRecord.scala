package everyui.health

/** A record read from the device's health store (`Health.read`, `Health.changes`), in plain units: beats a minute,
  * milliseconds, steps, kilograms, millimetres of mercury, mmol/L beside mg/dL, degrees Celsius and percent. Each has
  * the store's `id` for it (what `HealthChanges.deleted` names), its `kind`, its time from `start` to `end` in
  * milliseconds since 1970 (the same for a measurement taken at one moment, whose own field is `time`), and its
  * `origin`: the app that wrote it and the device it was measured on. Its cases' names are their own, since a Roku
  * channel's type names are global. */
sealed trait HealthRecord {
  def id: String
  def kind: HealthType
  def start: Long
  def end: Long
  def origin: HealthOrigin
}

object HealthRecord {
  /** A night's (or a nap's) sleep, with its stages where the device told them apart, and the title and notes the
    * person or the app gave it. */
  case class SleepRecord(id: String, start: Long, end: Long, stages: List[SleepStage], title: Option[String],
                         notes: Option[String], origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.Sleep
  }

  /** Heart rate over a span, as the samples measured in it. */
  case class HeartRateRecord(id: String, start: Long, end: Long, samples: List[HeartRateSample],
                             origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.HeartRate
  }

  /** The heart rate at rest, in beats a minute. */
  case class RestingHeartRateRecord(id: String, time: Long, bpm: Double, origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.RestingHeartRate
    def start: Long = time
    def end: Long = time
  }

  /** Heart rate variability as the root mean square of successive differences (RMSSD), in milliseconds. */
  case class HeartRateVariabilityRecord(id: String, time: Long, rmssdMillis: Double,
                                        origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.HeartRateVariability
    def start: Long = time
    def end: Long = time
  }

  /** Steps taken over a span. */
  case class StepsRecord(id: String, start: Long, end: Long, count: Long, origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.Steps
  }

  /** The body's weight, in kilograms. */
  case class WeightRecord(id: String, time: Long, kilograms: Double, origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.Weight
    def start: Long = time
    def end: Long = time
  }

  /** A blood pressure, systolic over diastolic in millimetres of mercury, with how the person was placed and where on
    * the body it was taken. */
  case class BloodPressureRecord(id: String, time: Long, systolic: Double, diastolic: Double,
                                 position: BloodPressurePosition, site: BloodPressureSite,
                                 origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.BloodPressure
    def start: Long = time
    def end: Long = time
  }

  /** A blood glucose, in both of the units it is read in (mmol/L, mg/dL; the store keeps mmol/L), with when it was
    * taken against a meal and what it was measured in. */
  case class BloodGlucoseRecord(id: String, time: Long, mmolPerLitre: Double, mgPerDecilitre: Double,
                                meal: GlucoseMeal, specimen: GlucoseSpecimen,
                                origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.BloodGlucose
    def start: Long = time
    def end: Long = time
  }

  /** The body's temperature, in degrees Celsius (`HealthUnits.fahrenheit` for the other), and where it was taken. */
  case class BodyTemperatureRecord(id: String, time: Long, celsius: Double, site: TemperatureSite,
                                   origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.BodyTemperature
    def start: Long = time
    def end: Long = time
  }

  /** The blood's oxygen saturation (SpO2), in percent, 0 to 100. */
  case class OxygenSaturationRecord(id: String, time: Long, percent: Double, origin: HealthOrigin) extends HealthRecord {
    def kind: HealthType = HealthType.OxygenSaturation
    def start: Long = time
    def end: Long = time
  }
}
