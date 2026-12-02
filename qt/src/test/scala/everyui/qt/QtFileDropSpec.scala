package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Files dragged in from outside the app on Qt, under each renderer: the example's `demo=filedrop` (FileDropDemo: a
  * tree of three folders at (20, 20), its rows 28 high, that takes files into the folder under them, and a box at
  * (420, 20) that hears where they are) on an X display of the spec's own, a file dragged over them and let go through
  * the window as the system hands a drag (QtWalk's `hold`, `holdto`, `dropheld`: eui_test_window_drop). The box hears
  * where the file is held and lands, in its own coordinates (`Files.dropTargetAt`); the tree lights the folder under it
  * as its `accepts` lets it land, none where it refuses (a folder's top edge, before it), and takes it into the folder
  * under it (`Tree.takeFiles`, its rows' own `accepts` and `dropped`). (A folder held into opens 0.7 s on, as under a
  * drag of the tree's own rows, moving the rows under it: the walk lets go in the folder it lit, so how long the steps
  * take on a loaded machine never moves the row under the file.) */
class QtFileDropSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  for (renderer <- QtOnDisplay.renderers) {
    s"Files dragged in from outside under the $renderer renderer" should {
      lazy val dir = new File("target/everyui-qt-file-drop-spec/" + renderer).getAbsoluteFile
      lazy val file = {
        dir.mkdirs()
        val f = new File(dir, "notes.txt")
        java.nio.file.Files.write(f.toPath, "notes".getBytes("UTF-8"))
        f
      }
      lazy val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=filedrop", "--size=900x640", "--assets=" + QtOnDisplay.assets),
        List("until:filedrop rows:60", "log:box", "hold:450:50:" + file, "holdto:520:110", "dropheld:540:130", "wait:0.3",
          "log:edge", "hold:80:78:" + file, "wait:0.2", "log:second", "holdto:80:62", "wait:0.2", "dropheld:80:62", "wait:0.5",
          "quit").mkString(";"), "1", dir, renderer = renderer)
      // what the demo logged of `what` in a phase of the walk (its `log:` step to the next)
      def said(phase: String, what: String): List[String] =
        ran.after("[walk] log:" + phase).drop(1).takeWhile(l => !l.contains("[walk] log:"))
          .filter(_.contains("[ui] filedrop " + what + " ")).map(l => l.substring(l.indexOf("filedrop " + what + " ") + what.length + 10).trim)
      def clue: String = ran.lines.takeRight(40).mkString("\n")

      "run to its end, the tree's rows where the walk holds the file" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[ui] filedrop rows 20 20 28")) shouldBe true
        }
      }
      "tell the box where the file is held and where it lands, in its own coordinates" in {
        withClue(clue) {
          said("box", "box over").distinct shouldBe List("30 30", "100 90")
          said("box", "box dropped") shouldBe List("120 110 notes.txt")
        }
      }
      "light the folder under the file, and none where the tree refuses it" in {
        withClue(clue) {
          said("edge", "over") shouldBe Nil
          said("second", "over").headOption shouldBe Some("/pictures Into")
        }
      }
      "take the file into the folder it lands on" in {
        withClue(clue) { said("second", "dropped") shouldBe List("/pictures Into notes.txt") }
      }
    }
  }
}
