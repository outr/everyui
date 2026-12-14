package everyui.health

/** A kind of medical record (`Health.readMedical`): FHIR resources a health app or a provider wrote to the device,
  * each a permission of its own. Allergies and intolerances, conditions, laboratory results, medications, the
  * person's own details, their practitioners', pregnancy, procedures, social history, vaccines, visits and vital
  * signs. Offered only where the device's store has medical records (`HealthFeatures.medical`). */
enum MedicalType {
  case Allergies, Conditions, LabResults, Medications, PersonalDetails, PractitionerDetails, Pregnancy, Procedures,
    SocialHistory, Vaccines, Visits, VitalSigns
}
