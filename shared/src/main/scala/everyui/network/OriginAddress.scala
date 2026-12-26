package everyui.network

/** An address' origin written one way, `https://host:port`, so two addresses are on one origin exactly where these are
  * the same: the host in lower case, the port always said (443 where the address says none), an IPv6 host whole in its
  * brackets. Compared whole, never by how an address begins: `https://192.168.1.2` is not `https://192.168.1.20`, and
  * `https://192.168.1.20@evil.example` is on evil.example.
  *
  * Only what goes over TLS has one: `https:`, and `wss:` as the same origin as the `https:` it is opened with. */
object OriginAddress {
  private val hostLetters = "abcdefghijklmnopqrstuvwxyz0123456789.-_"
  private val hex = "0123456789abcdef"

  /** The origin `url` is on, None where it is not an https (or wss) address or cannot be read as one. */
  def of(url: String): Option[String] = {
    val text = url.trim
    val lower = text.toLowerCase
    val start = if (lower.startsWith("https://")) 8 else if (lower.startsWith("wss://")) 6 else -1
    if (start < 0) None else authority(lower.substring(start, end(lower, start)))
  }

  /** Why `text` is no origin to pin, None where it is one: `https://host` or `https://host:port`, a `/` after it at
    * most. The text itself is not repeated, as what is wrong with it may be a password in it. */
  def problem(text: String): Option[String] = {
    val lower = text.trim.toLowerCase
    if (lower.startsWith("http://")) Some("an http: address has no key to hold it to: it must be https:")
    else if (!lower.startsWith("https://")) Some("it must begin with https://")
    else {
      val stop = end(lower, 8)
      if (stop < lower.length && lower.substring(stop) != "/") Some("it must be https://host or https://host:port alone")
      else if (lower.substring(8, stop).indexOf("@") >= 0) Some("it must name no user")
      else if (of(text).isEmpty) Some("its host or port cannot be read")
      else None
    }
  }

  /** The IP address `origin` is at, written one way (`ip`); None where it is at a name, or is no origin. */
  def literal(origin: String): Option[String] = of(origin).flatMap { address =>
    val host = address.substring(8, address.lastIndexOf(":"))
    ip(if (host.startsWith("[")) host.substring(1, host.length - 1) else host)
  }

  /** The IP address `text` is, written one way: an IPv4 one as its four numbers, none with a leading zero, an IPv6 one as
    * its eight groups. None for anything else. */
  def ip(text: String): Option[String] =
    if (text.indexOf(":") >= 0) six(text.toLowerCase) else if (four(text)) Some(text) else None

  private def four(text: String): Boolean = {
    var parts = 0
    var ok = true
    var from = 0
    while (ok && from <= text.length) {
      val dot = text.indexOf(".", from)
      val stop = if (dot < 0) text.length else dot
      val part = text.substring(from, stop)
      ok = part.nonEmpty && part.length <= 3 && only(part, "0123456789") && bare(part) == part &&
        part.toIntOption.getOrElse(256) <= 255
      parts += 1
      from = stop + 1
    }
    ok && parts == 4
  }

  // where what follows the host and port begins; a browser and OkHttp read a backslash as a slash
  private def end(text: String, from: Int): Int = {
    var i = from
    while (i < text.length && "/\\?#".indexOf(text.substring(i, i + 1)) < 0) i += 1
    i
  }

  private def authority(whole: String): Option[String] = {
    val at = whole.lastIndexOf("@")
    val text = if (at >= 0) whole.substring(at + 1) else whole
    val close = text.indexOf("]")
    if (text.startsWith("[")) {
      if (close < 0) None
      else six(text.substring(1, close)).flatMap(host => withPort("[" + host + "]", text.substring(close + 1)))
    }
    else {
      val colon = text.indexOf(":")
      val host = if (colon >= 0) text.substring(0, colon) else text
      if (host.isEmpty || !only(host, hostLetters)) None
      else withPort(host, if (colon >= 0) text.substring(colon) else "")
    }
  }

  // `rest` is what follows the host: nothing, or a colon and the port
  private def withPort(host: String, rest: String): Option[String] =
    if (rest.isEmpty || rest == ":") Some("https://" + host + ":443")
    else {
      val digits = rest.substring(1)
      if (!rest.startsWith(":") || digits.length > 5 || !only(digits, "0123456789")) None
      else {
        val port = digits.toIntOption.getOrElse(0)
        if (port < 1 || port > 65535) None else Some("https://" + host + ":" + port.toString)
      }
    }

  // an IPv6 address with its eight groups said, none with a leading zero; None for one with a zone, or an IPv4 address
  // written at its end
  private def six(text: String): Option[String] = {
    val gap = text.indexOf("::")
    val before = if (gap >= 0) groups(text.substring(0, gap)) else groups(text)
    val after = if (gap >= 0) groups(text.substring(gap + 2)) else Some(Nil)
    before.flatMap(b => after.flatMap { a =>
      val said = b.size + a.size
      if ((gap < 0 && said != 8) || (gap >= 0 && said > 7)) None
      else {
        var all = b
        while (all.size + a.size < 8) all = all :+ "0"
        Some((all ++ a).mkString(":"))
      }
    })
  }

  private def groups(text: String): Option[List[String]] = if (text.isEmpty) Some(Nil) else {
    var out: List[String] = Nil
    var ok = true
    var from = 0
    while (ok && from <= text.length) {
      val colon = text.indexOf(":", from)
      val stop = if (colon < 0) text.length else colon
      val group = text.substring(from, stop)
      if (group.isEmpty || group.length > 4 || !only(group, hex)) ok = false
      else out = out :+ bare(group)
      from = stop + 1
    }
    if (ok) Some(out) else None
  }

  private def bare(group: String): String = {
    var i = 0
    while (i < group.length - 1 && group.substring(i, i + 1) == "0") i += 1
    group.substring(i)
  }

  private def only(text: String, letters: String): Boolean = {
    var i = 0
    while (i < text.length && letters.indexOf(text.substring(i, i + 1)) >= 0) i += 1
    i == text.length
  }
}
