package everyui.qt

import everyui.render.Platform

/** The app driven through the Qt layer's own hooks (`--walk=`), for a headless check: keys and words go to the app's
  * window alone, never to the system's input. Steps, `;` between them, each after the last has run and the app's
  * frames have settled:
  *
  * {{{
  *   wait:1.5      wait that many seconds
  *   key:Tab       a key pressed and released, by the web's name (Enter, ArrowDown, Escape, " ")
  *   type:words    words typed into the field that has the focus, as its own key events
  *   shot:a.png    the window saved as a PNG
  *   log:words     a line in the log, to find the place by
  *   quit          the app ends
  * }}} */
object QtWalk {
  def start(steps: String): Unit = {
    val list = steps.split(';').toList.map(_.trim).filter(_.nonEmpty)
    // the first once the window is drawn
    if (Host.firstPaint >= 0.0) next(list) else Host.onWindow(Ids.FirstPaint, (_, _, _) => Platform.after(0.5, () => next(list)))
  }

  private def next(steps: List[String]): Unit = steps match {
    case Nil => ()
    case step :: rest =>
      val colon = step.indexOf(':')
      val (verb, what) = if (colon < 0) (step, "") else (step.substring(0, colon), step.substring(colon + 1))
      var pause = 0.25
      verb match {
        case "wait" => pause = what.toDoubleOption.getOrElse(1.0)
        case "key" =>
          Host.str(what)(k => Abi.eui_test_key(k, 1))
          Host.str(what)(k => Abi.eui_test_key(k, 0))
        case "type" => Host.str(what)(w => Abi.eui_test_type(0L, w))
        case "shot" =>
          val saved = Host.str(what)(p => Abi.eui_screenshot(p))
          Platform.log("[walk] " + (if (saved == 0) "shot " + what else "shot failed: " + what))
        case "log" => Platform.log("[walk] " + what)
        case "quit" => Platform.quit()
        case other => Platform.log("[walk] no such step: " + other)
      }
      Platform.log("[walk] " + step)
      if (verb != "quit") Platform.after(pause, () => next(rest))
  }
}
