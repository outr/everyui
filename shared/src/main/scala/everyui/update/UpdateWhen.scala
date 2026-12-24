package everyui.update

/** When an update that has been fetched and checked is installed: once the app is not in use (nobody sees it, and it has
  * not said it is busy: `SelfUpdate.hold`, `BackgroundApp.busyForUpdate`), app open in the background or closed; only as
  * the app asks (`SelfUpdate.install`); or at once, the person having pressed "Update now", whatever they see. */
enum UpdateWhen {
  case WhenUnused, WhenAsked, RightAway
}
