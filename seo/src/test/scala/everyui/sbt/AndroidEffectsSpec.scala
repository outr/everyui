package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What sbt-everyui writes for an app's effects over its notices on Android (AndroidEffects): a layout for each, drawn at
  * its vector's own size from the top left, and what is wrong with one declared. */
class AndroidEffectsSpec extends AnyWordSpec with Matchers {
  private val confetti = AndroidEffect("confetti", 1300)

  private def moved(vector: String): String =
    "<animated-vector xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
      "  <aapt:attr name=\"android:drawable\">" + vector + "</aapt:attr>\n</animated-vector>\n"

  private val vector = "<vector\n android:width=\"600dp\" android:height=\"280.5dp\" android:viewportWidth=\"600\"></vector>"
  private val drawables = Map("confetti" -> moved(vector), "still" -> vector,
    "apart" -> "<animated-vector\n android:drawable=\"@drawable/still\"></animated-vector>",
    "endless" -> moved(vector).replace("</animated", "<objectAnimator android:repeatCount=\"infinite\"/></animated"),
    "sizeless" -> moved("<vector android:viewportWidth=\"600\"></vector>"))

  "An effect's size" should {
    "be its vector's, in its own file or the one it names" in {
      AndroidEffects.size("confetti", drawables.get) shouldBe Some(("600", "280.5"))
      AndroidEffects.size("apart", drawables.get) shouldBe Some(("600", "280.5"))
      AndroidEffects.size("sizeless", drawables.get) shouldBe None
      AndroidEffects.size("none", drawables.get) shouldBe None
    }
  }

  "An effect's files" should {
    val files = AndroidEffects.files(confetti, "600", "280.5").toMap
    val layout = files("layout/everyui_widget_effect_confetti.xml")

    "draw it at that size, from the top left whichever way the language is written" in {
      layout should include("android:layout_width=\"600dp\"")
      layout should include("android:layout_height=\"280.5dp\"")
      layout should include("android:layout_gravity=\"top|left\"")
      layout should include("android:indeterminateDrawable=\"@drawable/confetti\"")
      layout should include("android:indeterminateTint=\"@null\"")
    }
    "show it for as long as it plays, once" in {
      layout should include("android:layoutAnimation=\"@anim/everyui_widget_effect_confetti_once\"")
      layout should include("android:translationY=\"-10000px\"")
      files("anim/everyui_widget_effect_confetti_once.xml") should include(
        "android:animation=\"@anim/everyui_widget_effect_confetti\"")
      val held = files("anim/everyui_widget_effect_confetti.xml")
      held should include("android:duration=\"1300\"")
      held should include("android:fromYDelta=\"10000\"")
      held should include("android:toYDelta=\"10000\"")
    }
    "each be a file of its own, begun as XML is" in {
      files.size shouldBe 3
      files.foreach((path, text) => withClue(path)(text should startWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!--")))
    }
  }

  "The effects declared" should {
    def wrong(effects: AndroidEffect*): Seq[String] = AndroidEffects.problems(effects, drawables.get)

    "be written where nothing is wrong" in {
      wrong(confetti, AndroidEffect("apart", 400)) shouldBe Nil
    }
    "say what is wrong" in {
      wrong(confetti, confetti) shouldBe Seq("notice effect \"confetti\" is declared twice")
      wrong(AndroidEffect("none", 400)).mkString should include("there is no drawable/none.xml")
      wrong(AndroidEffect("still", 400)).mkString should include("is no animated-vector")
      wrong(AndroidEffect("sizeless", 400)).mkString should include("no android:width and android:height")
      wrong(AndroidEffect("endless", 400)).mkString should include("repeats without end")
      wrong(confetti.copy(milliseconds = 0)).mkString should include("1 to 10000 milliseconds")
      wrong(AndroidEffect("Confetti!", 400)).mkString should include("a name is lower case letters")
    }
  }
}
