package everyui.monaco

/** What a code lens provider is asked with: the document's `uri`, language and text (`value`), and the token that says
  * when Monaco no longer waits. */
case class MonacoCodeLensParams(uri: String, languageId: String, value: String,
                                token: MonacoCancellationToken = new MonacoCancellationToken)
