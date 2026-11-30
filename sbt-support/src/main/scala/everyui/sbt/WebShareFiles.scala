package everyui.sbt

/** Files a share target takes (`WebShareParams.files`): the form field they come in (`name`), and the kinds it takes,
  * each a MIME type ("image/png", "image/\*") or an extension (".csv"), which is what the share sheet offers the app
  * for. Only a `Post` target sent as `Multipart` takes files. */
case class WebShareFiles(name: String, accept: Seq[String])
