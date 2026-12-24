package everyui.qt

import everyui.component.InputView
import everyui.file.PickedFile
import everyui.render.FileAccess
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.file.Files

/** A bitmap pasted on Qt goes to the field with no name of its own: the layer hands it over as a `data:` address
  * (everyui_qt.cpp's `offerPaste`), as a PNG in the temporary directory before 0.1.109 ("everyui-paste-<pid>-<n>.png"),
  * whose name leaks into nothing; the field names it as `pasteName` says. A file copied in a file manager keeps its own
  * name. On both editions. */
class QtPasteNameSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val stamped = """Pasted image \d{4}-\d{2}-\d{2} at \d{2}\.\d{2}\.\d{2}( \(\d+\))?\.png"""

  // a file named `name` in a directory of its own, with a few bytes, removed after `f`
  private def file[T](name: String)(f: File => T): T = {
    val dir = Files.createTempDirectory("everyui-qt-paste").toFile
    val made = new File(dir, name)
    Files.write(made.toPath, Array[Byte](1, 2, 3))
    try f(made)
    finally {
      made.delete()
      dir.delete()
    }
  }

  "The picture the layer keeps of a paste" should {
    "have no name of its own, where a file copied keeps its own" in {
      file("everyui-paste-4242-7.png") { kept =>
        FileAccess.pasteFile(kept) shouldBe true
        FileAccess.picked(kept.getPath).map(f => (f.name, f.mime)) shouldBe Some("" -> "image/png")
      }
      file("everyui-paste-notes.png") { own =>
        FileAccess.pasteFile(own) shouldBe false
        FileAccess.picked(own.getPath).map(_.name) shouldBe Some("everyui-paste-notes.png")
      }
      file("diagram.png")(own => FileAccess.picked(own.getPath).map(_.name) shouldBe Some("diagram.png"))
    }
    "be named by the field as a paste reaches it, as the app says where it says" in {
      val input = new InputView()
      var heard = List.empty[PickedFile]
      input.pastedFiles @= Some(f => heard = heard :+ f)
      everyui.ui.children += input
      try {
        def paste(f: File): Unit = Host.handle(input.node.sg, Ids.PasteFiles, 0.0, 0.0, f.getPath)
        file("everyui-paste-4242-8.png")(paste)
        heard.map(_.name) match {
          case List(name) => name should fullyMatch regex stamped
          case other => fail("heard " + other)
        }
        input.pasteName @= ((mime, _) => "Clip." + everyui.file.FileTypes.extensionOf(mime))
        Host.handle(input.node.sg, Ids.PasteFiles, 0.0, 0.0, "data:image/png;base64,AQID")
        file("diagram.png")(paste)
        heard.drop(1).map(_.name) shouldBe List("Clip.png", "diagram.png")
        heard.exists(_.name.startsWith("everyui-paste-")) shouldBe false
      } finally {
        everyui.ui.children -= input
        input.dispose()
      }
    }
  }
}
