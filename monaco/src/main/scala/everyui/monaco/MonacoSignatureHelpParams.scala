package everyui.monaco

/** What a signature help provider is asked about, and the `token` Monaco cancels as it stops waiting. */
case class MonacoSignatureHelpParams(uri: String, languageId: String, value: String, position: MonacoPosition,
                                     context: MonacoSignatureHelpContext,
                                     token: MonacoCancellationToken = MonacoCancellationToken.never)
