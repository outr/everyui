package everyui.sbt

/** How a `Post` share target's form is encoded: `FormUrlEncoded` for words alone, `Multipart` for files as well. */
enum WebShareEnctype(val name: String) {
  case FormUrlEncoded extends WebShareEnctype("application/x-www-form-urlencoded")
  case Multipart extends WebShareEnctype("multipart/form-data")
}
