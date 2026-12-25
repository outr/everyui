package everyui.sbt

/** One of the app's tiles among Android's quick settings (`everyuiTiles`): its key, the name it is known by in
  * `everyui.launcher.Tiles`; its label ("Quick chat", or a string resource, "@string/quick_chat"); its icon, a drawable
  * among the app's resources ("@drawable/quick_chat"), which Android draws as a silhouette, so white on transparent;
  * and the path a press opens the app at, until the app sets another. */
case class AndroidTile(key: String, label: String, icon: String, path: String)
