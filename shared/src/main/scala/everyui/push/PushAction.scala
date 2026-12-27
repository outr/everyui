package everyui.push

/** A button on a push notification chosen (`Push.acted`, `BackgroundApp.onPushAction`): its id, and the push it was
  * on, with its path, its tag and the rest of its data; and, for a reply (`PushButton.input`), the words typed.
  * `launched` where it started the app, which was closed, rather than reaching it running (0.1.126). Either way it was
  * pressed on this device: what a launch says of a button is heard only where EveryUI made that launch
  * (CONSUMING.md, "What a launch may say"). */
case class PushAction(id: String, message: PushMessage, text: Option[String] = None, launched: Boolean = false) {
  /** The button chosen, as the push described it. */
  def button: Option[PushButton] = message.actions.find(_.id == id)

  /** Whether it runs with the app left closed. */
  def background: Boolean = button.exists(_.background)

  /** Where it opens the app: the button's path, or the push's. */
  def path: Option[String] = button.flatMap(_.path).orElse(message.path)
}
