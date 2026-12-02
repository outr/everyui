package everyui.seam

import everyui.component.*
import everyui.focus.Focus
import everyui.kit.{TabBar, TabClose, TabItem}
import everyui.theme.{Density, Theme}
import everyui.{FxSpec, ui}
import reactify.*

/** The token sweep over what landed after Phase 1D's (Seam Phase 2): a closable tab's close plate, the one size it
  * left reading the companions' raw values, follows the app's density with the tab it sits in, done app-side by a
  * television's density (`Density.tv`); its plate stayed 20 px and centred in a 44 px bar while the tab grew, so it sat
  * high and its target missed the glyph. At EveryUI's own density both are as before. */
class SweepPhase2Spec extends FxSpec {
  private def tabUnder[T](density: Density)(test: (TabItem, Component, Component) => T): T = {
    val (b, target, glyph) = fx {
      ui.children.clear()
      Theme.density @= density
      val bar = new TabBar(Var("a"), 800.0, showOnFocus = false)
      bar.add("a", "Alpha")
      val b = bar.add("b", "Beta", closable = true)
      bar.position.left @= 100.0
      bar.position.top @= 50.0
      ui.children += bar
      (b, b.closeTarget.get, b.closeButton.get)
    }
    try test(b, target, glyph) finally fx {
      ui.children.clear()
      Focus.focused @= None
      Theme.density.reset()
    }
  }

  "A closable tab's close plate" should {
    "follow a television's density with its tab, centred on the glyph and in the taller bar" in
      tabUnder(Density.tv) { (b, target, glyph) =>
        eventually(glyph.size.width() > 0.0) shouldBe true
        val plate = TabClose.plate * 1.3
        fx((target.size.width(), target.size.height())) shouldBe ((plate, plate))
        fx(b.size.height()) shouldBe TabBar.height * 1.3
        fx(target.absoluteTop + plate / 2.0) shouldBe fx(b.absoluteTop + b.size.height() / 2.0) +- 0.5
        fx(target.absoluteLeft + plate / 2.0) shouldBe fx(glyph.absoluteLeft + glyph.size.width() / 2.0) +- 0.5
        // its target round the glyph's middle, in the taller bar
        val (cx, cy) = fx((glyph.absoluteLeft + glyph.size.width() / 2.0, b.absoluteTop + b.size.height() / 2.0))
        fx(b.closeHolds(cx, cy + 11.5)) shouldBe true
      }
    "stay 20 px in a 44 px bar at EveryUI's own density" in tabUnder(Density()) { (b, target, _) =>
      fx((target.size.width(), target.position.top())) shouldBe ((TabClose.plate, (TabBar.height - TabClose.plate) / 2.0))
      fx(b.size.height()) shouldBe TabBar.height
    }
  }
}
