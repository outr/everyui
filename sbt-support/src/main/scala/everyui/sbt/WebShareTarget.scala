package everyui.sbt

import fabric.*

import java.net.URI

/** A web app as a share target (`WebAppManifest.shareTarget`): installed, it is offered in the system's share sheet
  * (Android's, through Chrome or Edge; ChromeOS's; Windows'), and what the person shares opens it at `action`. A `Get`
  * target is opened with the shared title, text and URL in its address; a `Post` target is sent them as a form, with
  * files where it is `Multipart`, which EveryUI's service worker (`WebApp.worker`) keeps and hands the page. Either
  * way the page reads them with `everyui.share.ShareTarget.received`.
  *
  * `action` is a page of the app, relative to the manifest ("share") and within its scope, which the app's server
  * answers with the app's page (as it does every path of the app). The names in `params` are what the share comes
  * under. It is checked as the manifest is written (`problems`), so a target a browser would ignore fails the build.
  *
  * {{{
  *   WebShareTarget("share")                                                     // words and links, GET
  *   WebShareTarget.files("share", WebShareFiles("files", Seq("image/\*", ".pdf")))  // files too, POST multipart
  * }}} */
case class WebShareTarget(action: String,
                          method: WebShareMethod = WebShareMethod.Get,
                          enctype: WebShareEnctype = WebShareEnctype.FormUrlEncoded,
                          params: WebShareParams = WebShareParams()) {
  /** The manifest's `share_target`: its enctype only for `Post` (a `Get` target has none to name), and of its params
    * only those it takes. */
  def json: Json = {
    val p = params
    val words = Seq("title" -> p.title, "text" -> p.text, "url" -> p.url).filter(_._2.nonEmpty).map((k, v) => k -> str(v))
    val files = if (p.files.isEmpty) Nil
      else Seq("files" -> arr(p.files.map(f => obj("name" -> str(f.name), "accept" -> arr(f.accept.map(str)*)))*))
    obj(Seq("action" -> str(action), "method" -> str(method.name)) ++
      (if (method == WebShareMethod.Post) Seq("enctype" -> str(enctype.name)) else Nil) ++
      Seq("params" -> obj(words ++ files*))*)
  }

  /** What is wrong with it, for a manifest of `scope`: nothing for a target a browser takes as written. */
  def problems(scope: String): List[String] = {
    val p = params
    val names = Seq(p.title, p.text, p.url).filter(_.nonEmpty) ++ p.files.map(_.name).filter(_.nonEmpty)
    val place = placeProblems(scope)
    val sending = List(
      Option.when(method == WebShareMethod.Get && enctype == WebShareEnctype.Multipart)(
        "a GET target is opened with the share in its address, so it has no multipart form: make it POST"),
      Option.when(p.files.nonEmpty && (method != WebShareMethod.Post || enctype != WebShareEnctype.Multipart))(
        "files are sent only by POST as multipart/form-data: make it WebShareTarget.files(…), or method = Post and " +
          "enctype = Multipart"),
      Option.when(names.isEmpty)("it takes nothing: name at least one of title, text, url or files")).flatten
    val files = p.files.toList.flatMap { f =>
      val bad = f.accept.filterNot(a => WebShareTarget.mime.matches(a) || WebShareTarget.extension.matches(a))
      List(Option.when(f.name.isEmpty)("a files entry has no name: name the form field its files come in"),
        Option.when(f.accept.isEmpty)(s"files \"${f.name}\" accept nothing: list the MIME types or extensions it takes"),
        Option.when(bad.nonEmpty)(s"files \"${f.name}\" accept ${bad.map("\"" + _ + "\"").mkString(", ")}, which is " +
          "neither a MIME type (\"image/png\", \"image/*\") nor an extension (\".csv\")")).flatten
    }
    val twice = names.groupBy(identity).collect { case (n, all) if all.size > 1 => n }.toList.sorted
    val naming = twice.map(n => s"\"$n\" names two of what it takes: each comes under a name of its own") ++
      names.distinct.filter(_ == WebShareTarget.token)
        .map(n => s"\"$n\" is EveryUI's own (the service worker hands the page a POST share under it): choose another")
    (place ++ sending ++ files ++ naming).map("WebAppManifest.shareTarget: " + _)
  }

  // the action, a page of the app's own within its scope, both found from a manifest at an origin's root
  private def placeProblems(scope: String): List[String] =
    if (action.trim.isEmpty) List("its action is empty: name the page that takes a share, relative to the manifest (\"share\")")
    else {
      val root = URI.create("https://everyui.invalid/")
      def at(s: String): Option[URI] = try Some(root.resolve(s.trim).normalize) catch { case _: IllegalArgumentException => None }
      (at(action), at(scope)) match {
        case (None, _) => List(s"its action \"$action\" is not a URL")
        case (Some(a), _) if a.getScheme != "https" || a.getHost != root.getHost =>
          List(s"its action \"$action\" is another site's: it must be a page of the app, relative to the manifest (\"share\")")
        case (Some(a), _) if a.getRawFragment != null => List(s"its action \"$action\" has a fragment (#), which a browser drops")
        case (Some(a), Some(s)) if !Option(a.getRawPath).getOrElse("/").startsWith(Option(s.getRawPath).getOrElse("/")) =>
          List(s"its action \"$action\" is outside the app's scope \"$scope\", so a browser ignores the target")
        case _ => Nil
      }
    }
}

object WebShareTarget {
  /** The address parameter EveryUI's service worker opens a POST target's action with, naming what it kept. */
  val token: String = "everyui-share"

  /** A target for files, and for the title, text and URL with them: POST, as multipart/form-data. */
  def files(action: String, files: WebShareFiles*): WebShareTarget =
    WebShareTarget(action, WebShareMethod.Post, WebShareEnctype.Multipart, WebShareParams(files = files))

  private val mime = "\\*/\\*|[A-Za-z0-9!#$&^_.+-]+/(\\*|[A-Za-z0-9!#$&^_.+-]+)".r
  private val extension = "\\.[A-Za-z0-9_+-]+(\\.[A-Za-z0-9_+-]+)*".r
}
