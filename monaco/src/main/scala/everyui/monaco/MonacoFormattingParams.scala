package everyui.monaco

/** What a formatter is asked: the model, the `range` to format (none for the whole document), the indentation the
  * editor uses (`tabSize`, `insertSpaces`), and the `token` Monaco cancels as it stops waiting. */
case class MonacoFormattingParams(uri: String, languageId: String, value: String, range: Option[MonacoRange], tabSize: Int,
                                  insertSpaces: Boolean, token: MonacoCancellationToken = MonacoCancellationToken.never)
