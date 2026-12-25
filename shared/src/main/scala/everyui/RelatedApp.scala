package everyui

/** One of the site's own apps the browser says is installed on this device (`Platform.relatedApps`): its `id` as the
  * site's manifest names it (an Android app's package) and its version's name ("1.4.2"), "" where the browser gives
  * none. */
final case class RelatedApp(id: String, version: String = "")

object RelatedApp {
  /** An entry of the browser's answer, from the fields it has: none without an id (a web app's own entry may have only
    * an address), as nothing says which app it is. */
  def of(id: Option[String], version: Option[String]): Option[RelatedApp] =
    id.filter(_.nonEmpty).map(name => RelatedApp(name, version.getOrElse("")))
}
