package everyui.monaco

/** What a rename starts from: the `range` of the symbol at the cursor, and the `text` the rename box opens with. */
case class MonacoRenameLocation(range: MonacoRange, text: String)
