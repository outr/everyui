package everyui.qt

import everyui.audio.{Capture, Microphone}
import everyui.render.Platform
import everyui.ui

/** `--demo=echo` (the Qt example only): the microphone recorded as an app's voice mode does, with `--canceller=1` the
  * desktop's canceller asked for (`desktopCanceller`), for its check (QtEchoSpec). Logs `echo can
  * <Microphone.cancelsEcho>`, then four times a second of sound `echo heard <dB> cancelled <b>`: the loudness of what was
  * heard, in decibels below full scale (-99 for silence), and whether the capture says its echo is cancelled; and
  * `echo ended <why>`. It ends, its capture stopped, once there is a file at `--until`. */
object EchoDemo {
  private var capture: Option[Capture] = None

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#203040")
    Platform.log("echo can " + Microphone.cancelsEcho)
    capture = Some(Microphone.capture(16000, 4000, desktopCanceller = Host.args.get("canceller").contains("1"))(
      chunk => Platform.log("echo heard " + decibels(chunk.level) + " cancelled " + capture.exists(_.cancelsEcho())),
      why => Platform.log("echo ended " + why)))
    Host.args.get("until").foreach(path => look(new java.io.File(path)))
  }

  private def look(until: java.io.File): Unit =
    if (until.isFile) {
      capture.foreach(_.stop())
      Platform.quit()
    }
    else Platform.after(0.1, () => look(until))

  private def decibels(level: Double): Long =
    if (level <= 1.2e-5) -99L else math.round(20.0 * math.log10(level))
}
