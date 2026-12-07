package everyui.monaco

/** What a code action provider is asked about: the model, the `range` (the selection, or the cursor), the `markers`
  * there, what asked (`trigger`), the kind asked for if only one is (`only`), and the `token` Monaco cancels as it stops
  * waiting. */
case class MonacoCodeActionParams(uri: String, languageId: String, value: String, range: MonacoRange,
                                  markers: List[MonacoMarker], trigger: MonacoCodeActionTriggerKind,
                                  only: Option[String] = None,
                                  token: MonacoCancellationToken = MonacoCancellationToken.never)
