package everyui.map

import everyui.image.PictureLoad
import everyui.render.Platform
import org.scalatest.BeforeAndAfterEach

/** A map's tiles that fail: told to the app, asked for again after longer and longer waits while they are wanted, and
  * not once the view has left them or the server is sure. The loader and the clock are the spec's
  * (`PictureLoad.loader`, `PictureLoad.after`). */
class TileRetrySpec extends MapSpecs with BeforeAndAfterEach {
  // what every tile answers: "ok", "fail", "missing", or the status it is refused with
  @volatile private var mode = "fail"
  @volatile private var asks: Vector[String] = Vector.empty
  @volatile private var now = 0.0
  @volatile private var due: Vector[(Double, () => Unit)] = Vector.empty

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      PictureLoad.loader = (uri, done) => {
        asks = asks :+ uri
        if (mode == "ok") done(256.0, 256.0)
        else {
          if (mode == "missing") PictureLoad.missing(uri)
          else mode.toIntOption.foreach(s => PictureLoad.refused(uri, s))
          done(0.0, 0.0)
        }
      }
      PictureLoad.after = (seconds, f) => due = due :+ (now + seconds -> f)
    }
  }

  override def afterAll(): Unit = {
    fx {
      PictureLoad.loader = (uri, done) => Platform.loadImage(uri, done)
      PictureLoad.after = (seconds, f) => Platform.after(seconds, f)
    }
    super.afterAll()
  }

  override def beforeEach(): Unit = {
    super.beforeEach()
    fx {
      mode = "fail"
      asks = Vector.empty
      now = 0.0
      due = Vector.empty
    }
  }

  // what is posted for the end of a turn (the queue, the tiles that came) run, however many turns it takes
  private def settle(m: MapView): Unit =
    eventually(fx(m.tilesInFlight == 0 && m.tilesWaiting == 0)) shouldBe true

  /** `seconds` passed, each wait due by then run in the order it falls due. */
  private def pass(m: MapView, seconds: Double): Unit = {
    val until = now + seconds
    var next = due.filter(_._1 <= until).sortBy(_._1).headOption
    while (next.nonEmpty) {
      fx {
        due = due.filterNot(_ eq next.get)
        now = next.get._1
        next.get._2()
      }
      next = due.filter(_._1 <= until).sortBy(_._1).headOption
    }
    now = until
    fx(())
    settle(m)
  }

  // one tile wide and high, so one tile is asked for, which answers `answer`; what is told goes to `told`
  private def small(answer: String, told: TileProblem => Unit = _ => ()): MapView = {
    mode = answer
    val m = map(100.0, 100.0)
    fx {
      m.tileFailed.attach(told)
      m.tileMargin @= 0.0
      m.setView(WebMercator.toLatLng(128.5, 100.5), 8.0)
      m.tiles @= Some(TileSource((t, _) => picture(t), "Spec"))
    }
    m
  }

  // shown, its first tiles asked for and answered
  private def begun(m: MapView): Unit = {
    eventually(asks.nonEmpty) shouldBe true
    settle(m)
  }

  "A tile that failed" should {
    "be told to the app, and asked for again less and less often until it comes" in {
      var told: Vector[TileProblem] = Vector.empty
      val m = small("503", p => told = told :+ p)
      onScreen(m) {
        begun(m)
        asks.distinct.length shouldBe 1
        asks.length shouldBe 1
        fx(m.tileProblems()) shouldBe 1
        told.map(p => (p.status, p.tries, p.retrying)) shouldBe Vector((Some(503), 1, true))
        pass(m, PictureLoad.waitAfter(1) - 0.1)
        asks.length shouldBe 1
        pass(m, 0.2)
        asks.length shouldBe 2
        pass(m, PictureLoad.waitAfter(1))
        asks.length shouldBe 2
        mode = "ok"
        pass(m, PictureLoad.waitAfter(2))
        asks.length shouldBe 3
        eventually(fx(m.tileProblems() == 0 && m.tilesDrawn.length == 1)) shouldBe true
        pass(m, 3600.0)
        asks.length shouldBe 3
      }
    }
    "stop once the view has left it, and be asked for again when the view is back" in {
      val m = small("fail")
      onScreen(m) {
        begun(m)
        val first = asks.head
        mode = "ok"
        fx(m.setView(LatLng(0.0, 90.0), 8.0))
        eventually(fx(m.tilesDrawn.nonEmpty)) shouldBe true
        settle(m)
        fx(m.tileProblems()) shouldBe 0
        pass(m, 3600.0)
        asks.count(_ == first) shouldBe 1
        fx(m.setView(WebMercator.toLatLng(128.5, 100.5), 8.0))
        eventually(asks.count(_ == first) == 2) shouldBe true
      }
    }
    "be given up where the server is sure it is not there" in {
      var last: Option[TileProblem] = None
      val m = small("missing", p => last = Some(p))
      onScreen(m) {
        begun(m)
        (1 to 8).foreach(_ => pass(m, 400.0))
        asks.length shouldBe PictureLoad.missingRetries + 1
        last.map(_.retrying) shouldBe Some(false)
        fx(m.tileProblems()) shouldBe 1
      }
    }
  }
}
