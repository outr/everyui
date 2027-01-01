package everyui.passkey

import everyui.push.PushJson

/** WebAuthn's PRF extension (`prf`, Level 3) in its JSON form, the same on every platform that has passkeys (the web,
  * Android and the desktop's browser; an iPhone's and an iPad's salts and results go past the JSON, as bytes, and a Roku
  * and an Apple TV have no PRF): the app's request put into the
  * server's options as `extensions.prf` (`eval` and `evalByCredential`, salts as base64url), and the answer read from
  * the credential's `clientExtensionResults.prf` (`enabled`, and `results.first` and `.second` as base64url). The
  * results are taken out of the JSON the app hands its server: they are the app's secret, and a server that saw them
  * could open what the app keeps with them. */
object PasskeyPrf {
  /** `options` (the server's, bare or under "publicKey") with `prf` asked: its `extensions.prf` set (in place of any
    * the server put there), the rest kept. Unchanged where nothing is asked, or where it is not a JSON object (the
    * platform then says so as it reads it). `creating` for a registration, which takes no `evalByCredential`. */
  def request(options: String, prf: Option[PrfRequest], creating: Boolean): String = prf match {
    case None => options
    case Some(asked) => PushJson.parse(options) match {
      case Some(m: Map[?, ?]) =>
        val outer = m.asInstanceOf[Map[String, Any]]
        outer.get("publicKey") match {
          case Some(inner: Map[?, ?]) =>
            write(outer.updated("publicKey", withPrf(inner.asInstanceOf[Map[String, Any]], asked, creating)))
          case _ => write(withPrf(outer, asked, creating))
        }
      case _ => options
    }
  }

  /** The `prf` extension's inputs in their JSON form: `eval` with its salts, and (for a sign-in) `evalByCredential`. */
  def inputs(asked: PrfRequest, creating: Boolean): Map[String, Any] = {
    val evaluated = asked.eval match {
      case Some(s) => Map[String, Any]("eval" -> values(s))
      case None => Map.empty[String, Any]
    }
    if (creating || asked.byCredential.isEmpty) evaluated
    else evaluated.updated("evalByCredential", asked.byCredential.map(e => e._1 -> values(e._2)))
  }

  private def values(s: PrfSalts): Map[String, Any] = {
    val first = Map[String, Any]("first" -> PasskeyBase64Url.encode(s.first))
    s.second match {
      case Some(second) => first.updated("second", PasskeyBase64Url.encode(second))
      case None => first
    }
  }

  private def withPrf(options: Map[String, Any], asked: PrfRequest, creating: Boolean): Map[String, Any] =
    options.updated("extensions", objectAt(options.get("extensions")).updated("prf", inputs(asked, creating)))

  /** `result` with what its credential's PRF said read out of it: a credential whose `clientExtensionResults` has a
    * `prf` is a `PrfCredential`, its `prf` the results (None where the authenticator gave none) and `prfEnabled`
    * whether a registration's passkey has one, and its JSON without the results. Anything else is as it was: no `prf`
    * there is no PRF, never a failure. */
  def answer(result: PasskeyResult): PasskeyResult = result match {
    case c: PasskeyResult.Credential if c.json.indexOf("\"prf\"") >= 0 => read(c.json)
    case other => other
  }

  /** The credential `json` with its PRF's answer read out of it (`answer`). */
  def read(json: String): PasskeyResult.Credential = PushJson.parse(json) match {
    case Some(m: Map[?, ?]) =>
      val credential = m.asInstanceOf[Map[String, Any]]
      val extensions = objectAt(credential.get("clientExtensionResults"))
      extensions.get("prf") match {
        case Some(p: Map[?, ?]) =>
          val prf = p.asInstanceOf[Map[String, Any]]
          val enabled = prf.get("enabled") match {
            case Some(b: Boolean) => Some(b)
            case _ => None
          }
          val output = prf.get("results") match {
            case Some(r: Map[?, ?]) => outputs(r.asInstanceOf[Map[String, Any]])
            case _ => None
          }
          val kept = prf - "results"
          val left = if (kept.isEmpty) extensions - "prf" else extensions.updated("prf", kept)
          // written again only where there were results to take out
          val sent = if (prf.contains("results")) write(credential.updated("clientExtensionResults", left)) else json
          if (output.isEmpty && enabled.isEmpty) PasskeyResult.Credential(sent) else new PrfCredential(sent, output, enabled)
        case _ => PasskeyResult.Credential(json)
      }
    case _ => PasskeyResult.Credential(json)
  }

  /** The PRF's results (`first`, and `second`) as bytes; None without a `first` that is base64url. */
  def outputs(results: Map[String, Any]): Option[PrfOutput] = results.get("first") match {
    case Some(first: String) => PasskeyBase64Url.decode(first).map { bytes =>
      val second = results.get("second") match {
        case Some(s: String) => PasskeyBase64Url.decode(s)
        case _ => None
      }
      PrfOutput(bytes, second)
    }
    case _ => None
  }

  private def objectAt(value: Option[Any]): Map[String, Any] = value match {
    case Some(m: Map[?, ?]) => m.asInstanceOf[Map[String, Any]]
    case _ => Map.empty[String, Any]
  }

  /** `value` (as `PushJson.parse` reads one: a Map, a Vector, a String, a Double, a Boolean or null) as JSON. */
  def write(value: Any): String = value match {
    case null => "null"
    case s: String => PushJson.quote(s)
    case b: Boolean => if (b) "true" else "false"
    case d: Double => number(d)
    case i: Int => i.toString
    case l: Long => l.toString
    case v: Vector[?] => v.map(item => write(item)).mkString("[", ",", "]")
    case m: Map[?, ?] => m.toList.map(e => PushJson.quote(e._1.toString) + ":" + write(e._2)).mkString("{", ",", "}")
    case other => PushJson.quote(other.toString)
  }

  // a whole number as one (an algorithm's -7, a timeout's 60000), not as a Double writes it
  private def number(d: Double): String =
    if (d == math.rint(d) && math.abs(d) < 1e15) d.toLong.toString else d.toString
}
