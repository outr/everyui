package everyui.qt

import everyui.component.WebView
import everyui.file.Files
import everyui.render.Platform
import everyui.ui

/** `--demo=webfile` (the Qt example only): bytes shown in a WebView as an app's file viewer shows them, through
  * `Files.source(bytes, type)` and the engine's own viewer (Qt WebEngine's PDF viewer, its player), for QtWebFileSpec:
  * the sample PDF (`everyui.app.SamplePdf`) by default, or `--file=<path>` of `--type=<mime>` (a video, a sound). The
  * view fills the window inside a margin of `margin` on a grey ground. Logs `webfile up <address>` once it is given
  * its address, or `webfile none` where the build has no web view, and `webfile download <name> <type> <scheme>` for
  * what the page downloads (the PDF viewer's own button), which it keeps rather than saves. */
object WebFileDemo {
  val margin: Double = 20.0

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#808080")
    val bytes = Host.args.get("file").filter(_.nonEmpty)
      .map(p => java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p))).getOrElse(everyui.app.SamplePdf.bytes)
    val mime = Host.args.get("type").filter(_.nonEmpty).getOrElse("application/pdf")
    val view = new WebView("webfile")
    view.position.left @= margin
    view.position.top @= margin
    view.size.width := ui.size.width() - 2 * margin
    view.size.height := ui.size.height() - 2 * margin
    ui.children += view
    // what the page downloads (the PDF viewer's own button) told, and kept
    view.onDownload @= Some(d => Platform.log("webfile download " + d.name + " " + d.mime + " " + d.url.takeWhile(_ != ':')))
    if (!Platform.webViews()) Platform.log("webfile none")
    else {
      val address = Files.source(bytes, mime)
      view.source @= address
      Platform.log("webfile up " + address)
    }
  }
}
