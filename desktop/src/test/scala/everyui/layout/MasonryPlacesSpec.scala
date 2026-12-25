package everyui.layout

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Where masonry puts cards, worked out from their heights alone: the shortest column each time, what is placed left
  * where it is as more come, and the cards in a stretch found as going through them all finds them. */
class MasonryPlacesSpec extends AnyWordSpec with Matchers {
  // heights that repeat only after a long run
  private def heights(n: Int): Vector[Double] = Vector.tabulate(n)(i => 40.0 + (i * 37 % 101) + (i * 13 % 29))

  private def places(columns: Int, tall: Vector[Double]): MasonryPlaces = MasonryPlaces.empty(columns, 10.0).added(tall)

  private def at(p: MasonryPlaces): Vector[(Int, Double)] = Vector.tabulate(p.count)(i => (p.columnOf(i), p.topOf(i)))

  "Masonry's places" should {
    "put each card in the shortest column, the first of those within half a point" in {
      at(places(2, Vector(100.0, 50.0, 30.0, 80.0))) shouldBe Vector((0, 0.0), (1, 0.0), (1, 60.0), (1, 100.0))
      // the second column is shorter by less than half a point, then by more
      places(2, Vector(100.0, 99.6, 20.0)).columnOf(2) shouldBe 0
      places(2, Vector(100.0, 99.4, 20.0)).columnOf(2) shouldBe 1
    }
    "be as long as the longest column, without the gap after it" in {
      places(3, Vector.empty).length shouldBe 0.0
      places(3, Vector(70.0)).length shouldBe 70.0
      places(2, Vector(100.0, 50.0, 30.0, 80.0)).length shouldBe 180.0
    }
    "leave what is placed where it is as more are added, and place those as though all came at once" in {
      val all = heights(500)
      val first = places(4, all.take(180))
      val more = first.added(all.drop(180))
      at(more).take(180) shouldBe at(first)
      at(more) shouldBe at(places(4, all))
      more.length shouldBe places(4, all).length
      first.count shouldBe 180
      (first.added(Vector.empty) eq first) shouldBe true
    }
    "find the cards in a stretch, wherever it is" in {
      val p = places(5, heights(5000))
      val stretches = (0 to 40).map(i => p.length * i / 40.0 - 300.0).map(from => (from, from + 600.0)) ++
        Vector((-500.0, -1.0), (p.length + 1.0, p.length + 500.0), (0.0, p.length))
      stretches.foreach { case (from, to) =>
        val through = (0 until p.count).filter(i => p.topOf(i) + p.heightOf(i) >= from && p.topOf(i) <= to)
        p.within(from, to).sorted shouldBe through.toVector
      }
    }
    "name the card above and below in the same column" in {
      val p = places(3, heights(200))
      (0 until 200).foreach { i =>
        val column = (0 until 200).filter(j => p.columnOf(j) == p.columnOf(i))
        p.above(i) shouldBe column.filter(_ < i).lastOption.getOrElse(-1)
        p.below(i) shouldBe column.find(_ > i).getOrElse(-1)
      }
    }
    "keep a view by the first card starting in it, else by the one reaching into it" in {
      val p = places(2, Vector(100.0, 50.0, 30.0, 80.0, 900.0))
      p.leading(20.0, 300.0) shouldBe 2
      p.leading(400.0, 500.0) shouldBe 4
      p.leading(5000.0, 5600.0) shouldBe -1
    }
  }
}
