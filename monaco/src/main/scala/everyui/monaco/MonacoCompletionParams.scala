package everyui.monaco

/** What a completion provider is asked about: the model, the position and why, and the `token` Monaco cancels as it
  * stops waiting. */
case class MonacoCompletionParams(uri: String, languageId: String, value: String, position: MonacoPosition,
                                  context: MonacoCompletionContext,
                                  token: MonacoCancellationToken = MonacoCancellationToken.never)
