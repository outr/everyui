package everyui.health

/** A medical record (`Health.readMedical`): one FHIR resource, as JSON, as its source wrote it. `id` is the
  * resource's own id (unique within its source and resource type), `kind` the medical type it was read as,
  * `resourceType` the FHIR type ("Observation", "Condition", "Immunization"...), `fhirVersion` its version ("4.0.1"),
  * and `source` where it came from. EveryUI reads the JSON no further: it is the app's to parse. */
case class MedicalRecord(id: String, kind: MedicalType, resourceType: String, json: String, fhirVersion: String,
                         source: MedicalSource)
