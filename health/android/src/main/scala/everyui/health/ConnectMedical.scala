package everyui.health

/** A medical resource as Health Connect gives it (MedicalResource): its FHIR resource's id, its medical type's code
  * (MEDICAL_RESOURCE_TYPE_*), its data source's id, the FHIR resource type's code (FHIR_RESOURCE_TYPE_*), the
  * resource's JSON and its FHIR version ("4.0.1"). */
case class ConnectMedical(id: String, kindCode: Int, source: String, fhirType: Int, json: String, fhirVersion: String)
