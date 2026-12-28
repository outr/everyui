package everyui.monaco

/** A code lens pressed: the `lens` as its provider gave it (or resolved it), in the document `uri`, in `controller`'s
  * editor where one of the app's shows it. `place` is where in the window (as `Menu.at` takes it); none where it was not
  * a pointer that pressed it. */
case class MonacoCodeLensPress(lens: MonacoCodeLens, uri: String, controller: Option[MonacoController] = None,
                               place: Option[(Double, Double)] = None)
