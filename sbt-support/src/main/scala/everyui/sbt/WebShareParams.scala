package everyui.sbt

/** What a share target is handed, by the names they come under (a query's for `Get`, a form's fields for `Post`): the
  * shared title, text and URL, each left out where its name is "", and the files (`WebShareFiles`). The names are the
  * app's to choose, and `everyui.share.ShareTarget` reads them back under whichever names the manifest gives. */
case class WebShareParams(title: String = "title",
                          text: String = "text",
                          url: String = "url",
                          files: Seq[WebShareFiles] = Nil)
