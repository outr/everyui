package everyui.list

import everyui.component.{Activity, Container, RestCause}
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.layout.LayoutPass
import everyui.{FxSpec, ui}
import reactify.*

/** A list's rows kept in step with their places while the pointer moves over them and the rows change under it: items
  * replaced, put in and taken out, the list scrolled and its items moved on (reindexed in place), with moves handled
  * before, during and after each change, moves queued before a change and handled after it, changes made inside a
  * move's own handler, and changes whose placing waits (a `LayoutPass.batch`, a list at rest that wakes, a hidden list
  * shown again). A move over rows the list shuffled puts them in the order they read (`inReadingOrder`), which indexed
  * past its rows (Voidcraft's Qt app, 0.1.79): rows read while the list's own children were changing placed the list
  * then, and a row made, put away and taken again in that time joined its children twice. Each step leaves every row
  * in the list once, every row placed among them, and the rows shown in the order they read. */
class ReadingOrderRaceSpec extends FxSpec {
  private val pitch = 28.0

  private def keys(from: Int, n: Int): Vector[String] = (from until from + n).map(i => "item " + i).toVector

  // a list 280 high in the window, the pointer's shading on, and `f` given it and its items
  private def withList(n: Int)(f: (VirtualList[String], Var[Vector[String]]) => Unit): Unit = {
    val items = Var(keys(0, n))
    val list = fx(VirtualList.text[String](items, s => s, s => s))
    fx {
      ui.children.clear()
      ui.children += list
      list.hoverShades @= true
      list.size.height @= 280.0
    }
    try f(list, items)
    finally fx {
      ui.children.clear()
      list.dispose()
      Focus.focused @= None
    }
  }

  // a move to `down` pixels into the list's box, on the drawing thread
  private def move(list: VirtualList[String], down: Double): Unit =
    list.event.pointer.move @= PointerEvent(PointerKind.Move, list.absoluteLeft + 20.0, list.absoluteTop + down)

  // moves down the list's box and back, the rows under the pointer one after another
  private def sweep(list: VirtualList[String]): Unit = {
    var y = 2.0
    while (y < 278.0) {
      move(list, y)
      y += 9.0
    }
    while (y > 2.0) {
      y -= 13.0
      move(list, math.max(2.0, y))
    }
  }

  // what is wrong with the rows now, if anything: a row twice among the list's children, rows made that are not among
  // them, a row placed that is not among them, a row showing another place's item, the rows shown out of the order
  // they read once put in it
  private def wrong(list: VirtualList[String]): List[String] = fx {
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
      fx(list.rowAt(0))
      val marker = fx(new Container)
      // the rows read, and the list scrolled and grown, while the list places a child of its own
      fx(marker.parent.attach(p => if (p.nonEmpty) {
        list.size.height @= 600.0
        list.rowAt(0)
        move(list, 40.0)
        list.scrollTop(pitch * 200)
        list.rowAt(200)
        move(list, 80.0)
        list.scrollTop(pitch * 400)
        list.rowAt(400)
      }))
      fx(list.children += marker)
      fx(sweep(list))
      wrong(list) shouldBe Nil
      fx(list.size.height @= 280.0)
      fx(list.scrollTop(pitch * 37))
      fx(sweep(list))
      wrong(list) shouldBe Nil
    }
    "stay in step as items are replaced, put in, taken out, scrolled and moved on between moves" in withList(300) { (list, items) =>
      val random = new scala.util.Random(7)
      var next = 300
      (1 to 120).foreach { step =>
        fx {
          random.nextInt(6) match {
            case 0 =>
              items @= keys(next, 50 + random.nextInt(250))
              next += 1000
            case 1 =>
              // put in before the rows (a chat's earlier page): moved on in place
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
          move(list, 5.0 + random.nextDouble() * 270.0)
        }
        if (step % 10 == 0) withClue(s"step $step: ")(wrong(list) shouldBe Nil)
      }
      wrong(list) shouldBe Nil
    }
    "stay in step with moves queued before a change and handled after it" in withList(400) { (list, items) =>
      val failed = new java.util.concurrent.ConcurrentLinkedQueue[Throwable]
      (1 to 30).foreach { round =>
        fx {
          (1 to 5).foreach { k =>
            javafx.application.Platform.runLater(() =>
              try move(list, k * 50.0) catch { case t: Throwable => failed.add(t) })
          }
          list.scrollTop(pitch * ((round * 37) % 300))
          if (round % 3 == 0) items @= keys(round * 1000, 100 + round * 5)
          if (round % 4 == 0) items @= keys(round * 1000 + 500, 20) ++ items()
        }
        fx(())
      }
      failed.size shouldBe 0
      wrong(list) shouldBe Nil
    }
    "stay in step with changes made inside a move's own handler" in withList(400) { (list, items) =>
      var moves = 0
      var next = 400
      fx(list.event.pointer.move.attach { _ =>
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
      })
      (1 to 8).foreach(_ => fx(sweep(list)))
      wrong(list) shouldBe Nil
    }
    "stay in step when the rows are placed as a batch closes" in withList(400) { (list, items) =>
      (1 to 20).foreach { round =>
        fx(LayoutPass.batch {
          list.scrollTop(pitch * ((round * 41) % 300))
          move(list, 60.0)
          items @= keys(round * 1000, 10) ++ items()
          move(list, 120.0)
          list.rowAt(list.indexAt(list.offset()))
          // (taller, the place owed makes rows as a move reads them)
          list.size.height @= (if (round % 2 == 0) 560.0 else 280.0)
          items @= items().drop(15)
          sweep(list)
        })
        fx(sweep(list))
      }
      wrong(list) shouldBe Nil
    }
    "stay in step when a list at rest wakes, and when a hidden list shows again" in withList(400) { (list, items) =>
      (1 to 10).foreach { round =>
        fx {
          Activity.hide(list, RestCause.Tab, true)
          list.scrollTop(pitch * ((round * 53) % 300))
          items @= keys(round * 1000, 30) ++ items()
          sweep(list)
          Activity.hide(list, RestCause.Tab, false)
          sweep(list)
        }
        fx {
          list.visible @= false
          items @= items().drop(20)
          list.scrollTop(pitch * ((round * 29) % 300))
          sweep(list)
          list.visible @= true
          sweep(list)
        }
        fx(sweep(list))
      }
      wrong(list) shouldBe Nil
    }
  }
}
