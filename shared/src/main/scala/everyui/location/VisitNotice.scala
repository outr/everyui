package everyui.location

/** The notice that stands while Android's visits listen to the motion sensors with the app closed
  * (`VisitOptions.notice`): Android hands an app in the background no sensor's events unless it runs a foreground
  * service, and a foreground service shows a notice. Its title and body, and the name of its channel in the settings,
  * where the person may quieten it or turn it off (the visits go on). A tap opens the app at `path`. (0.1.119) */
case class VisitNotice(title: String, body: String = "", channel: String = "Places", path: String = "")
