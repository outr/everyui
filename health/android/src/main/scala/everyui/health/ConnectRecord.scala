package everyui.health

/** A Health Connect record as read off the client library's class (ConnectRead), in plain values, for HealthRecords
  * to make a HealthRecord of. Kept apart from the library's classes so the mapping is checked on a plain JVM, where
  * they are not on the classpath. Times are milliseconds since 1970 (an instantaneous record's `start` and `end` the
  * same); `recording` is Metadata's RECORDING_METHOD_* and `device` its Device. `amount` is the record's value in
  * Health Connect's own unit (bpm, milliseconds, steps, kilograms, mmol/L, degrees Celsius, percent), `second` a blood
  * pressure's diastolic beside its systolic, and `codes` its coded fields: a blood pressure's body position and
  * measurement location, a blood glucose's relation to a meal and specimen source, a body temperature's measurement
  * location. */
case class ConnectRecord(kind: HealthType, id: String, start: Long, end: Long, app: String,
                         device: Option[ConnectDevice], recording: Int, modified: Long, amount: Double = 0.0,
                         second: Double = 0.0, codes: List[Int] = Nil, samples: List[ConnectSample] = Nil,
                         stages: List[ConnectStage] = Nil, title: Option[String] = None, notes: Option[String] = None)
