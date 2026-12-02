package everyui

/** Reactions run in the window that attached them (`Window.reactionsInWindows`): reactify's `ReactionContext`, which
  * captures the window acting as a reaction is attached (or a value first worked out) and makes it the window acting
  * again each time the reaction runs, whoever fired it, then puts back what acted before. */
private[everyui] object WindowReactions extends reactify.ReactionContext {
  override def capture(): AnyRef = Window.capturing
  override def enter(captured: AnyRef): AnyRef = Window.entered(captured.asInstanceOf[Window])
  override def exit(before: AnyRef): Unit = Window.left(before)
}
