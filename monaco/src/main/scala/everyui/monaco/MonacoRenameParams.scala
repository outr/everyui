package everyui.monaco

/** What a rename provider is asked: the model, the position of the symbol, its `newName`, and the `token` Monaco
  * cancels as it stops waiting. */
case class MonacoRenameParams(uri: String, languageId: String, value: String, position: MonacoPosition, newName: String,
                              token: MonacoCancellationToken = MonacoCancellationToken.never)
