package everyui.monaco

/** A press in the editor's margin (`MonacoController.onGutterPress`): on which `part`, beside which `line`, and where in
  * the window (`x`, `y`, as `Menu.at` takes them). `secondary` is a right click, or a finger held there. `marks` are the
  * ids (`deltaDecorations`' answer) of the glyphs beside that line as it is now, however it has moved since. */
case class MonacoGutterPress(part: MonacoGutterPart, line: Int, x: Double, y: Double, secondary: Boolean = false,
                             marks: List[String] = Nil)
