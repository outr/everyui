package everyui.location

import everyui.async.Task
import everyui.background.Background
import everyui.render.{LocationAccess, Platform}

/** The places the device stays at, told to the app's `BackgroundApp.onVisit` with the app open or closed: arrived at
  * once it has stayed long enough, departed once it has left. Started once (`start`), it goes on through the app
  * closing, the device restarting and the app updating, until `stop`. Off until the app starts them, they ask the
  * person nothing: they need the location with the app closed already given (`Location.permitBackground`, which the
  * app asks for once the person turns the feature on), `start` answers false without it, and where it is taken back
  * they stop by themselves, quietly. The location while the app is open is not touched either way.
  *
  * On an iPhone they are the system's visits (CLVisit), which wake the app as they happen. Android has none without
  * Google Play services, which EveryUI does not bring: there the positions the device fixes for any app (the passive
  * provider, which costs no power of its own) and one fixed every 15 minutes (`Work.every`) are judged by `Dwell`, so a
  * stay is told some minutes after it has lasted `minMinutes`, and a departure at the first fix away. Two options have
  * shorter stops noticed (0.1.119): `VisitOptions.fine` fixes a position about every two minutes while the device is on
  * its way, and `VisitOptions.notice` keeps EveryUI's foreground service, with which alone Android lets an app in the
  * background hear the motion sensors: a position is then fixed as the device stops and as it moves off, and none
  * while it lies still (`VisitTracker`). The web, the desktop, a Roku and an Apple TV have none (`supported` false).
  *
  * {{{
  *   Location.permitBackground().map(allowed => if (allowed) Visits.start(VisitOptions(minMinutes = 5, radius = 75.0)))
  *   // in the app's BackgroundApp
  *   override def onVisit(event: VisitEvent): Task[Unit] = event match {
  *     case VisitEvent.Arrived(v) => Places.arrived(v)
  *     case VisitEvent.Departed(v) => Places.departed(v)
  *   }
  * }}} */
object Visits {
  /** The work that fixes a position every 15 minutes (Android), and the one that looks again once a stay begun would be
    * long enough. */
  private[everyui] val workKey: String = "everyui.visits"
  private[everyui] val checkKey: String = "everyui.visits.check"
  private val optionsSetting = "everyui.visits.options"
  private val dwellSetting = "everyui.visits.dwell"
  private val trackSetting = "everyui.visits.track"
  // what the motion sensors have said: this process's, as they are heard only while it lives
  private var motion: Option[Stirring] = None
  private var stills: Boolean = false

  /** Whether this platform tells visits: an iPhone, and Android where the build names a `BackgroundApp`. */
  def supported: Boolean = LocationAccess.visitsSupported()

  /** Whether visits are being told (started, and not stopped since), kept through restarts. */
  def running: Boolean = options.nonEmpty

  /** The visit the device is on now, as last told: arrived at, and not departed from. None while it is on its way, or
    * has not yet stayed long enough. (0.1.119) */
  def current: Option[Visit] = Dwell.read(Platform.setting(dwellSetting)).filter(_.arrived).map(_.visit(None))

  /** When the last position the visits heard was fixed (on an iPhone, when the last visit was told), in milliseconds
    * since 1970, or None for none since they were started: long ago where the phone went quiet (the location turned
    * off, the app stopped by the system). While Android's motion sensors say that the device lies still, a position is
    * fixed only every two hours. (0.1.119) */
  def lastHeard: Option[Long] = Some(VisitTracker.read(Platform.setting(trackSetting)).heard).filter(_ >= 0L)

  /** Visits told from now on, as `options` judge them on Android, in place of any started before. Whether they are:
    * not where the platform has none, or the location with the app closed has not been given. */
  def start(options: VisitOptions = VisitOptions()): Boolean =
    if (!supported) {
      Platform.log("visits: none on this platform")
      false
    }
    else if (LocationAccess.visitsStart(options)) {
      Platform.saveSetting(optionsSetting, options.written)
      Platform.log("visits: started (" + options.minMinutes.toString + " minutes within " + options.radius.toString +
        " m" + (if (options.fine) ", finer on the way" else "") + ")")
      Fixes.plan()
      true
    }
    else false

  /** No more visits told, and the stay so far forgotten: the platform stops listening (Android's passive positions,
    * the work and the sensors, but for what `Geofences` still need), and a restart or an update starts nothing again. */
  def stop(): Unit = {
    Platform.saveSetting(optionsSetting, "")
    Platform.saveSetting(dwellSetting, "")
    Platform.saveSetting(trackSetting, "")
    motion = None
    stills = false
    if (supported) LocationAccess.visitsStop()
    Fixes.plan()
    Platform.log("visits: stopped")
  }

  private def options: Option[VisitOptions] = VisitOptions.read(Platform.setting(optionsSetting))

  /** The notice EveryUI's service is to show (Android), None where it is not to run. */
  private[everyui] def notice: Option[VisitNotice] = options.flatMap(_.notice)

  private def tracker: VisitTracker = VisitTracker.read(Platform.setting(trackSetting))
    .copy(dwell = Dwell.read(Platform.setting(dwellSetting)), motion = motion, stills = stills)

  private def keep(tracker: VisitTracker): Unit = {
    Platform.saveSetting(dwellSetting, tracker.dwell.map(_.written).getOrElse(""))
    Platform.saveSetting(trackSetting, tracker.written)
    motion = tracker.motion
    stills = tracker.stills
  }

  /** Visits started again where they were running, as the app starts, the device starts or the app is updated: what
    * the platform forgets then (Android's passive positions; an iPhone's delegate for the visits that woke the app). */
  private[everyui] def resume(): Unit = options.foreach { o =>
    if (!supported || !LocationAccess.visitsStart(o)) ended() else Fixes.plan()
  }

  /** Visits stopped by themselves: the location with the app closed taken back (or never given), quietly, once. */
  private[location] def ended(): Unit = {
    Platform.log("visits: stopped: the location with the app closed is not allowed")
    stop()
  }

  /** Positions judged, oldest first (Android), and what is to be told of them. A stay begun here, not long enough yet,
    * is looked at again once it would be: by the tracker where it has itself woken, else by work. */
  private[location] def judged(positions: List[Position]): List[VisitEvent] = options match {
    case None => Nil
    case Some(o) =>
      val before = tracker
      var after = before
      var events = List.empty[VisitEvent]
      positions.foreach { p =>
        val (heard, said) = after.hears(o, p)
        after = heard
        events = events ++ said
      }
      keep(after)
      if (after.motion.isEmpty && !o.fine)
        after.dwell.filter(d => !d.arrived && !before.dwell.exists(_.since == d.since)).foreach { _ =>
          LocationAccess.visitsCheck(o.minMinutes.toDouble * 60.0 + 60.0)
        }
      events
  }

  /** Android's motion sensors heard from now on, with one that tells of stopping or not, or no longer (None). */
  private[everyui] def senses(stills: Option[Boolean]): Unit = if (running) {
    keep(tracker.senses(stills, System.currentTimeMillis()))
    Fixes.plan()
  }

  /** The motion sensor fired: the device moves. */
  private[everyui] def moved(): Task[Unit] = options match {
    case None => Task.unit
    case Some(o) =>
      val (after, events) = tracker.moved(o, System.currentTimeMillis())
      keep(after)
      Fixes.plan()
      told(events)
  }

  /** The stationary sensor fired: the device has stopped. */
  private[everyui] def stilled(): Unit = if (running) {
    keep(tracker.stilled(System.currentTimeMillis()))
    Fixes.plan()
  }

  // what `Fixes` asks of the visits, each nothing where they do not run
  private[location] def tries(now: Long): Unit = if (running) keep(tracker.tries(now))
  private[location] def woke(now: Long): Unit = if (running) keep(tracker.woke(now))
  private[location] def due: Option[Long] = options.flatMap(o => tracker.due(o))
  private[location] def wake: Option[Long] = options.flatMap(o => tracker.wake(o))
  private[location] def needs(now: Long): Boolean = options.exists(o => tracker.needs(o, now))
  private[location] def resting(now: Long): Boolean = running && tracker.resting(now)

  /** The sensors wanted now, asked of the platform where it has said that it hears them (`senses`). */
  private[location] def arm(): Unit = if (motion.nonEmpty) {
    val t = tracker
    LocationAccess.visitsArm(t.wantsMotion, t.wantsStill)
  }

  /** A visit as the system itself judged it (an iPhone's), kept as the one the device is on, and told to the app. */
  private[everyui] def system(event: VisitEvent): Task[Unit] = {
    val now = System.currentTimeMillis()
    val v = event.visit
    keep(VisitTracker(dwell = event match {
      case VisitEvent.Arrived(_) => Some(Dwell(v.latitude, v.longitude, v.accuracy, v.arrived, now, 1, arrived = true))
      case VisitEvent.Departed(_) => None
    }, heard = now))
    told(List(event))
  }

  /** Each event to the app's `BackgroundApp`, one after another. */
  private[everyui] def told(events: List[VisitEvent]): Task[Unit] = events match {
    case Nil => Task.unit
    case event :: rest =>
      Platform.log("visits: " + (event match {
        case VisitEvent.Arrived(_) => "arrived"
        case VisitEvent.Departed(_) => "departed"
      }))
      Background.visit(event).flatMap(_ => told(rest))
  }
}
