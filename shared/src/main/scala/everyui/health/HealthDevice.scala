package everyui.health

/** The device a record was measured on, as the app that wrote it described it: its kind, and its manufacturer and
  * model where given. */
case class HealthDevice(kind: HealthDeviceKind, manufacturer: Option[String], model: Option[String])
