package everyui.render

import android.content.ComponentName
import everyui.launcher.TileLook

/** A quick settings tile as the manifest has it (`AppTiles.declared`): its key, its service, its icon among the app's
  * resources, and what it says and opens. */
private[render] case class DeclaredTile(key: String, service: ComponentName, icon: Int, look: TileLook)
