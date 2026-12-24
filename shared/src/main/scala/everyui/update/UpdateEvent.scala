package everyui.update

/** What `BackgroundApp.onUpdate` is told of an update, app open or closed: it is checked and waits to be installed
  * (`UpdateReady`); Android asks the person before it installs this one and the app is not in front, so the app posts a
  * notice whose tap opens it and has it call `SelfUpdate.install` (`UpdateNeedsPerson`); the app has been updated, heard
  * by the new version (`UpdateDone`); or it was refused or failed (`UpdateRefused`). */
enum UpdateEvent {
  case UpdateReady
  case UpdateNeedsPerson
  case UpdateDone(from: UpdatedFrom)
  case UpdateRefused(why: UpdateFailure)
}
