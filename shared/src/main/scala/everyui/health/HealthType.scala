package everyui.health

/** A kind of health data the app reads (`Health.read`, `Health.request`): sleep sessions with their stages, heart
  * rate (series of samples), resting heart rate, heart rate variability (RMSSD), steps, weight, blood pressure, blood
  * glucose, body temperature and oxygen saturation. Each is a permission of its own, which the person grants or not
  * one by one, and the app's build declares those it reads (`everyuiHealth`), by these names. */
enum HealthType {
  case Sleep, HeartRate, RestingHeartRate, HeartRateVariability, Steps, Weight, BloodPressure, BloodGlucose,
    BodyTemperature, OxygenSaturation
}
