package everyui.health

/** One page of medical resources read (ReadMedicalResourcesResponse), and the token of the next, None after the last. */
case class ConnectMedicalPage(resources: List[ConnectMedical], next: Option[String])
