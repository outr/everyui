package everyui.health

import android.content.{ActivityNotFoundException, Context, Intent}
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.{HealthConnectClient, PermissionController}
import everyui.activity.ServiceRuntime
import everyui.async.Task
import everyui.render.{ActivityResults, Host, Permissions, Platform}
import scala.jdk.CollectionConverters.*

/** Health Connect behind `everyui.health.Health`, read through the client library (connect-client), whose suspend
  * functions are called through Suspended and read by HealthReader. Found by the backend by its name
  * (`everyui.render.HealthAccess`), so an app without this module has no client library at all.
  *
  * Health Connect is part of Android from 14 (an app from Google Play on 9 to 13, which `openUpdate` installs or
  * updates); before 9 there is none, and the library is never touched. Its permissions are asked through the
  * library's own contract: on 14 and later Android's permission prompt, which the backend asks as any other
  * (`Permissions`), and before it the Health Connect app's screen, started for its answer (`ActivityResults`). Either
  * way the grants are read again afterwards rather than taken from the screen's answer, so they are what Health
  * Connect holds. Reading in the background is asked on its own, after the rest, and only where some was granted.
  *
  * Nothing here needs the activity but a request: with the app closed (a `BackgroundApp`'s work) the application's
  * context reads, and Health Connect refuses a read there unless reading in the background was granted (answered
  * HealthNotGranted). Answers come on the thread that draws. */
object HealthConnect extends HealthStore {
  private val provider = "com.google.android.apps.healthdata"
  // the action and extra ActivityResultContracts.RequestMultiplePermissions makes its intent with, which a
  // ComponentActivity asks as runtime permissions rather than starting (and so does this)
  private val askAction = "androidx.activity.result.contract.action.REQUEST_PERMISSIONS"
  private val askExtra = "androidx.activity.result.contract.extra.PERMISSIONS"
  @volatile private var made: HealthConnectClient = null

  private def context: Context = ServiceRuntime.context

  private def status(): Int =
    if (Build.VERSION.SDK_INT < ConnectStatus.minSdk) 0
    else try HealthConnectClient.getSdkStatus(context) catch { case _: Throwable => 0 }

  private def availabilityNow(): HealthAvailability = ConnectStatus.availability(Build.VERSION.SDK_INT, status())

  /** The client, made once Health Connect is there (the library refuses to make one before). */
  private def client(): Either[HealthFailure, HealthConnectClient] = availabilityNow() match {
    case HealthAvailability.Installed =>
      try {
        if (made == null) made = HealthConnectClient.getOrCreate(context)
        Right(made)
      }
      catch { case t: Throwable => Left(HealthFailures.of(t, changes = false)) }
    case HealthAvailability.NeedsUpdate => Left(HealthFailure.HealthNeedsUpdate)
    case HealthAvailability.Unsupported => Left(HealthFailure.HealthUnsupported)
  }

  private def reader(): Either[HealthFailure, HealthReader] =
    client().map(c => new HealthReader(new AndroidConnectClient(c)))

  private def featuresNow(): HealthFeatures = client() match {
    case Right(c) =>
      try {
        val features = c.getFeatures
        ConnectStatus.features(features.getFeatureStatus)
      }
      catch { case _: Throwable => HealthFeatures.none }
    case Left(_) => HealthFeatures.none
  }

  /** `run` with the reader, its answer handed back on the thread that draws; a failure to reach the store, or a throw
    * before the library answered, answered as a HealthFailure. */
  private def withReader[T](run: (HealthReader, Either[HealthFailure, T] => Unit) => Unit): Task[Either[HealthFailure, T]] =
    Task.async[Either[HealthFailure, T]] { done =>
      val back: Either[HealthFailure, T] => Unit = answer => Platform.later(() => done(answer))
      reader() match {
        case Left(f) => back(Left(f))
        case Right(r) =>
          try run(r, back)
          catch { case t: Throwable => back(Left(HealthFailures.of(t, changes = false))) }
      }
    }

  def availability(): Task[HealthAvailability] = Task(availabilityNow())

  def features(): Task[HealthFeatures] = Task(featuresNow())

  def granted(): Task[Either[HealthFailure, HealthGrants]] = withReader[HealthGrants]((r, done) => r.granted(done))

  def request(types: Set[HealthType], medical: Set[MedicalType], background: Boolean,
              history: Boolean): Task[Either[HealthFailure, HealthGrants]] =
    withReader[HealthGrants] { (r, done) =>
      val offered = featuresNow()
      val data = HealthPermissions.wanted(types, if (offered.medical) medical else Set.empty,
        history && offered.history)
      ask(r, data) { () =>
        if (background && offered.background) r.granted {
          case Right(held) if held.types.nonEmpty || held.medical.nonEmpty =>
            Platform.later(() => ask(r, Set(HealthPermissions.background))(() => r.granted(done)))
          case other => done(other)
        }
        else r.granted(done)
      }
    }

  /** The permissions of `wanted` not held yet asked for, then `after`, on the thread that draws. Only what the
    * manifest declares can be granted, so what it does not is never asked (and logged); with no window nothing is
    * asked. */
  private def ask(r: HealthReader, wanted: Set[String])(after: () => Unit): Unit = {
    val declared = wanted.filter(Permissions.declared)
    val undeclared = wanted -- declared
    if (undeclared.nonEmpty)
      Platform.log("health: not declared in the manifest, so not asked (everyuiHealth): " + undeclared.mkString(", "))
    r.held { answer =>
      Platform.later { () =>
        val missing = declared -- answer.toOption.getOrElse(Set.empty)
        val activity = Host.activity
        if (missing.isEmpty || activity == null) after()
        else {
          val contract: ActivityResultContract[java.util.Set[String], java.util.Set[String]] =
            PermissionController.createRequestPermissionResultContract()
          val intent = contract.createIntent(activity, missing.asJava)
          if (intent.getAction == askAction)
            Permissions.askAll(Option(intent.getStringArrayExtra(askExtra)).map(_.toList).getOrElse(missing.toList))(_ =>
              after())
          else if (!ActivityResults.start(intent)((_, _) => after())) after()
        }
      }
    }
  }

  def read(kind: HealthType, from: Long, to: Long): Task[Either[HealthFailure, List[HealthRecord]]] =
    withReader[List[HealthRecord]]((r, done) => r.read(kind, from, to, done))

  def readMedical(kind: MedicalType): Task[Either[HealthFailure, List[MedicalRecord]]] =
    withReader[List[MedicalRecord]] { (r, done) =>
      if (!featuresNow().medical) done(Left(HealthFailure.HealthUnsupported))
      else r.readMedical(kind, done)
    }

  def changesToken(types: Set[HealthType]): Task[Either[HealthFailure, String]] =
    withReader[String]((r, done) => r.changesToken(types, done))

  def changes(token: String): Task[Either[HealthFailure, HealthChanges]] =
    withReader[HealthChanges]((r, done) => r.changes(token, done))

  /** Health Connect's listing in Google Play, as Google asks it opened (its onboarding after the install); the web's
    * listing where there is no Play Store. */
  def openUpdate(): Unit = {
    val from: Context = if (Host.activity != null) Host.activity else context
    val market = new Intent(Intent.ACTION_VIEW).setPackage("com.android.vending")
      .setData(Uri.parse("market://details?id=" + provider + "&url=healthconnect%3A%2F%2Fonboarding"))
      .putExtra("overlay", true).putExtra("callerId", from.getPackageName)
    val web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + provider))
    if (Host.activity == null) {
      market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try from.startActivity(market)
    catch {
      case _: ActivityNotFoundException =>
        try from.startActivity(web)
        catch { case t: Throwable => Platform.logError("health: nothing opens Health Connect's listing", t) }
    }
  }

  /** Health Connect's page for this app, where the person grants and takes back what it reads. */
  def openSettings(): Unit = client() match {
    case Right(_) =>
      val from: Context = if (Host.activity != null) Host.activity else context
      try {
        val intent = HealthConnectClient.getHealthConnectManageDataIntent(from)
        if (Host.activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        from.startActivity(intent)
      }
      catch { case t: Throwable => Platform.logError("health: Health Connect's settings would not open", t) }
    case Left(_) => ()
  }
}
