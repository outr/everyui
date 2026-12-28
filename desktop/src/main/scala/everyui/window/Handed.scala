package everyui.window

import java.net.{URLDecoder, URLEncoder}

/** What a launch hands to the running app (`Windows.elect`): "raise", or "open" and a path ("" the app's own start); the
  * token the launcher gave it to bring a window forward with (`XDG_ACTIVATION_TOKEN`, Wayland), "" where it gave none;
  * and the parameters it names to be told (`--tell=`), which take the place of both where the app hears them
  * (`Platform.onLaunch`). */
private[window] case class Handed(what: String, path: String = "", token: String = "",
                                  params: Map[String, String] = Map.empty) {
  /** Whether it carries what only `HandBy` and the socket's `hand` do; a launch with none of it asks as one always has. */
  def more: Boolean = token.nonEmpty || params.nonEmpty

  /** Its fields on one line, for the socket: `hand` and each, encoded so that none holds a space or a line's end. */
  def line: String = "hand " + List(what, path, token, encoded).map(Handed.encode).mkString(" ")

  /** Its parameters as one string, `a=1&b=2`, each part encoded. */
  def encoded: String = Handed.encode(params)
}

private[everyui] object Handed {
  // the longest token taken: a compositor's is a few dozen characters
  private val TokenMost = 512

  /** The one `line` wrote, None where it is not one. */
  def read(line: String): Option[Handed] = line.split(" ", -1).toList match {
    case "hand" :: fields if fields.size == 4 =>
      try {
        val List(what, path, token, params) = fields.map(decode): @unchecked
        Some(of(what, path, token, params))
      }
      catch { case _: IllegalArgumentException => None }
    case _ => None
  }

  /** From what came over the bus: a token that is no token (a space or a control in it, or too long) left out, and
    * parameters that cannot be read as well. */
  def of(what: String, path: String, token: String, params: String): Handed =
    Handed(what, path, if (sound(token)) token else "", decoded(params))

  /** Whether `token` may be handed to the compositor. */
  def sound(token: String): Boolean =
    token.nonEmpty && token.length <= TokenMost && token.forall(c => c > ' ' && c < 127)

  private def encode(s: String): String = URLEncoder.encode(s, "UTF-8")
  private def decode(s: String): String = URLDecoder.decode(s, "UTF-8")
  private def encode(params: Map[String, String]): String =
    params.toList.map((k, v) => encode(k) + "=" + encode(v)).mkString("&")
  private def decoded(params: String): Map[String, String] =
    try params.split('&').filter(_.contains('=')).map { p =>
      val eq = p.indexOf('=')
      decode(p.substring(0, eq)) -> decode(p.substring(eq + 1))
    }.toMap
    catch { case _: IllegalArgumentException => Map.empty }
}
