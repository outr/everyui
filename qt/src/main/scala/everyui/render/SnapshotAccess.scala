package everyui.render

import everyui.Color
import everyui.capture.SnapshotImage
import everyui.draw.Figure
import everyui.qt.{Abi, Host}

/** Pictures of the app (`everyui.capture.Snapshot`): the Qt layer draws a node, or the window's root, into an image
  * (QWidget::render) over the first solid background round it, and hands it back as a PNG; figures and a picture's
  * bytes are drawn there too (QSvgRenderer, QImage). */
object SnapshotAccess {
  def supported(): Boolean = true
  def draws(): Boolean = true

  /** The node's own box, over the nearest background round it. */
  def node(node: RenderNode, scale: Double, done: Option[SnapshotImage] => Unit): Unit = done(taken(node.sg, scale))

  /** The window's root at the window's size, over its background. */
  def window(scale: Double, done: Option[SnapshotImage] => Unit): Unit = done(taken(Host.root, scale))   // the window acting's

  /** The figures as a drawing draws them, `width` by `height` at `scale`, over `background` (clear for none). */
  def figures(figures: List[Figure], width: Double, height: Double, scale: Double, background: Option[Color],
              done: Option[SnapshotImage] => Unit): Unit = {
    val (w, h) = (math.max(1, math.round(width * scale).toInt), math.max(1, math.round(height * scale).toInt))
    done(drawn(RenderNode.svg(figures, width, height).getBytes("UTF-8"), w, h, fit = false, background.fold("")(_.toHexAlpha)))
  }

  /** A picture's bytes drawn into a PNG `width` by `height`, kept in proportion and centred, clear round it. */
  def fitted(bytes: Array[Byte], mime: String, width: Int, height: Int, done: Option[SnapshotImage] => Unit): Unit =
    done(drawn(bytes, width, height, fit = true, ""))

  /** A file of the app's own, gone when it quits. */
  def preview(png: Array[Byte]): String = {
    val file = java.nio.file.Files.createTempFile("everyui-snapshot", ".png")
    file.toFile.deleteOnExit()
    java.nio.file.Files.write(file, png)
    "file://" + file.toAbsolutePath.toString
  }

  private def taken(node: Long, scale: Double): Option[SnapshotImage] = {
    val size = new Array[Int](2)
    val png = Abi.eui_snapshot(node, scale, size)
    if (png == null) None else Some(SnapshotImage(png, size(0), size(1)))
  }

  private def drawn(source: Array[Byte], width: Int, height: Int, fit: Boolean, fill: String): Option[SnapshotImage] =
    if (source.isEmpty || width <= 0 || height <= 0) None
    else {
      val png = Abi.eui_picture(source, width, height, if (fit) 1 else 0, fill)
      if (png == null) None else Some(SnapshotImage(png, width, height))
    }
}
