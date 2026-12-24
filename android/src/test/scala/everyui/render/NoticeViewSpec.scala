package everyui.render

import everyui.Color
import everyui.access.Access
import everyui.theme.{Palette, Tones}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The plain rules of a notice's own look (`NoticeViewRules`), apart from Android's classes: the width Android's frame
  * leaves it; its colours on Android's ground, whatever the app's own theme; and each tap an identifier of its own. */
class NoticeViewSpec extends AnyWordSpec with Matchers {
  "A view's width" should {
    "be what the frame leaves on a phone, and no wider than a tablet's shade" in {
      NoticeViewRules.width(360) shouldBe 240.0
      NoticeViewRules.width(412) shouldBe 292.0
      NoticeViewRules.width(1280) shouldBe 360.0
      NoticeViewRules.width(0) shouldBe 160.0
    }
  }

  "A view's room" should {
    "be what the documentation promises, but on a phone whose shade is known" in {
      NoticeViewRules.room(37, "samsung", 1.0, buttons = false) shouldBe 252.0
      NoticeViewRules.room(30, "Google", 1.2, buttons = false) shouldBe 252.0
      NoticeViewRules.room(99, "Google", 1.2, buttons = false) shouldBe 252.0
      NoticeViewRules.room(37, "Google", Double.NaN, buttons = false) shouldBe 266.0 +- 0.01
    }
    "be less with buttons under it before Android 12, whose shade is lower" in {
      NoticeViewRules.room(30, "Google", 1.0, buttons = true) shouldBe 188.0
      NoticeViewRules.room(24, "samsung", 1.3, buttons = true) shouldBe 188.0
      NoticeViewRules.room(31, "samsung", 1.0, buttons = true) shouldBe 252.0
      NoticeViewRules.room(36, "Google", 1.0, buttons = true) shouldBe 266.0 +- 0.01
    }
    "be Android's own shade's on Google's, higher as the text is larger" in {
      NoticeViewRules.room(31, "Google", 1.0, buttons = false) shouldBe 252.0 +- 0.01
      NoticeViewRules.room(35, "Google", 1.0, buttons = true) shouldBe 252.0
      // a little over 320 seen to fit on a Pixel with Android 17 at 120%
      NoticeViewRules.room(37, "Google", 1.2, buttons = false) shouldBe 333.2 +- 0.01
      NoticeViewRules.room(37, "Google", 0.85, buttons = false) shouldBe
        NoticeViewRules.room(37, "Google", 1.0, buttons = false)
    }
  }

  "A notice's ground" should {
    "be light before Android 10, whose shade has no dark one" in {
      NoticeViewRules.dark(28, night = true) shouldBe false
      NoticeViewRules.dark(29, night = true) shouldBe true
      NoticeViewRules.dark(37, night = false) shouldBe false
    }
  }

  "A view's layouts" should {
    val dir = List("android/widget-res/layout", "widget-res/layout", "../android/widget-res/layout")
      .map(p => new java.io.File(p)).find(_.isDirectory).getOrElse(fail("no widget-res from " + new java.io.File(".").getAbsolutePath))
    val layouts = dir.listFiles.toList.filter(_.getName.startsWith("everyui_widget_notice"))
      .map(f => f.getName -> new String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8"))

    "have words with no font padding, which would cut the last line off" in {
      val words = layouts.filter(_._2.contains("<TextView"))
      words.map(_._1).toSet shouldBe Set("everyui_widget_notice_text.xml", "everyui_widget_notice_text_fill.xml",
        "everyui_widget_notice_text_wrap.xml", "everyui_widget_notice_button.xml")
      words.foreach((name, xml) => withClue(name)(xml should include("android:includeFontPadding=\"false\"")))
    }
    "take no colour from Android's theme, which in the shade is not the ground's" in {
      layouts.foreach((name, xml) => withClue(name) {
        xml should not include "?android"
        xml should not include "textAppearance"
      })
    }
  }

  "A view's colours" should {
    // an app dark in both modes, as one with a dark theme alone sets its widgets
    val own = Palette.dark.copy(accent = Color.fromHex("ffe082"), text = Color.White)

    "have the words Android's ground needs, not the app's" in {
      NoticeViewRules.palette(Palette.light, own).text shouldBe Palette.light.text
      NoticeViewRules.palette(Palette.dark, own).muted shouldBe Palette.dark.muted
    }
    "have the app's accent, made readable there" in {
      val light = NoticeViewRules.palette(Palette.light, own)
      light.accent shouldBe own.accent
      light.accentText shouldBe None
      Access.contrast(Tones.readable(light.accent, light), Palette.light.surface) should be >= 4.5
    }
  }

  "Each tap" should {
    "have an identifier no other of any notice has" in {
      val all = for (key <- List("tag:a", "tag:a:1", "tag:1", "n1"); n <- 1 to 12) yield NoticeViewRules.identifier(key, n)
      all.distinct.size shouldBe all.size
    }
  }
}
