package everyui.qt

import everyui.component.{Activity, Component, Container, TextView}
import everyui.kit.TabGroups
import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What rests asks nothing of the layer: a tab not in front, and everything while the window is away, is told its words
  * and colours without a call into Qt (`eui_calls`, every call the program makes of the layer: a write, a read, a
  * size), and shows the latest of them as it is in front again. On both editions. */
class QtActivitySpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private class Panel extends Container {
    val words: TextView = new TextView {
      content @= "start"
      font.size @= 14.0
    }
    children += words
  }

  /** What `f` asked of the layer: its calls. */
  private def calls(f: => Unit): Long = {
    Abi.eui_test_pump(100.0)
    // (once what a spec before it left running asks nothing more of the layer: windows another closed, let go as the
    // loop comes round, called it within these pumps where the specs ran in another order; a tenth of a second with no
    // call, for three seconds at most)
    var quiet = 0
    while (quiet < 30 && { val at = Abi.eui_calls(); Abi.eui_test_pump(100.0); Abi.eui_calls() != at }) quiet += 1
    val before = Abi.eui_calls()
    f
    Abi.eui_test_pump(100.0)
    Abi.eui_calls() - before
  }

  private def told(p: Panel): Unit = {
    var i = 0
    while (i < 20) {
      p.words.content @= "told " + i
      p.backgroundColor @= everyui.Color.fromHex(if (i % 2 == 0) "#336699" else "#996633")
      p.words.color @= everyui.Color.fromHex(if (i % 2 == 0) "#ffffff" else "#eeeeee")
      i += 1
    }
  }

  "A tab not in front" should {
    "ask nothing of the layer as it is told, and show the latest of it in front" in {
      var panels = Map.empty[String, Panel]
      val g = new TabGroups[String](k => k, k => {
        val p = new Panel
        panels = panels + (k -> p)
        p
      }, k => k)
      g.size.width @= 600.0
      g.size.height @= 300.0
      everyui.ui.children += g
      try {
        g.open("a")
        g.open("b")
        g.open("a")
        val b = panels("b")
        Activity.isResting(b.words) shouldBe true
        calls(told(b)) shouldBe 0L
        // in front: told once, the latest
        calls(g.open("b")) should be > 0L
        b.words.node.getText() shouldBe "told 19"
        // and the one now behind asks nothing in its turn
        calls(told(panels("a"))) shouldBe 0L
      } finally {
        everyui.ui.children -= g
        g.dispose()
      }
    }
  }

  "The window away" should {
    "ask nothing of the layer for what it shows, and show the latest of it as it is back" in {
      val p = new Panel
      everyui.ui.children += p
      try {
        calls(told(p)) should be > 0L
        Platform.away()
        try {
          p.isActive() shouldBe false
          calls(told(p)) shouldBe 0L
        } finally Platform.resumed()
        p.isActive() shouldBe true
        p.words.node.getText() shouldBe "told 19"
      } finally {
        everyui.ui.children -= p
        p.dispose()
      }
    }
  }
}
