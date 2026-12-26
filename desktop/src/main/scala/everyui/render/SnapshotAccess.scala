package everyui.render

import everyui.capture.{Snapshot, SnapshotImage}
import everyui.draw.Figure
import javafx.geometry.Rectangle2D
import javafx.scene.{Node, SnapshotParameters}
import javafx.scene.image.{PixelFormat, WritableImage}
import javafx.scene.layout.{Pane, Region}
import javafx.scene.paint.{Color, Paint}
import javafx.scene.transform.Scale

/** Pictures of the app (`everyui.capture.Snapshot`): JavaFX draws a node, or the scene's root, into an image
  * (`Node.snapshot`) at the scale asked for, over the colour behind it; the image is written as a PNG on a thread of its
  * own (by hand, as `--screenshot` writes one, with no AWT) and answered on the FX thread. */
object SnapshotAccess {
  def supported(): Boolean = true

  def draws(): Boolean = true

  /** The node's own box, from its parent's point of view, over the nearest background round it. */
  def node(node: RenderNode, scale: Double, done: Option[SnapshotImage] => Unit): Unit = onFx { () =>
    val fx = node.fx
    val width = node.getWidth()
    val height = node.getHeight()
    if (width * scale < 0.5 || height * scale < 0.5) done(None)
    else {
      val at = fx.localToParent(0.0, 0.0)
      taken(fx, new Rectangle2D(at.getX * scale, at.getY * scale, width * scale, height * scale), scale, behind(fx), done)
    }
  }

  /** The scene's root at the scene's size, over its fill. */
  def window(scale: Double, done: Option[SnapshotImage] => Unit): Unit = onFx { () =>
    val scene = Host.scene
    if (scene == null || scene.getWidth * scale < 0.5 || scene.getHeight * scale < 0.5) done(None)
    else taken(scene.getRoot, new Rectangle2D(0.0, 0.0, scene.getWidth * scale, scene.getHeight * scale), scale,
      Option(scene.getFill).getOrElse(Color.WHITE), done)
  }

  /** The window as `Platform.screenshot` answers it: a PNG in base64 at the screen's own pixels, no more than 1920 of them
    * across, taken and written here and now; "" off the FX thread, before there is a window, or where it is not drawn. */
  def screenshot(): String = {
    val scene = Host.scene
    if (!javafx.application.Platform.isFxApplicationThread || scene == null || scene.getWidth < 0.5 || scene.getHeight < 0.5) ""
    else
      try {
        val scale = Snapshot.shotScale(scene.getWidth, Host.outputScale())
        val (width, height, argb) = pixels(scene.getRoot, new Rectangle2D(0.0, 0.0, scene.getWidth * scale,
          scene.getHeight * scale), scale, Option(scene.getFill).getOrElse(Color.WHITE))
        java.util.Base64.getEncoder.encodeToString(encoded(width, height, argb))
      } catch {
        case e: Exception =>
          Platform.logError("screenshot: could not draw the window", e)
          ""
      }
  }

  /** The figures as a drawing draws them (an SVGPath each, rounded ends and joins), in a pane of their size that is in
    * no scene. */
  def figures(figures: List[Figure], width: Double, height: Double, scale: Double, background: Option[everyui.Color],
              done: Option[SnapshotImage] => Unit): Unit = onFx { () =>
    val pane = new Pane()
    pane.resize(width, height)
    val drawing = new RenderNode(pane)
    drawing.setFigures(figures)
    taken(pane, new Rectangle2D(0.0, 0.0, width * scale, height * scale), scale,
      background.map(RenderNode.paintOf).getOrElse(Color.TRANSPARENT), done)
  }

  /** A picture's bytes drawn into a PNG `width` by `height`, kept in proportion and centred, clear round it: what
    * JavaFX decodes (PNG, JPEG, GIF, BMP); None for the rest, an SVG among them. */
  def fitted(bytes: Array[Byte], mime: String, width: Int, height: Int, done: Option[SnapshotImage] => Unit): Unit = {
    val image = new javafx.scene.image.Image(new java.io.ByteArrayInputStream(bytes), width.toDouble, height.toDouble,
      true, true)
    if (image.isError || image.getWidth < 1.0 || image.getHeight < 1.0) done(None)
    else {
      val w = math.min(width, image.getWidth.toInt)
      val h = math.min(height, image.getHeight.toInt)
      val drawn = new Array[Int](w * h)
      image.getPixelReader.getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance, drawn, 0, w)
      val argb = new Array[Int](width * height)
      val left = (width - w) / 2
      val top = (height - h) / 2
      var y = 0
      while (y < h) {
        System.arraycopy(drawn, y * w, argb, (top + y) * width + left, w)
        y += 1
      }
      done(Some(SnapshotImage(encoded(width, height, argb), width, height)))
    }
  }

  /** A file of the app's own, gone when it quits. */
  def preview(png: Array[Byte]): String = {
    val file = java.nio.file.Files.createTempFile("everyui-snapshot", ".png")
    file.toFile.deleteOnExit()
    java.nio.file.Files.write(file, png)
    file.toUri.toString
  }

  private def taken(fx: Node, viewport: Rectangle2D, scale: Double, fill: Paint, done: Option[SnapshotImage] => Unit): Unit = {
    val (width, height, argb) = pixels(fx, viewport, scale, fill)
    Platform.offThread(() => {
      val png = encoded(width, height, argb)
      Platform.later(() => done(Some(SnapshotImage(png, width, height))))
    })
  }

  /** `viewport` of `fx` as JavaFX draws it at `scale` over `fill`: how wide and tall, and its pixels as ARGB. */
  private def pixels(fx: Node, viewport: Rectangle2D, scale: Double, fill: Paint): (Int, Int, Array[Int]) = {
    val params = new SnapshotParameters()
    params.setFill(fill)
    params.setTransform(new Scale(scale, scale))
    params.setViewport(viewport)
    val width = math.max(1, math.round(viewport.getWidth).toInt)
    val height = math.max(1, math.round(viewport.getHeight).toInt)
    val image = fx.snapshot(params, new WritableImage(width, height))
    val argb = new Array[Int](width * height)
    image.getPixelReader.getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance, argb, 0, width)
    (width, height, argb)
  }

  /** ARGB pixels as a PNG: each row unfiltered, RGBA. */
  def encoded(width: Int, height: Int, argb: Array[Int]): Array[Byte] = {
    val rows = new Array[Byte](height * (width * 4 + 1))
    var i = 0
    var y = 0
    while (y < height) {
      rows(i) = 0
      i += 1
      var x = 0
      while (x < width) {
        val p = argb(y * width + x)
        rows(i) = (p >> 16).toByte
        rows(i + 1) = (p >> 8).toByte
        rows(i + 2) = p.toByte
        rows(i + 3) = (p >>> 24).toByte
        i += 4
        x += 1
      }
      y += 1
    }
    Png.encode(width, height, rows)
  }

  /** The first solid colour a region round `fx` is filled with, else the scene's fill (white without one). */
  private def behind(fx: Node): Paint = {
    var at: Node = fx.getParent
    var found: Option[Paint] = None
    while (at != null && found.isEmpty) {
      at match {
        case r: Region if r.getBackground != null =>
          found = r.getBackground.getFills.toArray.toList.collectFirst {
            case f: javafx.scene.layout.BackgroundFill if f.getFill.isInstanceOf[Color] && f.getFill.asInstanceOf[Color].getOpacity >= 1.0 =>
              f.getFill
          }
        case _ => ()
      }
      at = at.getParent
    }
    found.orElse(Option(fx.getScene).flatMap(s => Option(s.getFill))).getOrElse(Color.WHITE)
  }

  private def onFx(f: () => Unit): Unit =
    if (javafx.application.Platform.isFxApplicationThread) f() else javafx.application.Platform.runLater(() => f())
}
