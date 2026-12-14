package everyui.health

/** Where a record came from: the app that wrote it (its package on Android), the device it was measured on where
  * that app said, how it was taken, and when the store last saw it change, in milliseconds since 1970. */
case class HealthOrigin(app: String, device: Option[HealthDevice], recording: HealthRecording, modified: Long)
