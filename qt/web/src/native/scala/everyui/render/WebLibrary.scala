package everyui.render

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The web guests' library (libeveryui_qt_web.so, over Qt WebEngine), which sbt-everyui builds as the app links and
  * embeds in the binary as a resource: opened from those bytes by the first call that needs it, so a window that never
  * makes a guest maps none of Qt WebEngine. */
object WebLibrary {
  /** Where the library is among the resources. */
  val resource = "/everyui-qt-web/libeveryui_qt_web.so"

  /** Whether it is open: tried once, and said once on the log where it fails (embeds then show nothing). */
  lazy val loaded: Boolean = {
    val bytes = Option(getClass.getResourceAsStream(resource)).map(in => try in.readAllBytes() finally in.close())
    bytes match {
      case Some(b) if b.nonEmpty =>
        val ok = WebLoad.eui_web_load(b.at(0), b.length.toCSize) == 0
        if (!ok) Platform.log("ERROR the web guests' library did not load (why is on stderr): embeds show nothing")
        ok
      case _ =>
        Platform.log("ERROR the web guests' library is not in this build (" + resource + "): embeds show nothing")
        false
    }
  }
}
