package everyui.health

/** How a record was taken, where the store says: measured while the person was doing it (`Active`, a workout the
  * watch recorded), in the background with nobody asking (`Automatic`, a watch's heart rate through the night), or
  * typed in by the person (`Manual`). */
enum HealthRecording {
  case Unknown, Active, Automatic, Manual
}
