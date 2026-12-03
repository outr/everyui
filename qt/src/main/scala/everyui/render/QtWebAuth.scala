package everyui.render

import everyui.Window
import everyui.component.{Button, ButtonStyle, Component, Dialog, TextInput, TextView}
import everyui.i18n.Words
import everyui.theme.Theme

/** A security key's request on a WebView's page (Qt WebEngine's WebAuthn: its QWebEngineWebAuthUxRequest, Qt 6.7 and
  * later, which a page's `navigator.credentials` makes and Qt leaves to the app to put to the person), as an EveryUI
  * dialog in the page's window: the account to sign in with, where the key holds several for the site; its PIN,
  * asked for (with the attempts left after a wrong one) or chosen and confirmed; the key to touch; why it failed, with
  * Try again where trying again can help. Each answer goes back to the request (`answer`: `eui_web_auth`'s action and
  * value), which tells its next state; cancelled or done, the dialog goes. The platform's passkeys and a phone are the
  * system's browser's (`BrowserPasskeys`), not a page's here: Qt WebEngine reaches only security keys. */
final class QtWebAuth(window: Window, answer: (Int, String) => Unit) {
  private var dialog: Option[Dialog] = None

  /** What is put to the person now: "account", "pin", "touch", "failed", or "" for nothing. */
  var showing: String = ""
  /** The words the dialog says now, its title first. */
  var said: List[String] = Nil
  /** The accounts offered, where one is to be chosen. */
  var accounts: List[String] = Nil
  /** Whether Try again is offered. */
  var retries: Boolean = false
  // the PIN's fields, where one is asked for, its least length, and whether it is chosen (and confirmed)
  private var pinField: Option[TextInput] = None
  private var confirmField: Option[TextInput] = None
  private var least = 0
  private var choosing = false

  /** The request's state as the layer tells it (`EUI_WEB_AUTH`): Qt's number for it, and the site then, a line each,
    * what it needs. */
  def heard(state: Int, text: String): Unit = window.within {
    val lines = text.split("\n", -1).toList
    val site = lines.headOption.getOrElse("")
    shownFor = site
    def number(i: Int): Int = lines.lift(i).flatMap(_.trim.toIntOption).getOrElse(0)
    state match {
      case 1 => account(site, lines.drop(1).filter(_.nonEmpty))
      case 2 => pin(site, number(1), number(2), number(3), number(4))
      case 3 => touch(site)
      case 4 => failed(site, number(1))
      case 5 | 6 => close()
      case _ => ()
    }
  }

  /** An account chosen. */
  def choose(name: String): Unit = answer(2, name)

  /** The PIN given: where it is being chosen, it must be as long as the key asks and the same as its confirmation;
    * else the dialog says why and nothing is sent. Whether it was sent. */
  def givePin(pin: String, confirm: String): Boolean = {
    val problem =
      if (least > 0 && pin.length < least) Some(Words("passkey.key.pinTooShort").replace("{count}", least.toString))
      else if (pin.isEmpty) Some(Words("passkey.key.pinTooShort").replace("{count}", math.max(least, 1).toString))
      else if (choosing && pin != confirm) Some(Words("passkey.key.pinMismatch"))
      else None
    problem match {
      case Some(p) =>
        pinField.foreach(_.invalid @= p)
        said = said.take(2) :+ p
        false
      case None =>
        answer(3, pin)
        true
    }
  }

  /** The request cancelled: the page hears NotAllowedError. */
  def cancel(): Unit = answer(0, "")

  /** The request tried again after it failed. */
  def retry(): Unit = answer(1, "")

  /** The dialog taken down (the request over, or the page let go). */
  def close(): Unit = {
    val up = dialog
    dialog = None
    up.foreach(_.close())
    showing = ""
    said = Nil
    accounts = Nil
    retries = false
    pinField = None
    confirmField = None
  }

  // the site the request is for, as the layer last said it
  private var shownFor = ""

  private def site(key: String, site: String): String = Words(key).replace("{site}", site)

  // a dialog in place of the one up: its title, its words, what goes in it, its buttons, what has the focus, and the
  // button Return presses (`Dialog.defaultButton`, drawn as the primary)
  private def put(kind: String, title: String, words: List[String], extra: List[Component], buttons: List[Button],
                  focus: Component, default: Option[Button] = None): Unit = {
    val before = dialog
    dialog = None
    before.foreach(_.close())
    val d = new Dialog(title)
    words.filter(_.nonEmpty).foreach(w => d.body.children += TextView(w, Theme.typeScale().size(Theme.typeScale().body, 16.0)))
    extra.foreach(c => d.body.children += c)
    buttons.foreach(b => d.buttons.children += b)
    d.defaultButton @= default
    dialog = Some(d)
    showing = kind
    said = title :: words.filter(_.nonEmpty)
    Platform.log("webauth " + kind + " " + shownFor)
    // put down by the person (Escape, a click outside it): the request cancelled, as its Cancel does
    everyui.component.Modal.over(d, focus, after = () => if (dialog.exists(_ eq d)) {
      dialog = None
      cancel()
    })
  }

  private def cancelButton: Button = new Button(Words.cancel, () => cancel())

  private def account(on: String, names: List[String]): Unit = {
    accounts = names
    retries = false
    val choices = names.map(n => new Button(n, () => choose(n)))
    val no = cancelButton
    put("account", Words("passkey.key.account"), List(site("passkey.key.accountBody", on)), choices, List(no),
      choices.headOption.getOrElse(no))
  }

  // reason: 0 a PIN set, 1 changed, 2 asked for; error: 0 none, 1 the key's own check locked, 2 wrong, 3 too short,
  // 4 characters it cannot take, 5 the same as the one it had
  private def pin(on: String, reason: Int, error: Int, minimum: Int, left: Int): Unit = {
    least = minimum
    choosing = reason != 2
    retries = false
    val problem = error match {
      case 1 => Words("passkey.key.pinLocked")
      case 2 => Words("passkey.key.wrongPin").replace("{count}", left.toString)
      case 3 => Words("passkey.key.pinTooShort").replace("{count}", minimum.toString)
      case 4 => Words("passkey.key.pinInvalid")
      case 5 => Words("passkey.key.pinSame")
      case _ => ""
    }
    val field = new TextInput(Words("passkey.key.pinField"), secure = true)
    val confirm = if (choosing) Some(new TextInput(Words("passkey.key.confirmPin"), secure = true)) else None
    if (problem.nonEmpty) field.invalid @= problem
    pinField = Some(field)
    confirmField = confirm
    val ok = new Button(Words.ok, () => givePin(field.value(), confirm.fold(field.value())(_.value())), ButtonStyle.Filled)
    (confirm.getOrElse(field)).submitted.attach(_ => givePin(field.value(), confirm.fold(field.value())(_.value())))
    if (confirm.nonEmpty) field.submitted.attach(_ => confirm.foreach(_.focus()))
    put("pin", Words(if (choosing) "passkey.key.newPin" else "passkey.key.pin"), List(problem), field :: confirm.toList,
      List(cancelButton, ok), field, Some(ok))
  }

  private def touch(on: String): Unit = {
    retries = false
    val no = cancelButton
    put("touch", Words("passkey.key.touch"), List(site("passkey.key.touchBody", on)), Nil, List(no), no)
  }

  // Qt's reasons: 0 timed out, 1 not registered, 2 already registered, 3 too many wrong PINs, 4 locked for good, 5 the
  // key taken out, 6 to 9 the key lacks what the site asks, 10 full, 11 and 12 the person said no
  private def failed(on: String, reason: Int): Unit = {
    val why = reason match {
      case 0 => Words("passkey.key.timeout")
      case 1 => site("passkey.key.notRegistered", on)
      case 2 => site("passkey.key.alreadyRegistered", on)
      case 3 => Words("passkey.key.pinLocked")
      case 4 => Words("passkey.key.blocked")
      case 5 => Words("passkey.key.removed")
      case 6 | 7 | 8 | 9 => site("passkey.key.unsupported", on)
      case 10 => Words("passkey.key.full")
      case _ => ""
    }
    retries = Set(0, 1, 2, 3, 5, 11, 12).contains(reason)
    val again = if (retries) List(new Button(Words("passkey.browser.retry"), () => retry(), ButtonStyle.Filled)) else Nil
    val close = new Button(Words.close, () => cancel(), if (again.isEmpty) ButtonStyle.Filled else Button.defaults.style())
    val chosen = again.headOption.getOrElse(close)
    put("failed", Words("passkey.key.failed"), List(why), Nil, close :: again, chosen, Some(chosen))
  }
}
