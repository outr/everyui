package everyui.launcher

/** What came of asking for a tile among the quick settings (`Tiles.ask`): added; there already; refused by the person
  * (or by Android, which asks no more once they have refused a few times); not asked, as Android would not just then
  * (the app not in front, another request open), the log saying why; or no way to ask here. */
enum TileAnswer {
  case Added, Already, Refused, NotAsked, Unsupported
}

object TileAnswer {
  /** Android's own answer (StatusBarManager's TILE_ADD_REQUEST_ codes: its errors are from 1000). */
  private[everyui] def of(code: Int): TileAnswer = code match {
    case 2 => Added
    case 1 => Already
    case 0 => Refused
    case _ => NotAsked
  }
}
