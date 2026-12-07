package everyui.monaco

/** What asked for code actions: the user (`Invoke`: Alt+Enter, Ctrl+., a tap on the lightbulb), or the cursor coming to
  * rest (`Auto`: whether to show the lightbulb). Monaco's `CodeActionTriggerType`. */
enum MonacoCodeActionTriggerKind(val wire: Int) {
  case Invoke extends MonacoCodeActionTriggerKind(1)
  case Auto extends MonacoCodeActionTriggerKind(2)
}

object MonacoCodeActionTriggerKind {
  def fromWire(value: Int): MonacoCodeActionTriggerKind = values.find(_.wire == value).getOrElse(Invoke)
}
