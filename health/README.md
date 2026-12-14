# everyui-health-android

Android's store behind `everyui.health.Health`: Health Connect, read through its client library
(`androidx.health.connect:connect-client` 1.1.0). The API itself (`Health`, `HealthType`, `MedicalType`,
`HealthRecord`, ...) is in EveryUI's shared code and answers `Unsupported` on every other platform; everyui-android
finds this store by its name (`everyui.render.HealthAccess`), so an app that does not add the module carries none of
it. How an app uses it is in CONSUMING.md, "Health Connect".

- `android/src/main/scala/everyui/health/`
  - `HealthConnect`: the store (availability, features, permission requests, reads, changes, the Play listing and
    Health Connect's settings).
  - `Suspended`, `Resumed`: the client library's suspend functions called from Scala, through a continuation with an
    empty context that completes a callback once.
  - `AndroidConnectClient`, `ConnectRead`: the library's calls and records read into plain forms (`Connect*`).
  - `HealthReader`, `HealthRecords`, `HealthPermissions`, `HealthFailures`, `ConnectStatus`, `ConnectClient` and the
    `Connect*` forms: plain Scala, checked on the JVM with the desktop's specs (`desktop/src/test/scala/everyui/health`).
  - `HealthPolicyActivity`: what Health Connect opens to show the app's privacy policy.
- sbt-everyui's `HealthUse` writes the manifest's entries and the shrinker's rules from `everyuiHealth`
  (`seo/src/test/scala/everyui/sbt/HealthUseSpec.scala`).

## Checking it on an emulator

What the specs cannot reach is the client library on a device. The check, on an emulator of Android 14 or later
(Health Connect is part of the system there; API 36 for medical records):

1. **A test app.** Any EveryUI Android app with `everyui-health-android` and `EveryUILibraries.health` on its
   classpath, a `BackgroundApp` (`everyuiBackground`), and
   `everyuiHealth := Some(HealthUse(Seq("Sleep", "HeartRate", "RestingHeartRate", "HeartRateVariability", "Steps",
   "Weight", "BloodPressure", "BloodGlucose", "BodyTemperature", "OxygenSaturation"), medical = Seq("Conditions",
   "LabResults", "Medications", "Vaccines"), background = true, history = true))` with
   `everyuiHealthPrivacyPolicy := "https://example.com/privacy"`. A screen with buttons for `availability`,
   `features`, `request`, `granted`, `read` of each type over the last 30 days, `readMedical` of each medical type,
   `changesToken` and `changes`, each answer logged in full; and work (`Work.once("health")`) that reads steps and
   logs them.
2. **Test data.** Install Google's Health Connect Toolbox (the APK from developer.android.com, "Health Connect
   Toolbox") and write records of each type with it: a sleep session with stages, a heart rate series, a resting
   heart rate, an HRV RMSSD, steps, a weight, a blood pressure with position and arm, a blood glucose with a meal and
   a specimen, a body temperature with a site, an oxygen saturation; and, on API 36, its medical records (FHIR
   resources it writes under a data source of its own). Alternatively a small app that writes the same with
   `insertRecords`.
3. **The manifest.** `aapt2 dump xmltree --file AndroidManifest.xml <apk>`: the read permissions named, the
   background and history ones, `<queries>` with `com.google.android.apps.healthdata`, `HealthPolicyActivity` with
   the rationale's action, the alias with `VIEW_PERMISSION_USAGE` and `HEALTH_PERMISSIONS` under
   `START_VIEW_PERMISSION_USAGE`, the meta-data, and `HealthDataSdkService`. An app without `everyuiHealth`: none.
4. **The steps**, logs read after each (`adb logcat -s everyui`), with no crash:
   - `availability` Installed, `features` as the emulator's Health Connect offers them;
   - `request` with every type, medical and history: Android's permission screen lists them; grant some, refuse
     others, and `granted` and the request's answer say exactly which; the background screen comes after only where
     something was granted; a third request after two refusals shows nothing, and `openSettings` opens Health
     Connect's page for the app, where a change shows in `granted`;
   - from Health Connect's permissions screen, the privacy policy link opens the policy in the browser (on 14, also
     Settings > Security & privacy > Privacy > Permission manager > the app's usage);
   - `read` of each type: every record written, its values in the units the API states (glucose in both units,
     temperature in Celsius), the writer's package (the Toolbox's), the device where given; more than 1000 steps
     records to cross a page;
   - `changesToken`, then write and delete a record in the Toolbox, then `changes`: the upsert and the deletion's id,
     `hasMore` false; a made-up token answers HealthTokenExpired;
   - `readMedical` of each medical type with data: the FHIR JSON, its resource type, the Toolbox's data source;
     where `features.medical` is false, HealthUnsupported;
   - with the app swiped away, the work's read: the steps where background reading was granted, HealthNotGranted
     after it is taken back in Health Connect's settings.
5. **Android 9 to 13**, an emulator of API 30 with Google Play: `availability` NeedsUpdate without the Health
   Connect app, `openUpdate` opens its Play listing; with it installed, the request goes through Health Connect's own
   screen (`ActivityResults`), and the reads as above. API 27 or older: Unsupported, nothing loaded.
6. **A release build** (R8): the same steps, to see the shrinker's rules keep the store, the activity, the service
   and what the library reads by reflection (its archive's rules).
