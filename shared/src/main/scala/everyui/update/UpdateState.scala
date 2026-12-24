package everyui.update

/** How far an update is (`SelfUpdate.state`): none; waiting for a network, or its turn; being downloaded (or copied),
  * its bytes so far and in all; being checked; checked, and waiting for the app not to be in use or to ask
  * (`SelfUpdate.install`); waiting for the person, as Android asks before it installs this one (`SelfUpdate.install` with
  * the app in front shows its question); or handed to Android, which ends the app as it puts the new one in place. */
enum UpdateState {
  case NoUpdate
  case UpdateWaiting
  case UpdateFetching(received: Long, total: Long)
  case UpdateChecking
  case UpdateStaged
  case UpdateAsksPerson
  case UpdateInstalling
}
