package everyui.render

import everyui.passkey.{PasskeyResult, PrfCredential, PrfOutput, PrfRequest, PrfSalts}
import everyui.tvos.{uiPasskeyAsk, uiPasskeyAutofills, uiPasskeySupported}

/** Passkeys (`everyui.passkey.Passkeys`) through Apple's AuthenticationServices (swift/runtime/SignInRuntime.swift): an
  * iPhone's and an iPad's, and an Apple TV's from tvOS 16, which has the person's phone sign in. The app may use a
  * site's passkeys only once each says it is the other's: the app's `webcredentials` entitlement and the site's
  * apple-app-site-association (`everyui.sbt.AppDomains`); without them a request is PasskeyFailed with the system's words
  * for it. The options are read and the credential written as WebAuthn's JSON there; the PRF's salts and results go past
  * the JSON, as bytes, so no JSON ever has the results in it. */
object PasskeyAccess {
  def supported(): Boolean = uiPasskeySupported()

  def create(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    ask("create", options, prf, done)

  def get(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit = ask("get", options, prf, done)

  def autofillable(done: Boolean => Unit): Unit = done(uiPasskeyAutofills())

  def autofill(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    if (!uiPasskeyAutofills()) done(PasskeyResult.PasskeyUnsupported) else ask("autofill", options, prf, done)

  private def ask(mode: String, options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    if (!supported()) done(PasskeyResult.PasskeyUnsupported)
    else {
      val salts = prf match {
        case Some(asked) => saltsOf(asked, mode == "create")
        case None => Nil
      }
      val none = new Array[Byte](0)
      uiPasskeyAsk(mode, options, prf.nonEmpty, salts.map(e => e._1), salts.map(e => e._2.first),
        salts.map(e => e._2.second.getOrElse(none)), (how, words, enabled, first, second) =>
          done(result(how, words, enabled, first, second)))
    }

  // the salts by the passkey they are for, "" for whichever the person chooses; a registration has no passkey to name
  private def saltsOf(asked: PrfRequest, creating: Boolean): List[(String, PrfSalts)] = {
    val any = asked.eval match {
      case Some(s) => List(("", s))
      case None => Nil
    }
    if (creating) any else any ::: asked.byCredential.toList
  }

  /** `enabled` is 1 or 0 where a registration was told whether its passkey has a PRF, and -1 otherwise. */
  private def result(how: String, words: String, enabled: Int, first: Array[Byte], second: Array[Byte]): PasskeyResult =
    if (how == "credential") {
      if (enabled < 0 && first.length == 0) PasskeyResult.Credential(words)
      else {
        val output = if (first.length == 0) None
          else Some(PrfOutput(first, if (second.length == 0) None else Some(second)))
        new PrfCredential(words, output, if (enabled < 0) None else Some(enabled == 1))
      }
    }
    else if (how == "cancelled") PasskeyResult.PasskeyCancelled
    else if (how == "unsupported") PasskeyResult.PasskeyUnsupported
    else PasskeyResult.PasskeyFailed(words)
}
