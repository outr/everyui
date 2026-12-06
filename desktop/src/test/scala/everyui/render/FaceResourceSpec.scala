package everyui.render

import everyui.FxSpec
import everyui.component.MaterialIconView
import everyui.font.{Face, Faces, MaterialIcon}

import java.io.File
import java.nio.file.Files

/** A bundled face where the app has no assets beside it (a tray, a single native executable, a working directory
  * elsewhere): `Host.font` reads EveryUI's own from the classpath (`everyui/fonts/`, in the backend's jar) when
  * `assets/fonts/` lacks it, and a face in neither fails naming both places looked. Voidcraft's tray, run on Windows
  * from a directory with no assets, failed to open its popover: "could not load font MaterialIcons-Regular.ttf". */
class FaceResourceSpec extends FxSpec {
  /** `f` with `Host.assets` an empty directory of its own, put back after. */
  private def withoutAssets[T](f: File => T): T = {
    val empty = Files.createTempDirectory("everyui-no-assets").toFile
    val was = Host.assets
    Host.assets = empty
    try f(empty) finally {
      Host.assets = was
      empty.delete()
    }
  }

  "Host.font" should {
    "load Material Icons from the classpath when the assets have no fonts/" in {
      withoutAssets { _ =>
        // (loadFace itself: Host.font remembers a face another spec loaded from the assets by its file)
        val loaded = fx(Host.loadFace(Faces.MaterialIcons.file, 24.0))
        loaded should not be null
        loaded.getFamily shouldBe "Material Icons"
        fx(Host.font(Faces.MaterialIcons, 24.0).getFamily) shouldBe "Material Icons"
      }
    }
    "give a MaterialIconView its face when the assets have no fonts/" in {
      withoutAssets { _ =>
        val family = fx {
          val view = new MaterialIconView(MaterialIcon.Home, 24.0)
          val text = view.node.fx.asInstanceOf[javafx.scene.text.Text]
          text.getFont.getFamily
        }
        family shouldBe "Material Icons"
      }
    }
    "fail naming both places for a face found in neither" in {
      withoutAssets { empty =>
        val nowhere = new Face("Nowhere", 400, "Nowhere-Regular.ttf", 1000.0, 800.0, 200.0)
        val failure = the[IllegalStateException] thrownBy fx(Host.font(nowhere, 16.0))
        failure.getMessage should include("Nowhere-Regular.ttf")
        failure.getMessage should include(new File(empty, "fonts/Nowhere-Regular.ttf").getAbsolutePath)
        failure.getMessage should include("everyui/fonts/Nowhere-Regular.ttf")
      }
    }
  }
}
