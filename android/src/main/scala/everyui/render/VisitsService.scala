package everyui.render

import android.app.{Notification, NotificationManager, PendingIntent, Service}
import android.content.{Context, Intent}
import android.content.pm.{PackageManager, ServiceInfo}
import android.os.{Build, IBinder, PowerManager}
import everyui.location.{VisitNotice, Visits}

/** What keeps the visits' motion sensors heard with the app closed (`VisitOptions.notice`): since Android 9 an app in
  * the background is handed no sensor's events unless it runs a foreground service, and its process may be ended at any
  * time. So this one, of the "location" type, holds the process and shows the notice, and does nothing else: it fixes no
  * position of its own, and sleeps until a sensor fires. sbt-everyui declares it where the build asks for it
  * (`LocationUse(sensors = true)`).
  *
  * Android 12 and later let it start only from the app open, the device started or the app updated (`Visits.start`,
  * `Visits.resume`). Where the system ends it and does not let it start again, the visits go on by the fix every 15
  * minutes, as without it, until the app is next opened. */
class VisitsService extends Service {
  private var triggers: Option[MotionTriggers] = None

  override def onBind(intent: Intent): IBinder = null

  override def onStartCommand(intent: Intent, flags: Int, startId: Int): Int = {
    BackgroundAccess.start(this)
    try {
      // shown whatever comes of it: Android ends an app whose service was asked for and showed nothing
      val notice = Visits.notice
      show(notice.getOrElse(VisitNotice("")))
      if (notice.isEmpty) ended()
      else {
        val sensing = triggers.getOrElse {
          val made = new MotionTriggers(this, () => moved(), () => stilled())
          triggers = Some(made)
          made
        }
        VisitsService.running = Some(this)
        Visits.senses(Some(sensing.hasStill))
        Service.START_STICKY
      }
    }
    catch {
      case t: Throwable =>
        Platform.logError("visits: the service did not start; they go on without the sensors", t)
        ended()
    }
  }

  private def ended(): Int = {
    stopSelf()
    Service.START_NOT_STICKY
  }

  override def onDestroy(): Unit = {
    triggers.foreach(_.arm(moves = false, stops = false))
    triggers = None
    // unless another has come in its place already
    if (VisitsService.running.contains(this)) {
      VisitsService.running = None
      Visits.senses(None)
    }
    super.onDestroy()
  }

  private def show(notice: VisitNotice): Unit = {
    val manager = getSystemService(classOf[NotificationManager])
    NoticeChannels.ensure(manager, VisitsService.channel, notice.channel, NotificationManager.IMPORTANCE_LOW)
    val open = PendingIntent.getActivity(this, VisitsService.id,
      OngoingNotices.opening(this, notice.path, None, ""), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
    val builder = NoticeChannels.builder(this, VisitsService.channel, NotificationManager.IMPORTANCE_LOW)
      .setSmallIcon(NoticeIcon.small(this, None))
      .setContentTitle(notice.title)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setShowWhen(false)
      .setCategory(Notification.CATEGORY_SERVICE)
      .setContentIntent(open)
    if (notice.body.nonEmpty) builder.setContentText(notice.body)
    if (Build.VERSION.SDK_INT >= 29)
      startForeground(VisitsService.id, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    else startForeground(VisitsService.id, builder.build())
  }

  private def moved(): Unit = awake { done =>
    BackgroundAccess.run("visits (moving)", Visits.moved(), BackgroundAccess.receiverDeadline, ())(_ => done())
  }

  private def stilled(): Unit = awake { done =>
    Platform.log("background: visits (still)")
    try Visits.stilled()
    finally done()
  }

  /** `f` with the device held awake until it is done: a sensor wakes it only for as long as it takes to tell. */
  private def awake(f: (() => Unit) => Unit): Unit = {
    val lock = getSystemService(classOf[PowerManager]).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "everyui:visits")
    lock.setReferenceCounted(false)
    lock.acquire(BackgroundAccess.receiverDeadline + 1000L)
    f(() => if (lock.isHeld) lock.release())
  }
}

object VisitsService {
  private val channel = "everyui.visits"
  private val id = 0x5653
  // the service where it runs: its sensors are asked for by the visits' plan (LocationAccess.visitsArm)
  @volatile private var running: Option[VisitsService] = None

  /** Whether the app's manifest declares the service: only where its build asked for it. */
  private def declared(context: Context): Boolean =
    try {
      context.getPackageManager.getServiceInfo(new android.content.ComponentName(context, classOf[VisitsService]), 0) != null
    }
    catch { case _: PackageManager.NameNotFoundException => false }

  /** The service started, or its notice brought up to date, where the build declares it and the device has a motion
    * sensor; otherwise, or where Android does not let it start now, the visits go on without it. */
  def start(context: Context): Unit =
    if (!declared(context))
      Platform.log("visits: no notice: the manifest does not declare the service (LocationUse(sensors = true))")
    else if (!new MotionTriggers(context, () => (), () => ()).hasMotion)
      Platform.log("visits: no notice: the device has no motion sensor that wakes it")
    else try {
      val intent = new Intent(context, classOf[VisitsService])
      if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
    }
    catch { case t: Throwable => Platform.logError("visits: the service may not start now; they go on without it", t) }

  /** The service ended, where it runs. One asked for and not yet begun ends itself as it finds no notice to show. */
  def stop(): Unit = running.foreach(_.stopSelf())

  /** The sensors asked for, each once. Where one is refused, none is counted on. */
  def arm(motion: Boolean, still: Boolean): Unit =
    if (running.flatMap(_.triggers).exists(t => !t.arm(motion, still))) {
      Platform.log("visits: the motion sensors were refused")
      Visits.senses(None)
    }
}
