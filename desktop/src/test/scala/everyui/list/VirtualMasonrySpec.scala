package everyui.list

import everyui.component.{Component, Container, ScrollContainer}
import everyui.event.Pointer
import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.layout.{LayoutPass, MasonryLayout, MasonryPlaces}
import everyui.perf.Quality
import everyui.{FxSpec, ui}
import reactify.*

/** Thousands of cards of known heights in masonry columns, made only near the view: placed as a MasonryLayout places
  * them, kept where they are as more are appended, the view kept by its first card as the width changes, and the focus
  * moved down a column and along the order into cards not made yet. */
class VirtualMasonrySpec extends FxSpec {
  override protected def keyed: Boolean = true

  override def afterAll(): Unit = {
    fx {
      ui.children.clear()
      Focus.focused @= None
    }
    super.afterAll()
  }

  private def tall(i: Int, width: Double): Double = width * Vector(0.6, 1.0, 1.4, 0.8, 1.7, 1.1, 0.5)(i * 5 % 7)

  private def cell(i: Int): Component = {
    val c = new Container
    c.focusable @= true
    c.semantics @= everyui.component.types.Semantics(label = "cell " + i.toString)
    c
  }

  /** A page 600 tall holding a grid 520 wide of `n` cards at least 100 wide, 16 apart: four columns of 118. */
  private def grid(n: Int): (ScrollContainer, VirtualMasonry[Int]) = fx {
    ui.children.clear()
    Quality.forget()
    val s = new ScrollContainer
    s.size.width @= 520.0
    s.size.height @= 600.0
    val g = new VirtualMasonry(Var(Vector.tabulate(n)(i => i)), (i: Int) => i.toString, GridColumns.adaptive(100.0),
      16.0)(tall)(cell)
    g.size.width @= 520.0
    s.content.children += g
    ui.children += s
    LayoutPass.settle()
    (s, g)
  }

  private def places(n: Int): MasonryPlaces =
    MasonryPlaces.empty(4, 16.0).added(Vector.tabulate(n)(i => tall(i, 118.0)))

  private def press(key: String): Unit = fx {
    Pointer.usedAt = -1.0e9
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private def settled(): Unit = {
    fx(LayoutPass.settle())
    fx(LayoutPass.settle())
  }

  private def focusedLabel: Option[String] = fx(Focus.focused().map(_.semantics().label))

  "A VirtualMasonry" should {
    "make few cards of thousands, and be as long as them all" in {
      val (s, g) = grid(5000)
      settled()
      fx(g.columnCount) shouldBe 4
      fx(g.cellWidth) shouldBe 118.0
      fx(g.madeCount) should be >= 12
      fx(g.madeCount) should be <= 60
      fx(g.size.height()) shouldBe places(5000).length +- 0.01
      fx(g.releaseBeyond @= 1.0)
      fx(g.scrollTo(2500))
      settled()
      fx(s.offset()) shouldBe fx(g.top(2500)) +- 0.5
      fx(g.cellAt(2500).nonEmpty) shouldBe true
      fx(g.cellAt(0)) shouldBe None
      fx(g.madeCount) should be <= 90
    }
    "place its cards where a MasonryLayout does" in {
      val (_, g) = grid(60)
      settled()
      val board = fx {
        val b = new Container
        b.size.width @= 520.0
        b.layout @= Some(MasonryLayout(minColumnWidth = 100.0, gap = 16.0))
        b.children ++= Vector.tabulate(60) { i =>
          val c = new Container
          c.size.height @= tall(i, 118.0)
          c
        }
        ui.children += b
        LayoutPass.settle()
        b
      }
      fx {
        (0 until 60).foreach(i => g.top(i) shouldBe board.children()(i).position.top() +- 0.01)
        val made = (0 until 60).filter(i => g.cellAt(i).nonEmpty)
        made.size should be >= 12
        made.foreach { i =>
          val (c, b) = (g.cellAt(i).get, board.children()(i))
          c.position.left() shouldBe b.position.left() +- 0.01
          c.position.top() shouldBe b.position.top() +- 0.01
          c.size.width() shouldBe b.size.width() +- 0.01
          c.size.height() shouldBe b.size.height() +- 0.01
        }
        g.size.height() shouldBe board.size.height() +- 0.5
      }
    }
    "leave the cards it has where they are as more are appended" in {
      val (_, g) = grid(30)
      settled()
      val first = fx(g.cellAt(0).get)
      val tops = fx((0 until 30).map(g.top))
      fx(g.cells @= g.cells() ++ Vector.tabulate(30)(i => 30 + i))
      settled()
      fx((0 until 30).map(g.top)) shouldBe tops
      fx(g.cellAt(0).exists(_ eq first)) shouldBe true
      fx(g.count) shouldBe 60
    }
    "keep the first card in view where it is as the width changes, the cards made kept" in {
      val (s, g) = grid(1000)
      settled()
      fx(s.scrollTo(6000.0))
      settled()
      val lead = fx((0 until 1000).filter(i => g.top(i) >= s.offset()).minBy(g.top))
      val card = fx(g.cellAt(lead).get)
      def onScreen(): Double = fx(g.top(lead) - s.offset())
      val was = onScreen()
      // two columns, so about twice as long
      fx(g.size.width @= 250.0)
      settled()
      fx(g.columnCount) shouldBe 2
      onScreen() shouldBe was +- 1.0
      fx(g.cellAt(lead).exists(_ eq card)) shouldBe true
      fx(card.size.width()) shouldBe 117.0
      fx(card.notHidden) shouldBe true
    }
    "leave its cards' `visible` to the app, out of sight and in it" in {
      val (s, g) = grid(1000)
      settled()
      val shown = Var(false)
      val (first, second) = fx((g.cellAt(0).get, g.cellAt(1).get))
      val tall = fx(g.size.height())
      fx(first.visible @= false)
      fx(second.visible := shown())
      fx(s.scrollTo(6000.0))
      settled()
      fx(shown @= true)
      fx(second.notHidden) shouldBe false
      fx(g.size.height()) shouldBe tall
      fx(s.scrollTo(0.0))
      settled()
      fx(first.notHidden) shouldBe false
      fx(first.node.fx.isVisible) shouldBe false
      fx(second.notHidden) shouldBe true
      fx(second.node.fx.isVisible) shouldBe true
      fx(shown @= false)
      fx(second.notHidden) shouldBe false
      fx(first.visible @= true)
      fx(first.node.fx.isVisible) shouldBe true
    }
    "move the focus down and up a column, into cards not made yet" in {
      val (_, g) = grid(400)
      fx(g.releaseBeyond @= 1.0)
      val p = places(400)
      fx(g.makeCell(1).get.focus())
      var at = 1
      (1 to 40).foreach { _ =>
        at = p.below(at)
        press("ArrowDown")
        settled()
        focusedLabel shouldBe Some("cell " + at.toString)
      }
      fx(g.cellAt(1)) shouldBe None
      (1 to 5).foreach { _ =>
        at = p.above(at)
        press("ArrowUp")
        settled()
        focusedLabel shouldBe Some("cell " + at.toString)
      }
    }
    "move the focus along the order, and stay at either end" in {
      val (_, g) = grid(120)
      fx(g.makeCell(0).get.focus())
      press("ArrowLeft")
      focusedLabel shouldBe Some("cell 0")
      (1 to 119).foreach { i =>
        press("ArrowRight")
        settled()
        focusedLabel shouldBe Some("cell " + i.toString)
      }
      press("ArrowRight")
      settled()
      focusedLabel shouldBe Some("cell 119")
    }
    "start at the right in a right-to-left language, Left going on" in {
      val (_, g) = grid(40)
      try {
        fx(Direction.set(true))
        settled()
        fx(g.cellAt(0).get.position.left()) shouldBe 402.0 +- 0.01
        fx(g.makeCell(0).get.focus())
        press("ArrowLeft")
        settled()
        focusedLabel shouldBe Some("cell 1")
      }
      finally fx(Direction.set(false))
    }
    "tell of the end once for each count, as the cards made reach it" in {
      val (s, g) = grid(200)
      var told = Vector.empty[Int]
      fx(g.nearEnd.attach(n => told = told :+ n))
      settled()
      told shouldBe Vector.empty
      fx(s.scrollTo(1.0e6))
      settled()
      told shouldBe Vector(200)
      fx(g.cells @= g.cells() ++ Vector.tabulate(200)(i => 200 + i))
      settled()
      told shouldBe Vector(200)
      fx(s.scrollTo(1.0e6))
      settled()
      told shouldBe Vector(200, 400)
    }
    "place the cards anew where their heights are asked again" in {
      var more = 0.0
      val g = fx {
        ui.children.clear()
        val g = new VirtualMasonry(Var(Vector.tabulate(8)(i => i)), (i: Int) => i.toString, GridColumns.fixed(2), 10.0)(
          (_: Int, _: Double) => 50.0 + more)(cell)
        g.size.width @= 210.0
        ui.children += g
        LayoutPass.settle()
        g
      }
      settled()
      fx(g.top(2)) shouldBe 60.0
      more = 20.0
      fx(g.refresh())
      settled()
      fx(g.top(2)) shouldBe 80.0
      fx(g.cellAt(2).get.position.top()) shouldBe 80.0
      fx(g.cellAt(2).get.size.height()) shouldBe 70.0
    }
  }
}
