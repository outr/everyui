package everyui.file

import com.sun.javafx.scene.input.DragboardHelper
import everyui.chat.ComposerSpec
import everyui.component.{Component, Container}
import everyui.list.{Drop, DropPosition}
import everyui.tree.{Tree, TreeModel}
import everyui.{FxSpec, ui}
import javafx.scene.input.{DragEvent, TransferMode}
import reactify.*

import java.io.File

/** Files dragged in from outside the app on the desktop (JavaFX's drag and drop, its events fired as the window fires
  * them): `Files.dropTargetAt` hears where they are held and land, in the target's own coordinates, and a Tree that takes
  * files (`takeFiles`) lights the row under them as its `accepts` lets them land, and hears them land in that row through
  * its `dropped`, the files beside where; `Files.dropTarget` still hears the files come, go and land as it did. */
class FileDropSpec extends FxSpec {
  private lazy val files: List[File] = {
    val dir = java.nio.file.Files.createTempDirectory("file-drop")
    List("a.txt", "b.png").map { name =>
      val f = dir.resolve(name).toFile
      java.nio.file.Files.write(f.toPath, Array.fill[Byte](8)(65))
      f
    }
  }

  /** `kind` fired at `on`'s point `x`, `y` (its own coordinates), as the window fires it. */
  private def drag(on: Component, kind: javafx.event.EventType[DragEvent], x: Double, y: Double): Unit = fx {
    val board = DragboardHelper.createDragboard(new ComposerSpec.Board(files))
    val scene = on.node.fx.localToScene(x, y)
    javafx.event.Event.fireEvent(on.node.fx, new DragEvent(kind, board, scene.getX, scene.getY, scene.getX, scene.getY,
      TransferMode.COPY, null, null, null))
  }

  private def onScreen[T](parts: Component*)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children ++= parts
    }
    try test finally fx(ui.children.clear())
  }

  "A drop target" should {
    "hear where files are held and where they land, in its own coordinates" in {
      val box = fx(new Container)
      var heard: List[String] = Nil
      var hovered: List[Boolean] = Nil
      fx {
        box.position.left @= 100.0
        box.position.top @= 50.0
        box.size.width @= 300.0
        box.size.height @= 200.0
        Files.dropTargetAt(box)(over => heard :+= over.map(p => "over " + p.x.round + " " + p.y.round).getOrElse("gone"))(d =>
          heard :+= "dropped " + d.at.x.round + " " + d.at.y.round + " " + d.files.map(_.name).mkString(","))
        Files.dropTarget(box)(h => hovered :+= h)(_ => ())
      }
      onScreen(box) {
        drag(box, DragEvent.DRAG_ENTERED, 30.0, 40.0)
        drag(box, DragEvent.DRAG_OVER, 30.0, 40.0)
        drag(box, DragEvent.DRAG_OVER, 120.0, 90.0)
        drag(box, DragEvent.DRAG_DROPPED, 150.0, 110.0)
        heard shouldBe List("over 30 40", "over 30 40", "over 120 90", "gone", "dropped 150 110 a.txt,b.png")
        // and the hover alone, as it came and went, once each
        hovered shouldBe List(true, false)
      }
    }
  }

  "A tree that takes files" should {
    "light the folder under them and take them into it" in {
      val model = fx(new TreeModel[String](s => s))
      val tree = fx(new Tree[String](model, s => s))
      var dropped: List[Drop] = Nil
      fx {
        model.setChildren(None, List("/a", "/b", "/c"))
        List("/a", "/b", "/c").foreach(f => model.setChildren(Some(f), List(f + "/x")))
        tree.size.width @= 300.0
        tree.size.height @= 300.0
        tree.takeFiles()
        tree.accepts @= (d => d.outside && d.position == DropPosition.Into)
        tree.dropped.attach(d => dropped :+= d)
      }
      onScreen(tree) {
        val row = fx(tree.list.heightAt(0))
        // the top edge of the third folder: before it, which the app does not take, so nothing is lit
        drag(tree.list, DragEvent.DRAG_ENTERED, 60.0, row * 2.0 + 2.0)
        drag(tree.list, DragEvent.DRAG_OVER, 60.0, row * 2.0 + 2.0)
        fx(tree.list.dropHover()) shouldBe None
        // the middle of the second: into it, lit, and let go there (a folder held into opens 0.7 s on, moving the rows
        // under it: let go in the folder lit, however long the steps take)
        drag(tree.list, DragEvent.DRAG_OVER, 60.0, row * 1.5)
        fx(tree.list.dropHover()) shouldBe Some(Drop(tree, Nil, Some("/b"), DropPosition.Into, outside = true))
        fx(tree.list.rowAt(1).flatMap(_.drop())) shouldBe Some(DropPosition.Into)
        drag(tree.list, DragEvent.DRAG_DROPPED, 60.0, row * 1.5)
        dropped.map(d => (d.target, d.position, d.outside, d.keys, d.files.map(_.name))) shouldBe
          List((Some("/b"), DropPosition.Into, true, Nil, List("a.txt", "b.png")))
        fx(tree.list.dropHover()) shouldBe None
        // what the tree's own rows' drags see is unchanged: not outside, no files
        fx(dropped.head.from) shouldBe tree
      }
    }
  }
}
