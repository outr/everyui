package everyui.kit

import everyui.component.Modal
import everyui.component.types.Semantics
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import javafx.scene.AccessibleAttribute
import reactify.*

/** A tab says whether it is the one shown (0.1.105, Voidcraft's ask: a screen reader never heard which tab was in front):
  * every tab of a `TabBar` and of each group of a `TabGroups` is `selected`, true or false, following `current` as it
  * changes, which JavaFX answers as the node's `SELECTED` (the web's aria-selected); a tab given its own semantics by
  * the app keeps them. */
class TabSelectedSpec extends FxSpec {
  private def clean(): Unit = fx {
    while (Modal.showing) Modal.close()
    ui.children.clear()
    Focus.focused @= None
  }

  private def said(t: TabItem): Option[Boolean] = fx(t.semantics().selected)
  private def answered(t: TabItem): AnyRef = fx(t.node.fx.queryAccessibleAttribute(AccessibleAttribute.SELECTED))

  "A tab bar's tabs" should {
    "say which is shown, true and false alike, as the shown one changes" in {
      val current = Var("a")
      val bar = fx {
        val b = new TabBar(current, 600.0, showOnFocus = false)
        List("a", "b", "c").foreach(k => b.add(k, "Tab " + k))
        ui.children += b
        b
      }
      try {
        val a = fx(bar("a").get)
        val b = fx(bar("b").get)
        val c = fx(bar("c").get)
        fx(a.semantics().role) shouldBe "tab"
        List(a, b, c).map(said) shouldBe List(Some(true), Some(false), Some(false))
        List(a, b, c).map(answered) shouldBe List(java.lang.Boolean.TRUE, java.lang.Boolean.FALSE, java.lang.Boolean.FALSE)
        fx(current @= "c")
        List(a, b, c).map(said) shouldBe List(Some(false), Some(false), Some(true))
        List(a, b, c).map(answered) shouldBe List(java.lang.Boolean.FALSE, java.lang.Boolean.FALSE, java.lang.Boolean.TRUE)
        val d = fx(bar.add("d", "Tab d"))
        said(d) shouldBe Some(false)
        fx(current @= "d")
        List(a, b, c, d).map(said) shouldBe List(Some(false), Some(false), Some(false), Some(true))
      } finally clean()
    }

    "keep the semantics an app gives a tab of its own" in {
      val current = Var("a")
      val bar = fx {
        val b = new TabBar(current, 600.0, showOnFocus = false)
        List("a", "b").foreach(k => b.add(k, "Tab " + k))
        ui.children += b
        b
      }
      try {
        val own = Semantics("tab", label = "Settings, 3 unsaved")
        val b = fx(bar("b").get)
        fx(b.semantics @= own)
        fx(current @= "b")
        fx(b.semantics()) shouldBe own
        fx(current @= "a")
        fx(b.semantics()) shouldBe own
        said(fx(bar("a").get)) shouldBe Some(true)
      } finally clean()
    }
  }

  "Each group of tab groups" should {
    "have one tab selected, the one it shows, as it changes" in {
      val g = fx {
        val groups = new TabGroups[String](k => k, _ => new everyui.component.Container, k => k)
        disposedAfter(groups)
        groups.size.width @= 1200.0
        groups.size.height @= 700.0
        ui.children += groups
        List("a", "b", "c").foreach(k => groups.open(k))
        groups.openRight(groups.groups().head, "c")
        groups
      }
      try {
        // every tab of every group says selected, true for the one its group shows and false for the rest
        def check(): Unit = fx(g.groups()).foreach { group =>
          val shown = fx(group.selected())
          shown should not be empty
          fx(group.keys().toList).foreach { k =>
            said(fx(group.bar(k).get)) shouldBe Some(shown.contains(k))
          }
        }
        fx(g.groups().size) shouldBe 2
        check()
        val first = fx(g.groups().head)
        val others = fx(first.keys().toList).filterNot(k => fx(first.selected()).contains(k))
        others should not be empty
        fx(first.select(others.head))
        fx(first.selected()) shouldBe Some(others.head)
        check()
      } finally clean()
    }
  }
}
