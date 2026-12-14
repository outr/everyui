package everyui.health

import androidx.health.connect.client.records.{BloodGlucoseRecord, BloodPressureRecord, BodyTemperatureRecord,
  HeartRateRecord, HeartRateVariabilityRmssdRecord, OxygenSaturationRecord, Record, RestingHeartRateRecord,
  SleepSessionRecord, StepsRecord, WeightRecord}
import androidx.health.connect.client.records.metadata.Metadata
import java.time.Instant
import scala.jdk.CollectionConverters.*

/** A record of the client library read into a ConnectRecord, each value in Health Connect's own unit; None for a type
  * HealthType does not cover (a change to one, where a token's types were wider). */
object ConnectRead {
  private def millis(i: Instant): Long = if (i == null) 0L else i.toEpochMilli

  private def base(kind: HealthType, m: Metadata, start: Instant, end: Instant): ConnectRecord =
    ConnectRecord(kind, m.getId, millis(start), millis(end), Option(m.getDataOrigin).map(_.getPackageName).getOrElse(""),
      Option(m.getDevice).map(d => ConnectDevice(d.getType, Option(d.getManufacturer), Option(d.getModel))),
      m.getRecordingMethod, millis(m.getLastModifiedTime))

  def of(record: Record): Option[ConnectRecord] = record match {
    case r: SleepSessionRecord =>
      Some(base(HealthType.Sleep, r.getMetadata, r.getStartTime, r.getEndTime).copy(
        stages = r.getStages.asScala.toList.map(s => ConnectStage(millis(s.getStartTime), millis(s.getEndTime), s.getStage)),
        title = Option(r.getTitle), notes = Option(r.getNotes)))
    case r: HeartRateRecord =>
      Some(base(HealthType.HeartRate, r.getMetadata, r.getStartTime, r.getEndTime).copy(
        samples = r.getSamples.asScala.toList.map(s => ConnectSample(millis(s.getTime), s.getBeatsPerMinute.toDouble))))
    case r: RestingHeartRateRecord =>
      Some(base(HealthType.RestingHeartRate, r.getMetadata, r.getTime, r.getTime).copy(amount = r.getBeatsPerMinute.toDouble))
    case r: HeartRateVariabilityRmssdRecord =>
      Some(base(HealthType.HeartRateVariability, r.getMetadata, r.getTime, r.getTime)
        .copy(amount = r.getHeartRateVariabilityMillis))
    case r: StepsRecord =>
      Some(base(HealthType.Steps, r.getMetadata, r.getStartTime, r.getEndTime).copy(amount = r.getCount.toDouble))
    case r: WeightRecord =>
      Some(base(HealthType.Weight, r.getMetadata, r.getTime, r.getTime).copy(amount = r.getWeight.getKilograms))
    case r: BloodPressureRecord =>
      Some(base(HealthType.BloodPressure, r.getMetadata, r.getTime, r.getTime).copy(
        amount = r.getSystolic.getMillimetersOfMercury, second = r.getDiastolic.getMillimetersOfMercury,
        codes = List(r.getBodyPosition, r.getMeasurementLocation)))
    case r: BloodGlucoseRecord =>
      Some(base(HealthType.BloodGlucose, r.getMetadata, r.getTime, r.getTime).copy(
        amount = r.getLevel.getMillimolesPerLiter, codes = List(r.getRelationToMeal, r.getSpecimenSource)))
    case r: BodyTemperatureRecord =>
      Some(base(HealthType.BodyTemperature, r.getMetadata, r.getTime, r.getTime).copy(
        amount = r.getTemperature.getCelsius, codes = List(r.getMeasurementLocation)))
    case r: OxygenSaturationRecord =>
      Some(base(HealthType.OxygenSaturation, r.getMetadata, r.getTime, r.getTime).copy(amount = r.getPercentage.getValue))
    case _ => None
  }
}
