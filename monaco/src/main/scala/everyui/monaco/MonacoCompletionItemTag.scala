package everyui.monaco

/** How a suggestion is drawn besides its label: `Deprecated` struck through. Monaco's `CompletionItemTag`. */
enum MonacoCompletionItemTag(val wire: Int) {
  case Deprecated extends MonacoCompletionItemTag(1)
}

object MonacoCompletionItemTag {
  def fromWire(value: Int): Option[MonacoCompletionItemTag] = values.find(_.wire == value)
}
