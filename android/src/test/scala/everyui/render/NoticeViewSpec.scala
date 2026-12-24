package everyui.render

import everyui.Color
import everyui.access.Access
import everyui.theme.{Palette, Tones}
import everyui.widget.{WidgetMotion, WidgetNode}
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
    "have a line a dp high across its column, white to be tinted" in {
      val line = new String(java.nio.file.Files.readAllBytes(new java.io.File(dir, "everyui_widget_divider.xml").toPath), "UTF-8")
      line should include("android:layout_width=\"match_parent\"")
      line should include("android:layout_height=\"1dp\"")
      line should include("@drawable/everyui_widget_card_0")
    }
    "take no colour from Android's theme, which in the shade is not the ground's" in {
      layouts.foreach((name, xml) => withClue(name) {
        xml should not include "?android"
        xml should not include "textAppearance"
      })
    }
  }

  "What moves in a view" should {
    val res = List("android/widget-res", "widget-res", "../android/widget-res").map(p => new java.io.File(p))
      .find(_.isDirectory).getOrElse(fail("no widget-res from " + new java.io.File(".").getAbsolutePath))
    def read(path: String): String =
      new String(java.nio.file.Files.readAllBytes(new java.io.File(res, path).toPath), "UTF-8")
    val moving = List(WidgetMotion.FromStart, WidgetMotion.FromEnd, WidgetMotion.FromBelow, WidgetMotion.Pop,
      WidgetMotion.Leave).map(NoticeViewRules.moving)
    val animation = "android:(?:layoutAnimation|animation)=\"@anim/([a-z_]+)\"".r

    "have a layout of its own for each way, whose animations are there" in {
      moving.distinct.size shouldBe moving.size
      (moving :+ "notice_close").foreach { name =>
        val each = animation.findAllMatchIn(read("layout/everyui_widget_" + name + ".xml")).map(_.group(1)).toList
        withClue(name)(each should not be empty)
        each.foreach(a => animation.findAllMatchIn(read("anim/" + a + ".xml")).map(_.group(1)).toList match {
          case one :: Nil => read("anim/" + one + ".xml") should include("android:duration")
          case other => fail(a + " plays " + other)
        })
      }
    }
    "stand in an ordinary column where it closes up" in {
      NoticeViewRules.moving(WidgetMotion.Close(1, WidgetNode.Spacer)) shouldBe "notice_column"
    }
    "not be cut by what holds it" in {
      (moving ++ List("notice_close", "notice_column", "notice", "notice_pressed", "notice_effect")).foreach(name =>
        withClue(name)(read("layout/everyui_widget_" + name + ".xml") should include("android:clipChildren=\"false\"")))
    }
    "come from the other hand where the language is written from right to left" in {
      val from = "android:fromXDelta=\"(-?[0-9]+)%\"".r
      val sides = for (dir <- List("anim", "anim-ldrtl"); name <- List("from_start", "from_end"))
        yield from.findFirstMatchIn(read(dir + "/everyui_widget_" + name + ".xml")).map(_.group(1).toInt)
      sides shouldBe List(Some(-75), Some(75), Some(75), Some(-75))
      read("anim/everyui_widget_leave.xml") should include("android:toXDelta=\"130%\"")
      read("anim-ldrtl/everyui_widget_leave.xml") should include("android:toXDelta=\"-130%\"")
    }
    "be out of sight for good once it has gone" in {
      // brought back to its place while it plays alone, so never seen again as the shade is opened
      List("leave" -> "leave", "close" -> "fold").foreach { (layout, played) =>
        read("layout/everyui_widget_notice_" + layout + ".xml") should include("android:translationY=\"-10000px\"")
        read("anim/everyui_widget_" + played + ".xml") should include("android:fromYDelta=\"10000\" android:toYDelta=\"10000\"")
      }
    }
    "keep still where animations are off, or the app asks for less motion" in {
      NoticeViewRules.still(0.0f, less = false) shouldBe true
      NoticeViewRules.still(1.0f, less = true) shouldBe true
      NoticeViewRules.still(0.5f, less = false) shouldBe false
    }
  }

  "An effect" should {
    "be played by the layout sbt-everyui writes for it" in {
      NoticeViewRules.effect("confetti") shouldBe "everyui_widget_effect_confetti"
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
