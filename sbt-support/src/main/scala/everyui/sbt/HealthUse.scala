package everyui.sbt

/** What an app's build says of the health data it reads (`everyuiHealth`), for what sbt-everyui writes from it into
  * the Android manifest: Health Connect's read permission for each of `types` and `medical` (named as
  * `everyui.health.HealthType`'s and `MedicalType`'s cases: "Sleep", "HeartRate", "Conditions"...), reading in the
  * background with `background` (heard in the app's BackgroundApp, so it needs `everyuiBackground`), reading further
  * back than 30 days with `history`; the activity Health Connect opens to show the app's privacy policy
  * (`everyuiHealthPrivacyPolicy`) with its alias for Android 14's permission usage, and the policy's address; Health
  * Connect's package among those the app may see (`<queries>`), and the client library's own service, which a Gradle
  * build would merge in from its archive. Declaring a permission asks the person nothing; `Health.request` asks.
  *
  * An app that names none gets none of it, and needs neither everyui-health-android nor the client library. Plain
  * Scala, no sbt, so its names are checked against the runtime's (HealthPermissions) on a plain JVM. */
case class HealthUse(types: Seq[String], medical: Seq[String] = Nil, background: Boolean = false,
                     history: Boolean = false)

object HealthUse {
  /** Health Connect's own package, which the app must be able to see to reach it on Android 9 to 13. */
  val provider: String = "com.google.android.apps.healthdata"
  /** The store everyui-android finds by its name (HealthAccess). */
  val storeClass: String = "everyui.health.HealthConnect"
  val policyActivity: String = "everyui.health.HealthPolicyActivity"
  val usageAlias: String = "everyui.health.HealthPermissionUsage"
  /** The application's meta-data naming the privacy policy (HealthPolicyActivity.meta). */
  val policyMeta: String = "everyui.health.privacyPolicy"
  /** The client library's service, declared by its archive's manifest, which this build does not merge. */
  val sdkService: String = "androidx.health.platform.client.impl.sdkservice.HealthDataSdkService"
  val rationaleAction: String = "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"

  val backgroundPermission: String = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
  val historyPermission: String = "android.permission.health.READ_HEALTH_DATA_HISTORY"

  /** Each record type, by HealthType's name, and its read permission. */
  val readPermissions: Map[String, String] = Map(
    "Sleep" -> "android.permission.health.READ_SLEEP",
    "HeartRate" -> "android.permission.health.READ_HEART_RATE",
    "RestingHeartRate" -> "android.permission.health.READ_RESTING_HEART_RATE",
    "HeartRateVariability" -> "android.permission.health.READ_HEART_RATE_VARIABILITY",
    "Steps" -> "android.permission.health.READ_STEPS",
    "Weight" -> "android.permission.health.READ_WEIGHT",
    "BloodPressure" -> "android.permission.health.READ_BLOOD_PRESSURE",
    "BloodGlucose" -> "android.permission.health.READ_BLOOD_GLUCOSE",
    "BodyTemperature" -> "android.permission.health.READ_BODY_TEMPERATURE",
    "OxygenSaturation" -> "android.permission.health.READ_OXYGEN_SATURATION")

  /** Each medical type, by MedicalType's name, and its read permission. */
  val medicalPermissions: Map[String, String] = Map(
    "Allergies" -> "android.permission.health.READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES",
    "Conditions" -> "android.permission.health.READ_MEDICAL_DATA_CONDITIONS",
    "LabResults" -> "android.permission.health.READ_MEDICAL_DATA_LABORATORY_RESULTS",
    "Medications" -> "android.permission.health.READ_MEDICAL_DATA_MEDICATIONS",
    "PersonalDetails" -> "android.permission.health.READ_MEDICAL_DATA_PERSONAL_DETAILS",
    "PractitionerDetails" -> "android.permission.health.READ_MEDICAL_DATA_PRACTITIONER_DETAILS",
    "Pregnancy" -> "android.permission.health.READ_MEDICAL_DATA_PREGNANCY",
    "Procedures" -> "android.permission.health.READ_MEDICAL_DATA_PROCEDURES",
    "SocialHistory" -> "android.permission.health.READ_MEDICAL_DATA_SOCIAL_HISTORY",
    "Vaccines" -> "android.permission.health.READ_MEDICAL_DATA_VACCINES",
    "Visits" -> "android.permission.health.READ_MEDICAL_DATA_VISITS",
    "VitalSigns" -> "android.permission.health.READ_MEDICAL_DATA_VITAL_SIGNS")

  /** What is wrong with `use`, its privacy policy `policy` and whether the app has a BackgroundApp (`background`):
    * a type or a medical type no one knows, nothing to read, no policy (Health Connect links to it, and Google Play
    * wants it) or one that is not a web address, background reading with nothing to hear it. None is a list empty. */
  def problems(use: HealthUse, policy: String, background: Boolean): Seq[String] =
    use.types.filterNot(readPermissions.contains).map(t =>
      s"everyuiHealth names a type there is none of, \"$t\" (${readPermissions.keys.toSeq.sorted.mkString(", ")})") ++
      use.medical.filterNot(medicalPermissions.contains).map(t =>
        s"everyuiHealth names a medical type there is none of, \"$t\" (${medicalPermissions.keys.toSeq.sorted.mkString(", ")})") ++
      (if (use.types.isEmpty && use.medical.isEmpty) Seq("everyuiHealth names no type to read") else Nil) ++
      (if (policy.trim.isEmpty) Seq("everyuiHealth needs everyuiHealthPrivacyPolicy: the address of the app's privacy " +
        "policy, which Health Connect links to from its permissions and Google Play requires")
      else if (!policy.trim.startsWith("https://") && !policy.trim.startsWith("http://"))
        Seq(s"everyuiHealthPrivacyPolicy is not a web address: $policy")
      else Nil) ++
      (if (use.background && !background) Seq("everyuiHealth's background reading needs everyuiBackground: the " +
        "BackgroundApp the reads run in") else Nil)

  /** The Android permissions `use` declares, in a settled order: the types', the medical types', then background and
    * history. */
  def permissions(use: HealthUse): Seq[String] =
    (use.types.flatMap(readPermissions.get) ++ use.medical.flatMap(medicalPermissions.get)).distinct ++
      (if (use.background) Seq(backgroundPermission) else Nil) ++ (if (use.history) Seq(historyPermission) else Nil)

  private def xml(s: String): String = s.flatMap {
    case '&' => "&amp;"
    case '<' => "&lt;"
    case '>' => "&gt;"
    case '"' => "&quot;"
    case '\'' => "&apos;"
    case c => c.toString
  }

  /** The application's entries: the policy's address, the activity and its alias, and the client library's service. */
  def entries(policy: String): String =
    s"""    <!-- Health Connect, written by sbt-everyui from everyuiHealth -->
       |    <meta-data android:name="$policyMeta" android:value="${xml(policy.trim)}" />
       |    <activity android:name="$policyActivity" android:exported="true" android:excludeFromRecents="true"
       |      android:noHistory="true" android:theme="@android:style/Theme.Translucent.NoTitleBar">
       |      <intent-filter><action android:name="$rationaleAction" /></intent-filter>
       |    </activity>
       |    <activity-alias android:name="$usageAlias" android:exported="true" android:targetActivity="$policyActivity"
       |      android:permission="android.permission.START_VIEW_PERMISSION_USAGE">
       |      <intent-filter>
       |        <action android:name="android.intent.action.VIEW_PERMISSION_USAGE" />
       |        <category android:name="android.intent.category.HEALTH_PERMISSIONS" />
       |      </intent-filter>
       |    </activity-alias>
       |    <service android:name="$sdkService" android:enabled="true" android:exported="true">
       |      <intent-filter><action android:name="androidx.health.platform.client.ACTION_BIND_SDK_SERVICE" /></intent-filter>
       |    </service>
       |""".stripMargin

  /** `manifest` with what `use` needs, or as it is where the app names none: the permissions it does not declare
    * already and Health Connect's package among its queries before its application, each on a line of its own at the
    * application's indent, and the entries at the end of the application. It must have one. */
  def manifest(manifest: String, use: Option[HealthUse], policy: String): Either[String, String] = use match {
    case None => Right(manifest)
    case Some(health) =>
      val start = manifest.indexOf("<application")
      val end = manifest.lastIndexOf("</application>")
      if (start < 0 || end < 0) Left("the app's AndroidManifest.xml has no application to put Health Connect's entries in")
      else {
        def lineOf(at: Int): Int = {
          val line = manifest.lastIndexOf('\n', at) + 1
          if (manifest.substring(line, at).trim.isEmpty) line else at
        }
        val startAt = lineOf(start)
        val endAt = lineOf(end)
        val indent = manifest.substring(startAt, start).takeWhile(_ == ' ')
        val uses = permissions(health).filterNot(p => manifest.contains("\"" + p + "\""))
          .map(p => s"""$indent<uses-permission android:name="$p" />\n""").mkString
        val queries =
          if (manifest.contains("<package android:name=\"" + provider + "\"")) ""
          else s"""$indent<queries><package android:name="$provider" /></queries>\n"""
        val own = if (manifest.contains("\"" + policyActivity + "\"")) "" else entries(policy)
        Right(manifest.substring(0, startAt) + uses + queries + manifest.substring(startAt, endAt) + own +
          manifest.substring(endAt))
      }
  }

  /** The shrinker's rules: the store everyui-android loads by name, what the manifest names, and the part of
    * androidx.activity the client library's permission contract is (ActivityResultContract), whose archive reaches
    * for libraries an EveryUI app does not carry (ViewModel, SavedState, navigation events), none of which the
    * contract uses. The client library's own rules come with its archive. */
  def rules: String =
    "# Health Connect, written by sbt-everyui from everyuiHealth: the store EveryUI loads by name, what the manifest\n" +
      "# names, and what androidx.activity reaches for that the permission contract never uses.\n" +
      s"-keep class $storeClass$$ { *; }\n" +
      s"-keep class $policyActivity { <init>(); }\n" +
      s"-keep class $sdkService { <init>(); }\n" +
      """-dontwarn androidx.savedstate.**
        |-dontwarn androidx.lifecycle.viewmodel.**
        |-dontwarn androidx.lifecycle.ViewModel*
        |-dontwarn androidx.lifecycle.HasDefaultViewModelProviderFactory
        |-dontwarn androidx.lifecycle.SavedStateHandle*
        |-dontwarn androidx.lifecycle.SavedStateViewModelFactory
        |-dontwarn androidx.navigationevent.**
        |-dontwarn androidx.core.viewtree.**
        |""".stripMargin
}
