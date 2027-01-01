package everyui.render

import everyui.text.{CaptionMode, CaptionPreference}

/** What is known of a Vizio TV (Vizio OS, SmartCast before it), read as plain Scala (so the desktop's specs read it as the
  * TV does): whether the page is on one, what its library says of the device, its remote's keys, and its caption switch.
  * `VizioTv` asks the page and hands the answers here.
  *
  * Vizio's documents are for its partners alone. What is here is from public guides, and the parts nobody outside has seen
  * (the user agent's words, the remote's key codes, what the library hands a handler) are each in one place, to be put
  * right once a TV says: the words of `agents`, the table of `keys`, `captionsOn`. */
object VizioFacts {
  /** The address's word that says the page is opened as a Vizio app (`?host=vizio`: the address given to Vizio), and what
    * the page's own head says to let it (`<meta name="everyui-hosts" content="vizio">`). */
  val Word: String = "host"
  val Host: String = "vizio"

  /** What a Vizio's user agent is thought to have in it, in any case. Unconfirmed. */
  val agents: List[String] = List("vizio", "smartcast")

  /** On a Vizio: the user agent says so, or the address does (`asked`), now or as the page was first opened (`kept`, for the
    * session), on a page whose head allows the word (`allowed`, a list by commas). Without that a word in an address,
    * which anyone can write, changes nothing. */
  def detect(asked: Option[String], kept: Option[String], allowed: String, agent: String): Boolean =
    byAgent(agent) || (allows(allowed) && asked.orElse(kept).exists(_.trim.toLowerCase == Host))
  private def byAgent(agent: String): Boolean = {
    val said = agent.toLowerCase
    agents.exists(w => said.contains(w))
  }
  def allows(allowed: String): Boolean = allowed.split(',').exists(_.trim.toLowerCase == Host)

  /** Whether Vizio's library is asked for: it is served by the TV itself, at its own localhost, so never on a computer or a
    * phone that an address's word brought here, where something else may answer at that port. */
  def asksLibrary(agent: String): Boolean = byAgent(agent) ||
    !List("Windows NT", "Macintosh", "CrOS", "iPhone", "iPad", "Android").exists(w => agent.contains(w))

  /** Where the TV serves its library. */
  val library: String = "http://localhost:12345/scfs/cl/js/vizio-companion-lib.js"

  /** The remote's keys by their key code, named as the web names them, asked before the engine's own name: to be filled in
    * (by an app too, before its first key) as they are learned. Back's codes here are those other TVs use. */
  var keys: Map[Int, String] = Map(461 -> "GoBack", 10009 -> "GoBack", 166 -> "GoBack")

  /** The name of the key `keyCode` that the engine names `named`: the table's, else Back for a Backspace with no field typed
    * in (`typing`), which a remote has no other use for and some TVs send for it; None for the engine's own. */
  def keyName(keyCode: Int, named: String, typing: Boolean): Option[String] =
    keys.get(keyCode).orElse(if (!typing && (named == "Backspace" || keyCode == 8)) Some("GoBack") else None)

  /** Whether nothing says what the key is: no name of the engine's, and none in the table. */
  def unknown(keyCode: Int, named: String): Boolean =
    !keys.contains(keyCode) && keyCode != 8 && (named.isEmpty || named == "Unidentified" || named == "Undefined")

  /** The model and the system's version out of what the library says of the device, as JSON (`MODEL_NAME`, and `VERSION` in
    * `SYSTEM_INFO`), "" for what it does not say. */
  def model(info: String): String = LaunchParams.parse(info).getOrElse("MODEL_NAME", "")
  def version(info: String): String =
    LaunchParams.parse(info).get("SYSTEM_INFO").flatMap(s => LaunchParams.parse(s).get("VERSION")).getOrElse("")

  /** "Vizio" and its model, where the library has said it. */
  def deviceName(info: String): String = if (model(info).isEmpty) "Vizio" else "Vizio " + model(info)

  /** Whether the TV's captions are on, out of what the library hands the caption handler, as JSON: true or false, a word, a
    * number, or an object with any of these under a name such as `enabled`. None for anything else, which `VizioTv` logs
    * once. What it hands is unconfirmed. */
  def captionsOn(said: String): Option[Boolean] = {
    val text = said.trim
    if (text.startsWith("{")) {
      val fields = LaunchParams.parse(text).map(p => p._1.toLowerCase -> p._2)
      List("enabled", "closedcaptions", "captions", "cc", "on", "state", "value").flatMap(fields.get).flatMap(word).headOption
    }
    else word(text)
  }
  private def word(said: String): Option[Boolean] = said.trim.stripPrefix("\"").stripSuffix("\"").toLowerCase match {
    case "true" | "on" | "1" | "enabled" | "yes" => Some(true)
    case "false" | "off" | "0" | "disabled" | "no" => Some(false)
    case _ => None
  }

  /** The caption switch as `everyui.text.Captions` has it. */
  def captions(on: Boolean): CaptionPreference =
    CaptionPreference(if (on) CaptionMode.CaptionsOn else CaptionMode.CaptionsOff)

  /** The page's path and query without the word that says it is on a Vizio, which is no part of where the app starts. */
  def path(pathname: String, search: String): String = {
    val kept = search.stripPrefix("?").split('&').filter(p => p.nonEmpty && p != Word && !p.startsWith(Word + "="))
    pathname + (if (kept.isEmpty) "" else kept.mkString("?", "&", ""))
  }

  /** How the app leaves: the library's `exitApplication`, else `window.close()`. Which was used. */
  def exit(library: Option[() => Unit], close: () => Unit): String =
    library.map { f => f(); "exitApplication" }.getOrElse { close(); "close" }
}
