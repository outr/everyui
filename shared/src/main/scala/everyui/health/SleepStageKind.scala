package everyui.health

/** A stage of a night's sleep, as the device that recorded it told them apart: awake (in bed or not), out of bed,
  * asleep with no stage known (`Sleeping`), light, deep and REM sleep. */
enum SleepStageKind {
  case Unknown, Awake, Sleeping, OutOfBed, Light, Deep, Rem, AwakeInBed
}
