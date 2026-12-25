package everyui.map

/** A tile that would not come (`MapView.tileFailed`): which `tile`, the `address` it was asked for at, the HTTP
  * `status` it was refused with (429 for too many asked, 403 for a key not taken) where the platform says it, how many
  * `tries` in a row have failed, and whether it is `retrying`: asked for again later, less and less often, while it is
  * in view; false once the server has said several times over that it has no such tile.
  *
  * The desktop, Android, Qt, an iPhone, an iPad and an Apple TV say the status (the desktop none for a 404 or a 410,
  * which it knows only as not there); a browser and a Roku say only that the picture failed, and there it is None
  * whatever the server answered, as it is where nothing answered at all.
  *
  * The address is as the app's own `TileSource` made it, with any key in it: leave it out of what is logged. */
case class TileProblem(tile: MapTile, address: String, status: Option[Int], tries: Int, retrying: Boolean)
