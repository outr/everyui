package everyui.sbt

/** How the browser hands a share to a web app's share target (`WebShareTarget`): `Get` opens its action with the shared
  * words in its address, which the page reads; `Post` sends them, and any files, as a form, which EveryUI's service
  * worker keeps for the page (`everyui.share.ShareTarget`). */
enum WebShareMethod(val name: String) {
  case Get extends WebShareMethod("GET")
  case Post extends WebShareMethod("POST")
}
