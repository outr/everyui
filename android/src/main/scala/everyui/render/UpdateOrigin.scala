package everyui.render

import everyui.update.UpdateSource
import java.net.{URLDecoder, URLEncoder}

/** Where an update's file comes from (`UpdateSource`) as one line of text, which `SelfUpdateAccess` keeps sealed
  * (`Secrets`): its address and headers hold what the server let the app in with. */
private[render] object UpdateOrigin {
  def written(source: UpdateSource): String = source match {
    case UpdateSource.FromPath(path) => "path " + out(path)
    case UpdateSource.FromAddress(url, headers) =>
      ("address " + out(url)) + headers.toList.map((k, v) => " " + out(k) + " " + out(v)).mkString
  }

  /** One as `written` kept it, or None. */
  def read(text: String): Option[UpdateSource] = {
    // (an empty value at the end is no part of a split)
    val parts = (text + " .").split(' ').toList.dropRight(1)
    parts match {
      case "path" :: path :: Nil => Some(UpdateSource.FromPath(in(path)))
      case "address" :: url :: rest if rest.length % 2 == 0 =>
        Some(UpdateSource.FromAddress(in(url), rest.grouped(2).map(p => in(p.head) -> in(p(1))).toMap))
      case _ => None
    }
  }

  private def out(text: String): String = URLEncoder.encode(text, "UTF-8")
  private def in(text: String): String = URLDecoder.decode(text, "UTF-8")
}
