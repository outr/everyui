package everyui.sbt

import fabric.*

/** What a browser needs to offer a web app for install, and to run it in a window of its own: the manifest's fields.
  *
  * `shareTarget` makes the installed app a share target (`WebShareTarget`). `domains`, the `AppDomains` that write the
  * app's asset statements, name its Android app to the browser (`Platform.relatedApps`), which goes on offering the web
  * app for install (`prefer_related_applications` is left out). Anything else a manifest can say is the app's to add as
  * JSON (fabric's), so a member EveryUI does not type is never waited for:
  *
  *  - `extra`: members EveryUI does not write ("categories", "shortcuts", "launch_handler", …), after its own. One that
  *    EveryUI writes fails the build, so a member EveryUI comes to write is never silently written twice or lost.
  *  - `overrides`: members EveryUI writes, replaced with the app's, in their place; `Null` leaves one out. One EveryUI
  *    does not write fails the build (it belongs in `extra`), as does a key in both.
  *
  * EveryUI writes id, name, short_name, description, start_url, scope, display, theme_color, background_color and
  * icons, share_target where `shareTarget` is given, and related_applications where `domains` name an Android app. The
  * manifest is checked as it is written (`problems`): a problem fails the build with what is wrong. */
case class WebAppManifest(name: String,
                          shortName: String = "",
                          description: String = "",
                          icons: Seq[WebAppIcon] = Nil,
                          themeColor: String = "#121212",
                          backgroundColor: String = "#121212",
                          display: String = "standalone",
                          startUrl: String = "./",
                          scope: String = "./",
                          id: String = "./",
                          shareTarget: Option[WebShareTarget] = None,
                          extra: Map[String, Json] = Map.empty,
                          overrides: Map[String, Json] = Map.empty,
                          domains: Option[AppDomains] = None) {
  /** The members EveryUI writes, in order, before `overrides` and `extra`. */
  def members: Seq[(String, Json)] = Seq(
    "id" -> str(id), "name" -> str(name), "short_name" -> str(if (shortName.isEmpty) name else shortName),
    "description" -> str(description), "start_url" -> str(startUrl), "scope" -> str(scope), "display" -> str(display),
    "theme_color" -> str(themeColor), "background_color" -> str(backgroundColor),
    "icons" -> arr(icons.map(i => obj("src" -> str(i.src), "sizes" -> str(i.sizes), "type" -> str(i.mime),
      "purpose" -> str(i.purpose)))*)) ++ shareTarget.map(t => "share_target" -> t.json) ++
    domains.map(_.relatedApplications).filter(_.nonEmpty).map(apps => "related_applications" -> arr(apps*))

  /** The members as written: EveryUI's, each overridden in its place (left out for `Null`), then `extra`'s by name. */
  def written: Seq[(String, Json)] =
    members.flatMap((k, v) => overrides.get(k) match {
      case Some(Null) => None
      case Some(other) => Some(k -> other)
      case None => Some(k -> v)
    }) ++ extra.toSeq.sortBy(_._1)

  /** The share target as written (`shareTarget`, or one an app gives in `extra` or `overrides`), which the service
    * worker takes POST shares for (`WebApp.worker`). */
  def shareTargetJson: Option[Json] = written.collectFirst { case ("share_target", t: Obj) => t }

  /** What is wrong with it: nothing for a manifest written as given. */
  def problems: List[String] = {
    val ours = members.map(_._1).toSet
    val clashes = extra.keys.toList.sorted.filter(ours).map(k => s"WebAppManifest.extra: \"$k\" is a member EveryUI " +
      s"writes: replace it deliberately in `overrides`" + (k match {
        case "share_target" => ", or drop `shareTarget`"
        case "related_applications" => ", or drop `domains`"
        case _ => ""
      }))
    val strays = overrides.keys.toList.sorted.filterNot(ours).map(k => s"WebAppManifest.overrides: \"$k\" is not a " +
      "member EveryUI writes, so there is nothing to override: add it in `extra`")
    val both = extra.keySet.intersect(overrides.keySet).toList.sorted
      .map(k => s"WebAppManifest: \"$k\" is in both `extra` and `overrides`: keep it in one")
    val unnamed = (extra.keys ++ overrides.keys).filter(_.trim.isEmpty).toList.distinct
      .map(_ => "WebAppManifest: a member of `extra` or `overrides` has no name")
    shareTarget.toList.flatMap(_.problems(scope)) ++ clashes ++ strays ++ both ++ unnamed
  }

  /** The manifest as JSON. Fails, with every problem, where it has any (`problems`). */
  def json: String = {
    val wrong = problems
    if (wrong.nonEmpty) throw new IllegalArgumentException(wrong.mkString("The web app manifest is not right:\n  ", "\n  ", ""))
    written.map((k, v) => "  " + WebAppManifest.compact(str(k)) + ": " + WebAppManifest.lines(v))
      .mkString("{\n", ",\n", "\n}\n")
  }
}

object WebAppManifest {
  /** `json` on one line, `"name": value` with a space after each colon and comma. */
  def compact(json: Json): String = json match {
    case o: Obj => o.value.map((k, v) => quote(k) + ": " + compact(v)).mkString("{", ", ", "}")
    case a: Arr => a.value.map(compact).mkString("[", ", ", "]")
    case s: Str => quote(s.value)
    case n: NumInt => n.value.toString
    case n: NumDec => n.value.toString
    case b: Bool => b.value.toString
    case _ => "null"
  }

  // a member's value: a list one entry to a line (the icons), anything else on one
  private def lines(json: Json): String = json match {
    case a: Arr if a.value.nonEmpty => a.value.map(v => "    " + compact(v)).mkString("[\n", ",\n", "\n  ]")
    case other => compact(other)
  }

  private def quote(s: String): String = {
    val out = new StringBuilder("\"")
    s.foreach {
      case '"' => out.append("\\\"")
      case '\\' => out.append("\\\\")
      case '\n' => out.append("\\n")
      case '\r' => out.append("\\r")
      case '\t' => out.append("\\t")
      case c if c < ' ' || c == ' ' || c == ' ' => out.append(f"\\u${c.toInt}%04x")
      case c => out.append(c)
    }
    out.append('"').toString
  }
}
