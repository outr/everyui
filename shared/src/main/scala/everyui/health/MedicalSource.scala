package everyui.health

/** Where medical records came from: the store's `id` for the source, the app that wrote them (its package on
  * Android), the name it gave the source (a clinic, a health system), the FHIR server's base address and FHIR version,
  * and when it last wrote, in milliseconds since 1970. Where the source could not be read only its `id` is known, the
  * rest empty. */
case class MedicalSource(id: String, app: String, name: String, fhirBaseUri: String, fhirVersion: String,
                         updated: Option[Long])

object MedicalSource {
  /** A source known by its `id` alone. */
  def known(id: String): MedicalSource = MedicalSource(id, "", "", "", "", None)
}
