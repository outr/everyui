package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The layouts a widget's words with a shadow have (`WidgetNode.Shadowed`): those without one, and the shadow. */
class WidgetLayoutSpec extends AnyWordSpec with Matchers {
  private val res = List("android/widget-res", "widget-res", "../android/widget-res").map(p => new java.io.File(p))
    .find(_.isDirectory).getOrElse(fail("no widget-res from " + new java.io.File(".").getAbsolutePath))
  private def read(path: String): String =
    new String(java.nio.file.Files.readAllBytes(new java.io.File(res, path).toPath), "UTF-8")
  private val attribute = "(?:android:|xmlns:)[A-Za-z_]+=\"[^\"]*\"".r
  private def attributes(name: String): Set[String] =
    attribute.findAllIn(read("layout/everyui_widget_" + name + ".xml")).toSet

  "Words with a shadow" should {
    "be as those without one, but for the shadow and its room" in {
      List("text", "text_fill", "text_wrap").foreach { name =>
        val more = attributes(name + "_shadow") -- attributes(name)
        withClue(name) {
          (attributes(name) -- attributes(name + "_shadow")) shouldBe empty
          more.map(_.takeWhile(_ != '=')) shouldBe Set("android:shadowColor", "android:shadowDx", "android:shadowDy",
            "android:shadowRadius", "android:paddingStart", "android:paddingEnd", "android:paddingBottom")
        }
      }
    }
    "have the shadow of one size on every density, which a layout says in pixels" in {
      val number = "name=\"everyui_widget_shadow_(blur|drop)\" format=\"float\" type=\"dimen\">([0-9.]+)<".r
      List("" -> 1.0, "-hdpi" -> 1.5, "-xhdpi" -> 2.0, "-xxhdpi" -> 3.0, "-xxxhdpi" -> 4.0).foreach { (density, scale) =>
        val said = number.findAllMatchIn(read("values" + density + "/everyui_widget_shadow.xml"))
          .map(m => m.group(1) -> m.group(2).toDouble / scale).toMap
        withClue(density)(said shouldBe Map("blur" -> 2.5, "drop" -> 0.5))
      }
    }
  }
}
