package everyui.list

import everyui.component.Container
import everyui.focus.Focus
import everyui.render.Platform
import everyui.{FxSpec, ui}
import reactify.*

/** A list of rows as tall as each draws, scrolled up as a conversation is: a row above that draws taller than it was
  * guessed, or grows as its picture comes, leaves what is under it where it is, where at rest a row in view keeps its top
  * and grows downward; and the rows beyond the view that a page put in above wants are made one a frame, where they were
  * made in one, while those in view are made at once. The clock that says whether it is being scrolled stands still, so
  * no slow turn of the test ends the scroll. */
class ScrollingUpSpec extends FxSpec {
  // each row's frame: which frame it was handed its item in, those handed with no frame between them the same one
  private class Row(handed: String => Unit, grown: Var[Map[String, Double]]) extends ListRow[String] {
    size.height := item().map(k => grown().getOrElse(k, 40.0)).getOrElse(40.0)
    item.attach(i => i.foreach(handed))
  }

  private def onList[T](test: (VirtualList[String], Var[Vector[String]], Var[Map[String, Double]], () => Map[Int, Vector[String]]) => T): T = {
    val grown = Var(Map.empty[String, Double])
    val items = Var((0 until 60).toVector.map(i => "n" + i))
    var frame = 0
    var by = Map.empty[Int, Vector[String]]
    var on = true
    val list = fx {
      VirtualList.ticks = () => 1000.0
      ui.children.clear()
      val list = new VirtualList[String](items, (k: String) => k, (k: String) => k, 40.0, measuredRows = true)(() =>
        new Row(k => by = by.updated(frame, by.getOrElse(frame, Vector.empty) :+ k), grown))
      list.size.width @= 300.0
      list.size.height @= 200.0
      ui.children += list
      def count(): Unit = if (on) {
        frame += 1
        Platform.nextFrame(() => count())
      }
      count()
      list
    }
    try test(list, items, grown, () => by)
    finally fx {
      on = false
      VirtualList.ticks = () => Platform.ticks()
      ui.children.clear()
      list.dispose()
      Focus.focused @= None
    }
  }

  // where a row is drawn in the view
  private def at(list: VirtualList[String], key: String): Double = fx(list.rowAt(list.indexOf(key)).get.position.top())

  "A list scrolled up" should {
    "leave what is read where it is as a row above it in the view grows" in onList { (list, _, grown, _) =>
      fx {
        list.scrollTop(1000.0)
        list.scrollBy(-10.0)
      }
      // 24 to 29 in view, 24 at its top cut by 30
      at(list, "n27") shouldBe 90.0 +- 0.01
      fx(grown @= Map("n25" -> 140.0))
      eventually(list.heightAt(25) == 140.0) shouldBe true
      eventually(math.abs(list.rowAt(27).get.position.top() - 90.0) < 0.01) shouldBe true
      eventually(math.abs(list.offset() - 1090.0) < 0.01) shouldBe true
    }
    "keep a row's top where it is as it grows at rest, and scrolled down" in onList { (list, _, grown, _) =>
      fx(list.scrollTop(990.0))
      fx(grown @= Map("n25" -> 140.0))
      eventually(math.abs(list.rowAt(27).get.position.top() - 190.0) < 0.01) shouldBe true
      fx(list.offset()) shouldBe 990.0 +- 0.01
      fx(list.scrollBy(10.0))
      fx(grown @= Map("n25" -> 180.0))
      eventually(math.abs(list.rowAt(26).get.position.top() - 180.0) < 0.01) shouldBe true
      fx(list.offset()) shouldBe 1000.0 +- 0.01
    }
    "make the rows beyond the view one a frame as a page comes in above, and every one of them" in onList {
      (list, items, _, handed) =>
        // up at the first row, the wheel still turning
        fx {
          list.scrollTop(100.0)
          list.scrollBy(-60.0)
        }
        eventually(list.rowAt(0).nonEmpty) shouldBe true
        fx(items @= (0 until 30).toVector.map(i => "e" + i) ++ items())
        eventually((list.indexAt(list.offset()) - list.overscan() to list.indexAt(list.offset())).forall(i =>
          list.rowAt(i).nonEmpty)) shouldBe true
        val early = fx(handed()).values.map(_.filter(_.startsWith("e"))).filter(_.nonEmpty).toVector
        // (the first in view was n1, n0 above it: three of the page's beyond it, nearest first)
        early.flatten.toSet shouldBe Set("e27", "e28", "e29")
        early.map(_.size).max shouldBe 1
    }
    "make them one a frame at rest too" in onList { (list, items, _, handed) =>
      fx(list.scrollTop(40.0))
      eventually(list.rowAt(0).nonEmpty) shouldBe true
      fx(items @= (0 until 30).toVector.map(i => "e" + i) ++ items())
      eventually((list.indexAt(list.offset()) - list.overscan() to list.indexAt(list.offset())).forall(i =>
        list.rowAt(i).nonEmpty)) shouldBe true
      val early = fx(handed()).values.map(_.filter(_.startsWith("e"))).filter(_.nonEmpty).toVector
      early.flatten.toSet shouldBe Set("e27", "e28", "e29")
      early.map(_.size).max shouldBe 1
    }
    "make every row in view at once, however fast it is scrolled" in onList { (list, _, _, _) =>
      fx {
        list.scrollTop(2000.0)
        (1 to 10).foreach(_ => list.scrollBy(-90.0))
        (list.indexAt(list.offset()) to list.indexAt(list.offset() + 199.0)).forall(i =>
          list.rowAt(i).exists(_.item().contains("n" + i))) shouldBe true
      }
    }
  }
}
