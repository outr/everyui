package everyui.health

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.changes.{DeletionChange, UpsertionChange}
import androidx.health.connect.client.records.{BloodGlucoseRecord, BloodPressureRecord, BodyTemperatureRecord,
  HeartRateRecord, HeartRateVariabilityRmssdRecord, MedicalDataSource, OxygenSaturationRecord, Record,
  RestingHeartRateRecord, SleepSessionRecord, StepsRecord, WeightRecord}
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.{ChangesTokenRequest, ReadMedicalResourcesInitialRequest,
  ReadMedicalResourcesPageRequest, ReadMedicalResourcesRequest, ReadRecordsRequest}
import androidx.health.connect.client.response.{ChangesResponse, ReadMedicalResourcesResponse, ReadRecordsResponse}
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import kotlin.jvm.JvmClassMappingKt
import kotlin.reflect.KClass
import scala.jdk.CollectionConverters.*

/** HealthReader's calls over the client library: each suspend function called through Suspended, its answer read
  * into the plain forms (ConnectRead for records). Pages are Health Connect's default size, 1000. */
final class AndroidConnectClient(client: HealthConnectClient) extends ConnectClient {
  private val pageSize = 1000

  def held(done: Either[Throwable, Set[String]] => Unit): Unit =
    Suspended.call[java.util.Set[String]](c => client.getPermissionController.getGrantedPermissions(c)) { answer =>
      done(answer.map(_.asScala.toSet))
    }

  def readPage(kind: HealthType, from: Long, to: Long, page: Option[String],
               done: Either[Throwable, ConnectPage] => Unit): Unit = kind match {
    case HealthType.Sleep => readOf(classOf[SleepSessionRecord], from, to, page, done)
    case HealthType.HeartRate => readOf(classOf[HeartRateRecord], from, to, page, done)
    case HealthType.RestingHeartRate => readOf(classOf[RestingHeartRateRecord], from, to, page, done)
    case HealthType.HeartRateVariability => readOf(classOf[HeartRateVariabilityRmssdRecord], from, to, page, done)
    case HealthType.Steps => readOf(classOf[StepsRecord], from, to, page, done)
    case HealthType.Weight => readOf(classOf[WeightRecord], from, to, page, done)
    case HealthType.BloodPressure => readOf(classOf[BloodPressureRecord], from, to, page, done)
    case HealthType.BloodGlucose => readOf(classOf[BloodGlucoseRecord], from, to, page, done)
    case HealthType.BodyTemperature => readOf(classOf[BodyTemperatureRecord], from, to, page, done)
    case HealthType.OxygenSaturation => readOf(classOf[OxygenSaturationRecord], from, to, page, done)
  }

  private def readOf[R <: Record](cls: Class[R], from: Long, to: Long, page: Option[String],
                                  done: Either[Throwable, ConnectPage] => Unit): Unit = {
    val request = new ReadRecordsRequest[R](JvmClassMappingKt.getKotlinClass(cls),
      TimeRangeFilter.between(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to)),
      java.util.Collections.emptySet[DataOrigin](), true, pageSize, page.orNull)
    Suspended.call[ReadRecordsResponse[R]](c => client.readRecords(request, c)) { answer =>
      done(answer.map(r => ConnectPage(r.getRecords.asScala.toList.flatMap(ConnectRead.of), Option(r.getPageToken))))
    }
  }

  private def kotlinClass(kind: HealthType): KClass[? <: Record] = kind match {
    case HealthType.Sleep => JvmClassMappingKt.getKotlinClass(classOf[SleepSessionRecord])
    case HealthType.HeartRate => JvmClassMappingKt.getKotlinClass(classOf[HeartRateRecord])
    case HealthType.RestingHeartRate => JvmClassMappingKt.getKotlinClass(classOf[RestingHeartRateRecord])
    case HealthType.HeartRateVariability => JvmClassMappingKt.getKotlinClass(classOf[HeartRateVariabilityRmssdRecord])
    case HealthType.Steps => JvmClassMappingKt.getKotlinClass(classOf[StepsRecord])
    case HealthType.Weight => JvmClassMappingKt.getKotlinClass(classOf[WeightRecord])
    case HealthType.BloodPressure => JvmClassMappingKt.getKotlinClass(classOf[BloodPressureRecord])
    case HealthType.BloodGlucose => JvmClassMappingKt.getKotlinClass(classOf[BloodGlucoseRecord])
    case HealthType.BodyTemperature => JvmClassMappingKt.getKotlinClass(classOf[BodyTemperatureRecord])
    case HealthType.OxygenSaturation => JvmClassMappingKt.getKotlinClass(classOf[OxygenSaturationRecord])
  }

  def changesToken(kinds: Set[HealthType], done: Either[Throwable, String] => Unit): Unit = {
    val types = new java.util.HashSet[KClass[? <: Record]]()
    kinds.foreach(k => types.add(kotlinClass(k)))
    val request = new ChangesTokenRequest(types, java.util.Collections.emptySet[DataOrigin]())
    Suspended.call[String](c => client.getChangesToken(request, c))(done)
  }

  def changes(token: String, done: Either[Throwable, ConnectChanges] => Unit): Unit =
    Suspended.call[ChangesResponse](c => client.getChanges(token, c)) { answer =>
      done(answer.map { r =>
        val all = r.getChanges.asScala.toList
        ConnectChanges(all.collect { case u: UpsertionChange => u.getRecord }.flatMap(ConnectRead.of),
          all.collect { case d: DeletionChange => d.getRecordId }, Option(r.getNextChangesToken).getOrElse(""),
          r.hasMore(), r.getChangesTokenExpired)
      })
    }

  def medicalPage(kind: MedicalType, page: Option[String], done: Either[Throwable, ConnectMedicalPage] => Unit): Unit = {
    val request: ReadMedicalResourcesRequest = page match {
      case Some(token) => new ReadMedicalResourcesPageRequest(token, pageSize)
      case None => new ReadMedicalResourcesInitialRequest(HealthRecords.medicalCode(kind),
        java.util.Collections.emptySet[String](), pageSize)
    }
    Suspended.call[ReadMedicalResourcesResponse](c => client.readMedicalResources(request, c)) { answer =>
      done(answer.map { r =>
        val resources = r.getMedicalResources.asScala.toList.map { m =>
          val fhir = m.getFhirResource
          val v = m.getFhirVersion
          ConnectMedical(fhir.getId, m.getType, m.getDataSourceId, fhir.getType, fhir.getData,
            s"${v.getMajor}.${v.getMinor}.${v.getPatch}")
        }
        ConnectMedicalPage(resources, Option(r.getNextPageToken))
      })
    }
  }

  def medicalSources(ids: List[String], done: Either[Throwable, List[MedicalSource]] => Unit): Unit = {
    val wanted: java.util.List[String] = ids.asJava
    Suspended.call[java.util.List[MedicalDataSource]](c => client.getMedicalDataSources(wanted, c)) { answer =>
      done(answer.map(_.asScala.toList.map { s =>
        val v = s.getFhirVersion
        MedicalSource(s.getId, s.getPackageName, Option(s.getDisplayName).getOrElse(""),
          Option(s.getFhirBaseUri).map(_.toString).getOrElse(""),
          if (v == null) "" else s"${v.getMajor}.${v.getMinor}.${v.getPatch}",
          Option(s.getLastDataUpdateTime).map(_.toEpochMilli))
      }))
    }
  }
}
