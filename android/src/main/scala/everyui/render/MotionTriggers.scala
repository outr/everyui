package everyui.render

import android.content.Context
import android.hardware.{Sensor, SensorManager, TriggerEvent, TriggerEventListener}

/** The motion sensors the visits hear while EveryUI's service runs (`VisitsService`): the one that tells the device moves
  * (TYPE_SIGNIFICANT_MOTION, or TYPE_MOTION_DETECT where a device has only that), and the one that tells it has stopped
  * (TYPE_STATIONARY_DETECT, which few have). Each is one-shot, so it is asked again after it fires, and only one that
  * wakes the device is taken: another would tell of it hours later. Neither needs a permission. The step detector is
  * not used: it needs the person's leave for their physical activity, and tells of every step. `moved` and `stilled`
  * are called on the main thread, as SensorManager calls a trigger's listener. */
final class MotionTriggers(context: Context, moved: () => Unit, stilled: () => Unit) {
  private val sensors = context.getSystemService(classOf[SensorManager])
  private val motion = waking(Sensor.TYPE_SIGNIFICANT_MOTION).orElse(waking(Sensor.TYPE_MOTION_DETECT))
  private val still = waking(Sensor.TYPE_STATIONARY_DETECT)
  private var motionAsked = false
  private var stillAsked = false

  private val motionHeard = new TriggerEventListener {
    override def onTrigger(event: TriggerEvent): Unit = {
      motionAsked = false
      moved()
    }
  }
  private val stillHeard = new TriggerEventListener {
    override def onTrigger(event: TriggerEvent): Unit = {
      stillAsked = false
      stilled()
    }
  }

  private def waking(kind: Int): Option[Sensor] = Option(sensors.getDefaultSensor(kind, true))

  /** Whether the device can tell that it moves: without it nothing here is of use. */
  def hasMotion: Boolean = motion.nonEmpty

  def hasStill: Boolean = still.nonEmpty

  /** The sensors asked for from now on, each once however often this is called. False where one was refused. */
  def arm(moves: Boolean, stops: Boolean): Boolean = {
    motion.foreach(s => motionAsked = asked(s, motionHeard, motionAsked, moves))
    still.foreach(s => stillAsked = asked(s, stillHeard, stillAsked, stops))
    (motionAsked || !moves) && (stillAsked || !stops)
  }

  private def asked(sensor: Sensor, listener: TriggerEventListener, already: Boolean, wanted: Boolean): Boolean =
    if (wanted) already || sensors.requestTriggerSensor(listener, sensor)
    else {
      if (already) sensors.cancelTriggerSensor(listener, sensor)
      false
    }
}
