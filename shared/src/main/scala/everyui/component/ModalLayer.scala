package everyui.component

/** One dialog on [[Modal]]'s stack: the sheet it sits on, the panel it is, what had the focus before it (and gets it
  * back when it closes), what hears it close, what it wants focused, whether Back or a click on the sheet may close
  * it, whether the panel is centred on the sheet, whether it is kept whole once it closes, to be put up again, and the
  * dialog it was put up from (`from`: the one on top and in view as it went up), which takes it down with it as it
  * closes. Each layer hears Back for itself, registered as it goes up, so the handlers of the dialog under it
  * (registered after that one went up) are exactly where they were once this one is gone. */
private[component] class ModalLayer(val sheet: Container,
                                    val panel: Container,
                                    var before: Option[Component],
                                    val after: () => Unit,
                                    val inside: Component,
                                    val dismissible: Boolean,
                                    val centred: Boolean,
                                    val keep: Boolean,
                                    val from: Option[ModalLayer]) {
  /** What stops this layer hearing Back. */
  var release: () => Unit = () => ()

  // its shortcuts, made the first time they are asked for (`Modal.keymap`)
  private var shortcuts: Option[everyui.keymap.Keymap] = None

  /** Its own shortcuts, in force while it is the dialog on top (`Modal.keymap`). */
  def keymap: everyui.keymap.Keymap = {
    if (shortcuts.isEmpty) shortcuts = Some(new everyui.keymap.Keymap)
    shortcuts.get
  }

  /** Its shortcuts, where any were asked for. */
  def keymapMade: Option[everyui.keymap.Keymap] = shortcuts

  /** Whether it was put up from `layer`, or from one put up from it. */
  def descends(layer: ModalLayer): Boolean = from.exists(f => (f eq layer) || f.descends(layer))
}
