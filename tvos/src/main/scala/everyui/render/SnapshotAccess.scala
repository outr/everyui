package everyui.render

import everyui.Color
import everyui.capture.SnapshotImage
import everyui.draw.Figure
import everyui.tvos.{uiPictureHold, uiSnapshot, uiSnapshotWindow}

/** Pictures of the app (`everyui.capture.Snapshot`): UIKit draws its window, or a component's view over the colour
  * behind it, into a picture at the scale asked for (swift/runtime/UniversalRuntime.swift's `pictureOf`), written as a
  * PNG off the main queue. A drawing's figures and a picture's bytes are drawn into none here. */
object SnapshotAccess {
  def supported(): Boolean = true

  def draws(): Boolean = false

  def node(node: RenderNode, scale: Double, done: Option[SnapshotImage] => Unit): Unit =
    uiSnapshot(node.sg, scale, (png: Array[Byte], width: Int, height: Int) => done(taken(png, width, height)))

  def window(scale: Double, done: Option[SnapshotImage] => Unit): Unit =
    uiSnapshotWindow(scale, (png: Array[Byte], width: Int, height: Int) => done(taken(png, width, height)))

  def figures(figures: List[Figure], width: Double, height: Double, scale: Double, background: Option[Color],
              done: Option[SnapshotImage] => Unit): Unit = done(None)

  def fitted(bytes: Array[Byte], mime: String, width: Int, height: Int, done: Option[SnapshotImage] => Unit): Unit =
    done(None)

  /** The PNG held in memory, at an address an image view shows, until `Files.release` lets it go. */
  def preview(png: Array[Byte]): String = uiPictureHold(png, "image/png")

  private def taken(png: Array[Byte], width: Int, height: Int): Option[SnapshotImage] =
    if (png.length == 0) None else Some(SnapshotImage(png, width, height))
}
