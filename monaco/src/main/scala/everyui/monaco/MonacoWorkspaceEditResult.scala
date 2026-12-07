package everyui.monaco

/** What applying a MonacoWorkspaceEdit did: the documents `changed`, and those that `failed` (not open and no file
  * editor took them, or a range outside the text or two overlapping), each left as it was. */
case class MonacoWorkspaceEditResult(changed: List[String] = Nil, failed: List[String] = Nil) {
  /** Whether every document took its edits. */
  def applied: Boolean = failed.isEmpty
}
