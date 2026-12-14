package everyui.health

/** Whether the device has a health store the app can read (`Health.availability`): Installed, ready (on Android,
  * Health Connect, part of the system from Android 14 and an app from Google Play before); NeedsUpdate, where it must
  * be installed or updated first (`Health.openUpdate` opens its listing); Unsupported, where there is none (Android
  * before 9, a television, the web, the desktop, a Roku, an Apple TV). */
enum HealthAvailability {
  case Installed, NeedsUpdate, Unsupported
}
