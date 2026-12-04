package everyui.text

/** Return in a field of one line, the same on every platform (CONSUMING.md "Return in a field of one line"): Return on
  * a keyboard of keys, Enter on a remote, and the action key of a keyboard on the screen (Android's, an iPhone's, a
  * phone browser's) all do what the field's `action` says (`InputView.action`, `TextInput.action`):
  *
  *   - "done" (the default), "go" and "search" submit it, and where the keyboard is on the screen end its typing, the
  *     keyboard put away;
  *   - "send" submits it and leaves it typed in, the keyboard kept up for the next message;
  *   - "next" submits nothing and moves the focus on to the next field (Tab's way), which takes the keyboard where it
  *     is on the screen.
  *
  * Where the platform has no field of its own (a Roku, an Apple TV) the platform's keyboard's OK is the same return
  * key. Plain Scala, so the desktop's specs read the rule as every backend has it. */
object ReturnKey {
  /** The actions a field's return key may say it does, as `InputView.action` takes them. */
  val actions: List[String] = List("done", "go", "search", "send", "next")

  /** Whether a return key saying `action` moves the focus on to the next field ("next") rather than submitting. */
  def movesOn(action: String): Boolean = action == "next"

  /** Whether a return key saying `action` submits the field: every action but "next". */
  def submits(action: String): Boolean = !movesOn(action)

  /** Whether a return key saying `action`, pressed on a keyboard on the screen, leaves the field typed in, the keyboard
    * up: "send", a message's, which is followed by the next. Every other action ends the typing, "next" by moving on. */
  def keepsTyping(action: String): Boolean = action == "send"

  /** Whether the platform puts the keyboard on the screen away after the app has heard a field's return key, where the
    * field still has it: unless its action keeps it typed in ("send"). A field the app moved the focus on from ("next",
    * or its own action) no longer has the keyboard, and nothing more is done. */
  def endsTyping(action: String): Boolean = !keepsTyping(action)
}
