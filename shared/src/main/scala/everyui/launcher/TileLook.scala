package everyui.launcher

/** What a quick settings tile says and where a press opens the app: its label, the line under it (Android 10 and later)
  * and the path. */
private[everyui] case class TileLook(label: String, subtitle: String, path: String) {
  /** This over what the build `declared`: its label and path where this has none. */
  def over(declared: TileLook): TileLook = TileLook(if (label.trim.isEmpty) declared.label else label, subtitle,
    if (path.isEmpty) declared.path else path)
}
