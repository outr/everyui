package everyui.render

/** What a page's viewport tag says of whether its web view can draw it larger (PagePixels). Plain Scala
  * (PageViewportSpec). */
private[render] object PageViewport {
  /** How much larger a page is drawn for an app drawn `size` times as large: as much where that is larger, and no
    * smaller, where it has pixels to spare already. */
  def larger(size: Double): Double = if (size > 1.001) size else 1.0

  /** Whether the engine lays a page out in its view's width over the scale it is told, and draws it at that scale, where
    * the page's viewport is `content` (the meta tag's, "" for a page with none): `width=device-width`, or nothing of its
    * width and its scale, and no scale of its own over 1 nor a limit under the app's largest (everyui.theme.UiScale.most).
    * Chromium's: PageScaleConstraintsSet::AdjustForAndroidWebViewQuirks, where the view has no wide viewport. */
  def fits(content: String): Boolean = {
    val said = content.trim.toLowerCase.replaceAll("\\s*=\\s*", "=").split("[\\s,;]+").toList.filter(_.nonEmpty)
      .map { pair =>
        val at = pair.indexOf('=')
        if (at < 0) (pair, "") else (pair.substring(0, at), pair.substring(at + 1))
      }.toMap
    def number(name: String): Option[Double] = said.get(name).map(_.toDoubleOption.getOrElse(0.0))
    val across = said.get("width") match {
      case Some(w) => w == "device-width"
      case None => !said.contains("initial-scale")
    }
    across && said.get("height").forall(_ == "device-height") &&
      number("initial-scale").forall(s => s > 0.0 && s <= 1.0) &&
      number("maximum-scale").forall(_ >= everyui.theme.UiScale.most) &&
      said.get("user-scalable").forall(u => u != "no" && u.toDoubleOption.forall(n => math.abs(n) >= 1.0))
  }

  /** A script that answers the content of the page's viewport tag, the last where it has several, "" for none. */
  def ask(guest: Boolean): String =
    "(function(){var all=document.querySelectorAll('meta[name=\"viewport\" i]'),m=all.length?all[all.length-1]:null;" +
      "if(!m)return '';var c=m.getAttribute('content')||'';" +
      (if (guest) "var d=c.split(/[,;]/).filter(function(p){return !/^\\s*(user-scalable|maximum-scale)\\s*=/i.test(p);})" +
        ".join(',');if(d!==c){c=d;m.setAttribute('content',d);}" else "") +
      "return c;})()"

  /** The words of a script's answer, as `evaluateJavascript` has it: a JSON string; "user-scalable=no", which fits
    * nothing, for anything else (a page gone meanwhile answers null). */
  def unquoted(said: String): String =
    if (said != null && said.length >= 2 && said.startsWith("\"") && said.endsWith("\""))
      said.substring(1, said.length - 1).replace("\\n", " ").replace("\\t", " ")
    else "user-scalable=no"
}
