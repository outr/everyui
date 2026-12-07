package everyui.monaco

/** What a language provider is asked about: the model (`uri`, its language, its `value` as it was asked about), the
  * position, and the `token` Monaco cancels as it stops waiting. */
case class MonacoProviderParams(uri: String, languageId: String, value: String, position: MonacoPosition,
                                token: MonacoCancellationToken = MonacoCancellationToken.never)
