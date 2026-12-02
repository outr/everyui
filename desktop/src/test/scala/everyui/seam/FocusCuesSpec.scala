package everyui.seam

import everyui.component.*
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.kit.TextScroll
import everyui.slider.SliderThumb
import everyui.split.SplitHandle
import everyui.theme.{FocusLook, Theme}
import everyui.{Color, FxSpec, ui}
import reactify.*

/** The focus cues Phase 1 left in the accent, now in the app's focus look (`Theme.focusLook`), done app-side with
  * NaboTV's look (a navy fill, a cyan ring 3 wide, white words on the navy): a text scroll's rail and a split's rule
  * in the ring's colour and width, a slider's halo in the fill, and the glyph of an icon button and the words of what
  * the keys light in the look's ink, so they read on the navy. EveryUI's own look draws each as before. */
class FocusCuesSpec extends FxSpec {
  private val navy = Color.fromHex("1a2a4f")
  private val cyan = Color.fromHex("00e5ff")
  private val white = Color.fromHex("ffffff")
  private val nabo = FocusLook(ring = Some(cyan), ringWidth = Some(3.0), fill = Some(navy), ink = Some(white))

  private def onScreen[T](look: FocusLook)(test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      Theme.focusLook @= look
      val c = new Container
      c.size.width @= 800.0
      c.size.height @= 600.0
      ui.children += c
      c
    }
    try test(box) finally fx {
      ui.children.clear()
      Focus.focused @= None
      Focus.visible @= false
      Theme.focusLook.reset()
    }
  }

  private def focusOn(c: Component): Unit = fx {
    Focus.visible @= true
    c.focus()
  }

  private def made(box: Container): (TextScroll, Container, SplitHandle, Container, SliderThumb, IconButton) = fx {
    val scroll = new TextScroll
    scroll.size.width @= 300.0
    scroll.size.height @= 100.0
    val split = new SplitHandle(vertical = false)
    split.size.width @= 8.0
    split.size.height @= 200.0
    val thumb = new SliderThumb(Theme.accent(), false, false, true, None, vertical = false)
    thumb.focusable @= true
    val button = new IconButton(MaterialIcon.Settings, "Settings")
    box.children ++= List(scroll, split, thumb, button)
    // the rail and the rule: the scroll's and the split's own containers, not the scroll's content
    val rail = scroll.children().collect { case c: Container if c.radius() == 1.5 => c }.head
    val rule = split.children().collect { case c: Container => c }.head
    (scroll, rail, split, rule, thumb, button)
  }

  "NaboTV's look (a navy fill, a cyan ring 3 wide, white ink)" should {
    "draw a text scroll's rail, a split's rule, a slider's halo and an icon button's glyph in it" in
      onScreen(nabo) { box =>
        val (scroll, rail, split, rule, thumb, button) = made(box)
        fx(rail.size.width()) shouldBe 3.0
        focusOn(scroll)
        fx(rail.backgroundColor()) shouldBe cyan
        focusOn(split)
        fx((rule.backgroundColor(), rule.size.width())) shouldBe ((cyan, 3.0))
        focusOn(thumb)
        fx(thumb.backgroundColor()) shouldBe navy
        focusOn(button)
        fx(button.icon.color()) shouldBe white
        // at rest, each its own
        focusOn(box)
        fx((rail.backgroundColor(), rule.size.width())) shouldBe ((Color.Clear, 1.0))
        fx(button.icon.color()) should not be white
        fx(thumb.backgroundColor()) shouldBe fx(Theme.accent().withAlpha(0.0))
      }
  }

  "EveryUI's own look" should {
    "draw them in the accent and the words' colour, as before" in onScreen(FocusLook()) { box =>
      val (scroll, rail, split, rule, thumb, button) = made(box)
      focusOn(scroll)
      fx(rail.backgroundColor()) shouldBe fx(Theme.accent())
      focusOn(split)
      fx((rule.backgroundColor(), rule.size.width())) shouldBe fx((Theme.accent(), 2.0))
      focusOn(thumb)
      fx(thumb.backgroundColor()) shouldBe fx(Theme.accent().withAlpha(0.16))
      focusOn(button)
      fx(button.icon.color()) shouldBe fx(Theme.text())
    }
  }
}
