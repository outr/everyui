package everyui.app

import everyui.component.Container
import everyui.file.Files
import everyui.render.Platform
import everyui.theme.Theme
import everyui.tree.{Tree, TreeModel}
import everyui.ui
import reactify.*

/** Files dragged in from outside the app (`demo=filedrop`): a tree of three folders that takes them into the folder
  * under them (`Tree.takeFiles`, its rows' own `accepts` and `dropped`), at (20, 20), 360 by 300, and a box beside it,
  * at (420, 20), 300 by 200, that hears where they are held and land (`Files.dropTargetAt`). Logs where the tree's rows
  * are (`filedrop rows <x> <y> <row height>`), the row lit as files are held (`filedrop over <key> <position>`, `none`
  * once they go), what landed in the tree (`filedrop dropped <key> <position> <names>`), and the box's points
  * (`filedrop box over <x> <y>`, `filedrop box gone`, `filedrop box dropped <x> <y> <names>`, in its own coordinates,
  * rounded). The browser's FileDropCheck, the desktop's FileDropSpec and QtFileDropSpec drive it. */
object FileDropDemo {
  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val model = new TreeModel[String](s => s)
    model.setChildren(None, List("/docs", "/pictures", "/music"))
    List("/docs", "/pictures", "/music").foreach(f => model.setChildren(Some(f), List(f + "/readme.txt")))
    val tree = new Tree[String](model, s => s.substring(s.lastIndexOf('/') + 1))
    tree.position.left @= 20.0
    tree.position.top @= 20.0
    tree.size.width @= 360.0
    tree.size.height @= 300.0
    tree.takeFiles()
    // only into a folder: a file of its own takes none
    tree.accepts @= (d => d.outside && d.position == everyui.list.DropPosition.Into)
    tree.list.dropHover.attach(d => Platform.log("filedrop over " + d.map(h => h.target.getOrElse("-") + " " + h.position.toString).getOrElse("none")))
    tree.dropped.attach(d => Platform.log("filedrop dropped " + d.target.getOrElse("-") + " " + d.position.toString + " " +
      d.files.map(_.name).mkString(",")))

    val box = new Container
    box.position.left @= 420.0
    box.position.top @= 20.0
    box.size.width @= 300.0
    box.size.height @= 200.0
    box.backgroundColor := Theme.surface()
    Files.dropTargetAt(box) { over =>
      Platform.log(if (over.isEmpty) "filedrop box gone" else "filedrop box over " + over.get.x.round.toString + " " + over.get.y.round.toString)
    } { drop =>
      Platform.log("filedrop box dropped " + drop.at.x.round.toString + " " + drop.at.y.round.toString + " " +
        drop.files.map(_.name).mkString(","))
    }
    ui.children ++= List(tree, box)
    Platform.after(0.5, () => Platform.log("filedrop rows " + tree.list.absoluteLeft.round.toString + " " +
      tree.list.absoluteTop.round.toString + " " + tree.list.heightAt(0).round.toString))
  }
}
