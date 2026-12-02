package everyui.chat

/** One message in a [[Composer]]'s queue as what is drawn for it and done to it see it (`Composer.queueChip`,
  * `Composer.draftActions`): its words and files (`draft`), the app's own item where the app holds it rather than the
  * composer (`held`, `HeldDraft`), and the composer. `chip` is EveryUI's own chip for it (`QueueChip`: its handle, its
  * keys, its actions), made the first time it is asked for. */
final class QueuedCtx(val draft: Draft, val held: Option[HeldDraft], val composer: Composer) {
  /** EveryUI's own chip for it, made the first time it is asked for. */
  def chip: QueueChip = made.getOrElse {
    val c = maker(this)
    made = Some(c)
    c
  }

  /** It taken off the queue: the composer's own message never to be sent, the focus kept on the queue; the app's taken
    * out of `Composer.held`. */
  def take(): Unit = taker()

  // what makes its chip and takes it off, as its queue gives them, and its chip once made
  private[chat] var maker: QueuedCtx => QueueChip =
    (_: QueuedCtx) => throw new IllegalArgumentException("a queued message drawn out of its queue")
  private[chat] var taker: () => Unit = () => ()
  private[chat] var made: Option[QueueChip] = None
}
