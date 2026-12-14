package everyui.health

/** Health Connect's state on the device, from its SDK status (HealthConnectClient.getSdkStatus: SDK_UNAVAILABLE 1,
  * SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED 2, SDK_AVAILABLE 3) and its features' (HealthConnectFeatures:
  * FEATURE_STATUS_AVAILABLE 2), written out so this is plain Scala. */
object ConnectStatus {
  /** Health Connect needs Android 9; the client library, Android 8, and EveryUI never loads it before 9. */
  val minSdk: Int = 28
  val available: Int = 3
  val updateRequired: Int = 2
  val featureAvailable: Int = 2
  val featureBackground: Int = 1
  val featureHistory: Int = 4
  val featureMedical: Int = 6

  /** The availability on Android `sdk` with the SDK status `status`: before 9 there is none whatever the status. An
    * Android before 14 without the Health Connect app from Google Play, or with one too old, needs an update. */
  def availability(sdk: Int, status: Int): HealthAvailability =
    if (sdk < minSdk) HealthAvailability.Unsupported
    else if (status == available) HealthAvailability.Installed
    else if (status == updateRequired) HealthAvailability.NeedsUpdate
    else HealthAvailability.Unsupported

  /** The features, each by whether its FEATURE_* status (`statusOf`) is available. */
  def features(statusOf: Int => Int): HealthFeatures =
    HealthFeatures(medical = statusOf(featureMedical) == featureAvailable,
      background = statusOf(featureBackground) == featureAvailable,
      history = statusOf(featureHistory) == featureAvailable)
}
