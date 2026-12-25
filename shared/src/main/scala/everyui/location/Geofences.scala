package everyui.location

import everyui.async.Task
import everyui.background.Background
import everyui.render.{LocationAccess, Platform}

/** Places the app names, for a reminder as the person comes to one: arriving and leaving are told to the app's
  * `BackgroundApp.onGeofence` with the app open or closed. The places are kept, and watched through the app closing, the
  * device restarting and the app updating, until they are removed. Off until the app adds one, they ask the person
  * nothing: they need the location with the app closed already given (`Location.permitBackground`), `add` answers false
  * without it, and where it is taken back nothing is watched, quietly, until it is given again and the app starts.
  *
  * Android has them, where the build names a `BackgroundApp`; the web, the desktop, a Roku and Apple's have none
  * (`supported` false). They hear the positions the visits do (`Visits`): those the device fixes for any app, and those
  * fixed for them, as often as the nearest place is near (`GeofenceWatch`). So an arrival is told some minutes late,
  * the most (about a quarter of an hour) where the device had been still near by, and a place only passed through may
  * not be told at all.
  *
  * {{{
  *   Geofences.add(Geofence("shop:42", 51.5033, -0.1196, radius = 200.0))
  *   // in the app's BackgroundApp
  *   override def onGeofence(event: GeofenceEvent): Task[Unit] = event match {
  *     case GeofenceEvent.PlaceEntered(place, _) => Task {
  *       Geofences.remove(place.id)               // once is enough for a reminder
  *       Reminders.show(place.id)
  *     }
  *     case GeofenceEvent.PlaceLeft(_, _) => Task.unit
  *   }
  * }}} (0.1.119) */
object Geofences {
  private val placesSetting = "everyui.geofences.places"
  private val watchSetting = "everyui.geofences.watch"

  /** Whether this platform watches places: Android, where the build names a `BackgroundApp`. */
  def supported: Boolean = LocationAccess.geofencesSupported()

  /** The places named and not removed since, kept through restarts. */
  def all: List[Geofence] = watch.places.map(_.fence)

  /** Whether any place is named. */
  def running: Boolean = Platform.setting(placesSetting).nonEmpty

  /** Those of `all` the device was at when it was last heard of. */
  def inside: List[Geofence] = watch.places.filter(_.inside.contains(true)).map(_.fence)

  /** `fence` watched from now on, in place of one with its id. Whether it is: not where the platform watches none, the
    * place is wrong (`Geofence.problem`, logged), or the location with the app closed has not been given. */
  def add(fence: Geofence): Boolean =
    if (!supported) {
      Platform.log("geofences: none on this platform")
      false
    }
    else if (fence.problem.nonEmpty) {
      fence.problem.foreach(p => Platform.log("geofences: " + p))
      false
    }
    else if (!LocationAccess.geofencesStart()) false
    else {
      keep(watch.adding(fence))
      Platform.log("geofences: " + fence.id + " watched")
      Fixes.plan()
      true
    }

  /** The place `id` watched no longer; with the last of them, the platform's listening stops. */
  def remove(id: String): Unit = left(watch.removing(id))

  /** No place watched any longer. */
  def clear(): Unit = left(GeofenceWatch())

  private def left(after: GeofenceWatch): Unit = if (running) {
    keep(after)
    if (after.places.isEmpty) pause()
    Fixes.plan()
  }

  private[location] def watch: GeofenceWatch = GeofenceWatch.read(Platform.setting(watchSetting),
    Platform.setting(placesSetting).split('\n').toList.flatMap(line => GeofencePlace.read(line)))

  private def keep(watch: GeofenceWatch): Unit = {
    Platform.saveSetting(placesSetting, watch.places.map(_.written).mkString("\n"))
    Platform.saveSetting(watchSetting, if (watch.places.isEmpty) "" else watch.written)
  }

  /** The platform's listening stopped, the places kept: the last of them removed, or the location with the app closed
    * taken back. */
  private[location] def pause(): Unit = if (supported) LocationAccess.geofencesStop()

  /** The places watched again, as the app starts, the device starts or the app is updated: what the platform forgets
    * then. */
  private[everyui] def resume(): Unit = if (running && supported) {
    if (LocationAccess.geofencesStart()) Fixes.plan() else pause()
  }

  /** A position asked for (`Fixes`). */
  private[location] def tries(now: Long): Unit = if (running) keep(watch.tries(now))

  /** Positions judged, oldest first, and what is to be told of them. */
  private[location] def judged(positions: List[Position]): List[GeofenceEvent] =
    if (!running) Nil
    else {
      var after = watch
      var events = List.empty[GeofenceEvent]
      positions.foreach { p =>
        val (heard, said) = after.hears(p)
        after = heard
        events = events ++ said
      }
      keep(after)
      events
    }

  /** Each event to the app's `BackgroundApp`, one after another. */
  private[location] def told(events: List[GeofenceEvent]): Task[Unit] = events match {
    case Nil => Task.unit
    case event :: rest =>
      Platform.log("geofences: " + (event match {
        case GeofenceEvent.PlaceEntered(place, _) => "arrived at " + place.id
        case GeofenceEvent.PlaceLeft(place, _) => "left " + place.id
      }))
      Background.geofence(event).flatMap(_ => told(rest))
  }
}
