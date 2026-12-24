package everyui.update

/** Where the file of an update comes from (`AppUpdate`): an address it is downloaded from, with the headers the server
  * asks for (a token, which goes to that server alone and to nothing it redirects to), or a file already on the device,
  * by its path, which the app can read and which is left where it is. */
enum UpdateSource {
  case FromAddress(url: String, headers: Map[String, String] = Map.empty)
  case FromPath(path: String)
}
