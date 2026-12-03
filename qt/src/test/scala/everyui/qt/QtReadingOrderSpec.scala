package everyui.qt

import everyui.component.{Activity, Container, RestCause}
import everyui.event.{PointerEvent, PointerKind}
import everyui.layout.LayoutPass
import everyui.list.{ListRow, VirtualList}
import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** On Qt (both editions), a list's rows kept in step with their places while the pointer moves over them and the rows
  * change under it, as ReadingOrderRaceSpec checks on JavaFX: Voidcraft's Qt app (0.1.79) had a move index past its rows
  * (`VirtualList.inReadingOrder`) where rows read while the list's own children were changing joined its children
  * twice. The moves are handed to the layer's input as Qt hands it one (`eui_test_mouse`), between and around items
  * replaced, put in and taken out, scrolls, items moved on, changes made in a move's handler, and places that wait (a
  * batch, a list at rest, a hidden list). No error is logged, and each step leaves every row among the list's children
  * once, every row placed among them, and the rows shown in the order they read. */
class QtReadingOrderSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val pitch = 28.0
  private val errors = scala.collection.mutable.ArrayBuffer.empty[String]

  private def keys(from: Int, n: Int): Vector[String] = (from until from + n).map(i => "item " + i).toVector

  // a list 280 high at the window's top left, the pointer's shading on, given `f` with its items; errors logged heard
  private def withList(n: Int)(f: (VirtualList[String], Var[Vector[String]]) => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val items = Var(keys(0, n))
    val list = VirtualList.text[String](items, s => s, s => s)
    list.size.width @= 400.0
    list.size.height @= 280.0
    list.hoverShades @= true
    everyui.ui.children += list
    Abi.eui_test_pump(100.0)
    val was = Platform.heard
    errors.clear()
    Platform.heard = line => {
      if (line.contains("ERROR")) errors += line
      was(line)
    }
    try {
      f(list, items)
      Abi.eui_test_pump(60.0)
      errors.toList shouldBe Nil
    } finally {
      Platform.heard = was
      everyui.ui.children -= list
      list.dispose()
      Abi.eui_test_pump(30.0)
    }
  }

  // the pointer moved to `down` pixels into the list's box, through the layer's input as Qt hands it a move
  private def hover(list: VirtualList[String], down: Double): Unit =
    Abi.eui_test_mouse(2, list.absoluteLeft + 20.0, list.absoluteTop + down, 0)

  // a move heard by the list itself, from inside what is under way
  private def move(list: VirtualList[String], down: Double): Unit =
    list.event.pointer.move @= PointerEvent(PointerKind.Move, list.absoluteLeft + 20.0, list.absoluteTop + down)

  // the pointer down the list's box and back
  private def sweep(list: VirtualList[String]): Unit = {
    var y = 2.0
    while (y < 278.0) {
      hover(list, y)
      y += 11.0
    }
    while (y > 2.0) {
      y -= 17.0
      hover(list, math.max(2.0, y))
    }
    Abi.eui_test_pump(16.0)
  }

  // what is wrong with the rows now (as ReadingOrderRaceSpec reads them)
  private def wrong(list: VirtualList[String]): List[String] = {
    val rows = list.rows
    val made = list.rowsMade
    val twice = rows.size - rows.foldLeft(List.empty[ListRow[String]])((seen, r) => if (seen.exists(_ eq r)) seen else r :: seen).size
    val placedOut = (0 until list.count).flatMap(i => list.rowAt(i).map(i -> _)).filterNot(p => rows.exists(_ eq p._2))
    val misplaced = (0 until list.count).flatMap(i => list.rowAt(i).filter(_.item().nonEmpty).map(i -> _))
      .filterNot(p => p._2.item() == list.itemAt(p._1))
    list.inReadingOrder()
    val shown = list.rows.filter(r => r.visible() && r.item().nonEmpty).map(r => list.indexOf(r.item().get))
    List(
      if (twice > 0) Some(s"$twice row(s) held twice among ${rows.size}") else None,
      if (made != rows.size) Some(s"$made rows made, ${rows.size} among the children") else None,
      if (placedOut.nonEmpty) Some(s"rows placed at ${placedOut.map(_._1).mkString(",")} not among the children") else None,
      if (misplaced.nonEmpty) Some(s"rows showing another place's item at ${misplaced.map(_._1).mkString(",")}") else None,
      if (shown != shown.sorted) Some(s"rows shown out of reading order: ${shown.mkString(",")}") else None
    ).flatten
  }

  "A list's rows under a moving pointer" should {
    "stay in step when rows are read while the list's own children change" in withList(500) { (list, _) =>
      list.rowAt(0)
      val marker = new Container
      marker.parent.attach(p => if (p.nonEmpty) {
        list.size.height @= 600.0
        list.rowAt(0)
        move(list, 40.0)
        list.scrollTop(pitch * 200)
        list.rowAt(200)
        move(list, 80.0)
        list.scrollTop(pitch * 400)
        list.rowAt(400)
      })
      list.children += marker
      sweep(list)
      wrong(list) shouldBe Nil
      list.size.height @= 280.0
      list.scrollTop(pitch * 37)
      sweep(list)
      wrong(list) shouldBe Nil
    }
    "stay in step as items are replaced, put in, taken out, scrolled and moved on between moves" in withList(300) { (list, items) =>
      val random = new scala.util.Random(7)
      var next = 300
      (1 to 120).foreach { step =>
        random.nextInt(6) match {
          case 0 =>
            items @= keys(next, 50 + random.nextInt(250))
            next += 1000
          case 1 =>
            items @= keys(next, 1 + random.nextInt(40)) ++ items()
            next += 1000
          case 2 =>
            val at = random.nextInt(math.max(1, items().size))
            items @= items().patch(at, Nil, 1 + random.nextInt(30))
          case 3 => list.scrollTop(random.nextDouble() * math.max(0.0, list.total - 280.0))
          case 4 => list.scrollBy(pitch * (random.nextInt(21) - 10))
          case _ =>
            val at = random.nextInt(math.max(1, items().size))
            items @= items().patch(at, keys(next, 1 + random.nextInt(5)), 0)
            next += 1000
        }
        hover(list, 5.0 + random.nextDouble() * 270.0)
        if (step % 10 == 0) {
          Abi.eui_test_pump(16.0)
          withClue(s"step $step: ")(wrong(list) shouldBe Nil)
        }
      }
      wrong(list) shouldBe Nil
    }
    "stay in step with moves made before a change and heard after it" in withList(400) { (list, items) =>
      (1 to 30).foreach { round =>
        (1 to 5).foreach(k => Platform.afterTurn(() => hover(list, k * 50.0)))
        (1 to 5).foreach(k => hover(list, k * 45.0))
        list.scrollTop(pitch * ((round * 37) % 300))
        if (round % 3 == 0) items @= keys(round * 1000, 100 + round * 5)
        if (round % 4 == 0) items @= keys(round * 1000 + 500, 20) ++ items()
        Abi.eui_test_pump(16.0)
      }
      wrong(list) shouldBe Nil
    }
    "stay in step with changes made inside a move's own handler" in withList(400) { (list, items) =>
      var moves = 0
      var next = 400
      list.event.pointer.move.attach { _ =>
        moves += 1
        moves % 4 match {
          case 0 => list.scrollTop(pitch * ((moves * 17) % 300))
          case 1 =>
            items @= keys(next, 5) ++ items()
            next += 1000
          case 2 =>
            items @= items().drop(3)
            list.rowAt(list.indexAt(list.offset()))
          case _ =>
            items @= keys(next, 200 + moves % 50)
            next += 1000
        }
      }
      (1 to 8).foreach(_ => sweep(list))
      moves should be > 0
      wrong(list) shouldBe Nil
    }
    "stay in step when the rows are placed as a batch closes" in withList(400) { (list, items) =>
      (1 to 20).foreach { round =>
        LayoutPass.batch {
          list.scrollTop(pitch * ((round * 41) % 300))
          move(list, 60.0)
          items @= keys(round * 1000, 10) ++ items()
          move(list, 120.0)
          list.rowAt(list.indexAt(list.offset()))
          list.size.height @= (if (round % 2 == 0) 560.0 else 280.0)
          items @= items().drop(15)
          var y = 2.0
          while (y < 278.0) {
            move(list, y)
            y += 13.0
          }
        }
        sweep(list)
      }
      wrong(list) shouldBe Nil
    }
    "stay in step when a list at rest wakes, and when a hidden list shows again" in withList(400) { (list, items) =>
      (1 to 10).foreach { round =>
        Activity.hide(list, RestCause.Tab, true)
        list.scrollTop(pitch * ((round * 53) % 300))
        items @= keys(round * 1000, 30) ++ items()
        sweep(list)
        Activity.hide(list, RestCause.Tab, false)
        sweep(list)
        list.visible @= false
        items @= items().drop(20)
        list.scrollTop(pitch * ((round * 29) % 300))
        sweep(list)
        list.visible @= true
        sweep(list)
      }
      wrong(list) shouldBe Nil
    }
  }
}
