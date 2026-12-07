package everyui.monaco

/** What a reference provider is asked about: the model, the position, whether the declaration counts, and the `token`
  * Monaco cancels as it stops waiting. */
case class MonacoReferenceParams(uri: String, languageId: String, value: String, position: MonacoPosition,
                                 includeDeclaration: Boolean,
                                 token: MonacoCancellationToken = MonacoCancellationToken.never)
