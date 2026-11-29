package everyui.render

import everyui.Permission
import everyui.location.{LocationAnswer, Position, VisitOptions}
import everyui.qt.{Abi, Host, Ids}

import scala.collection.mutable

/** Where the device is (`everyui.location.Location`): the desktop portal's Location (a session the person allows as it
  * starts), else GeoClue. Opt-in, as ruled: nothing here asks by itself, and declaring a use of it asks nothing; only
  * `permit`, `current` and `watch`, which the app calls, start a session, and so ask. The person's answer is known only
  * from a session's, so the permission is NotAsked until one has been started this run. No background location on a
  * desktop, and no visits. */
object LocationAccess {
  private var said: Permission = Permission.NotAsked
  private var last: Option[Position] = None
  private var next = 1L
  private val heard = mutable.LongMap.empty[LocationAnswer => Unit]
  private var listening = false

  def supported(): Boolean = Abi.eui_location_supported() != 0

  /** As the last session this run found it, without asking. */
  def permission(done: Permission => Unit): Unit = done(if (supported()) said else Permission.Refused)

  /** Asked, by a session started and stopped at its first answer. */
  def permit(done: Boolean => Unit): Unit = current(precise = false, 30.0, a => done(a.isInstanceOf[LocationAnswer.Located]))

  /** One fix, the session stopped at it, or after `timeout` seconds with none (unavailable). */
  def current(precise: Boolean, timeout: Double, done: LocationAnswer => Unit): Unit = {
    var answered = false
    var stop: () => Unit = () => ()
    def once(a: LocationAnswer): Unit = if (!answered) {
      answered = true
      stop()
      done(a)
    }
    stop = watch(precise, 0.0, once)
    Platform.after(timeout, () => once(LocationAnswer.LocationUnavailable))
  }

  /** Each fix as the device moves `distance` metres, until what is answered is called. */
  def watch(precise: Boolean, distance: Double, answer: LocationAnswer => Unit): () => Unit =
    if (!supported()) {
      answer(LocationAnswer.LocationUnsupported)
      () => ()
    }
    else {
      listen()
      val token = next
      next += 1
      heard(token) = answer
      Abi.eui_location_start(token, if (precise) 1 else 0, distance)
      () => if (heard.remove(token).nonEmpty) Abi.eui_location_stop(token)
    }

  def backgroundPermission(done: Permission => Unit): Unit = done(Permission.Refused)
  def permitBackground(done: Boolean => Unit): Unit = done(false)
  def lastKnown(done: Option[Position] => Unit): Unit = done(last)
  def visitsSupported(): Boolean = false
  def visitsStart(options: VisitOptions): Boolean = false
  def visitsStop(): Unit = ()
  def visitsCheck(delay: Double): Unit = ()

  // the layer's news of each session (EUI_LOCATION): a fix, or why there is none
  private def listen(): Unit = if (!listening) {
    listening = true
    Host.onWindow(Ids.Location, (token, failed, text) => heard.get(token.toLong).foreach { f =>
      if (failed != 0.0) {
        val a = text match {
          case "denied" =>
            said = Permission.Refused
            LocationAnswer.LocationDenied
          case "unsupported" => LocationAnswer.LocationUnsupported
          case _ => LocationAnswer.LocationUnavailable
        }
        if (a != LocationAnswer.LocationUnavailable) heard.remove(token.toLong)
        f(a)
      }
      else text.split(' ').flatMap(_.toDoubleOption) match {
        case Array(lat, lon, accuracy, altitude, speed, heading, ms) =>
          said = Permission.Granted
          def known(v: Double): Option[Double] = if (v < -1e300 || v < 0.0 && v == -1.0) None else Some(v)
          val p = Position(lat, lon, accuracy, if (altitude < -1e300) None else Some(altitude), known(heading),
            known(speed), ms.toLong)
          last = Some(p)
          f(LocationAnswer.Located(p))
        case _ => ()
      }
    })
  }
}
