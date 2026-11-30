package everyui.render

import everyui.component.{Container, TextView}
import everyui.component.types.FontWeight
import everyui.font.{Face, Faces}
import everyui.{Color, FxSpec}
import reactify.*

/** A count in a small pill, its words centred in it as an app centres them (`(pill - words) / 2`), drawn by JavaFX where
  * a browser draws it: its baseline where Chrome puts it in the shared line (`Face.webBaseline`: the face's ascent and
  * descent each rounded to whole pixels, the leading split about them with the part above rounded down), at 9 to 12
  * px, semibold, the app drawn 1, 1.25, 1.75 and 2 times its size, as QtTextCentreSpec has Qt's. The baseline is read
  * off the window's pixels, as the row under the lowest row the digits ("12", both flat on it) ink: JavaFX put it at
  * the face's own baseline unrounded (`Face.baseline`), which is up to a pixel and a quarter off the browser's. The
  * rule itself, for a system face on a screen of more pixels than the app's, is checked against Chrome's numbers. */
class TextCentreSpec extends FxSpec {
  private val fonts = List(9.0, 10.0, 11.0, 12.0)
  private val openSans: Face = Faces("Open Sans", 600)

  /** Where a browser puts the baseline of `size` px Open Sans in its line, from the line's top (whole pixels at 1). */
  private def browserBaseline(size: Double): Double = {
    val ascent = math.round(openSans.ascender * size / openSans.unitsPerEm).toDouble
    val descent = math.round(openSans.descender * size / openSans.unitsPerEm).toDouble
    ascent + math.floor((openSans.lineHeight(size) - ascent - descent) / 2.0)
  }

  // each pill drawn at `zoom`: where its digits' baseline is, against where a browser has it, both in the window's pixels
  private def drawn(zoom: Double): List[(Double, Double, Double)] = {
    val (pills, page) = fx {
      Platform.setUiScale(zoom)
      val page = Nodes.container()
      page.setWidth(800.0)
      page.setHeight(600.0)
      page.setBackgroundColor("#ffffff")
      val pills = fonts.zipWithIndex.map { (size, i) =>
        val label = TextView("12", size, Color.Black)
        label.font.family @= "Open Sans"
        label.font.weight @= FontWeight.SemiBold
        // as tall as the words' line and 8 more, so its words' top is on a whole pixel at every zoom here
        val tall = openSans.lineHeight(size) + 8.0
        val pill = new Container
        pill.size.height @= tall
        pill.size.width := math.max(tall, label.size.width() + 8.0)
        pill.radius @= tall / 2.0
        pill.backgroundColor @= Color.fromHex("#1e88e5")
        pill.children += label
        label.position.left := (pill.size.width() - label.size.width()) / 2.0
        label.position.top := (tall - label.size.height()) / 2.0
        pill.position.left @= 20.0 + i * 40.0
        pill.position.top @= 20.0
        page.append(pill.node)
        (size, pill, tall)
      }
      Nodes.root().append(page)
      (pills, page)
    }
    try {
      val (pixels, width) = fx {
        val image = window.snapshot(null)
        val reader = image.getPixelReader
        val w = image.getWidth.toInt
        ((0 until image.getHeight.toInt).flatMap(y => (0 until w).map(x => reader.getArgb(x, y))).toArray, w)
      }
      pills.map { (size, pill, tall) =>
        val across = fx(pill.size.width())
        val x0 = math.floor((20.0 + fonts.indexOf(size) * 40.0) * zoom).toInt
        val x1 = math.ceil((20.0 + fonts.indexOf(size) * 40.0 + across) * zoom).toInt
        // rows with a pixel more ink than the pill's blue: the digits' (the page round it is white)
        val inked = (math.floor(20.0 * zoom).toInt until math.ceil((20.0 + tall) * zoom).toInt).filter { y =>
          (x0 until x1).exists { x =>
            val p = pixels(y * width + x)
            ((p >> 16) & 0xff) < 100 && (p & 0xff) < 115
          }
        }
        val top = 20.0 + (tall - openSans.lineHeight(size)) / 2.0
        (size, inked.lastOption.map(_ + 1.0).getOrElse(-1.0), (top + browserBaseline(size)) * zoom)
      }
    } finally fx {
      page.dispose()
      pills.foreach(_._2.dispose())
      Platform.setUiScale(1.0)
    }
  }

  // what is drawn off the browser's baseline by half a pixel or more
  private def wrong(zoom: Double): List[String] = drawn(zoom).collect {
    case (size, at, browser) if math.abs(at - browser) >= 0.5 =>
      size.toInt.toString + " px at " + zoom + ": baseline at " + at + ", the browser's at " + browser
  }

  "A count in a small pill" should {
    "sit on the browser's baseline, centred in its pill as on the web" in {
      wrong(1.0) shouldBe Nil
    }

    "sit so with the app drawn 1.25 times its size" in {
      wrong(1.25) shouldBe Nil
    }

    "sit so with the app drawn 1.75 times its size" in {
      wrong(1.75) shouldBe Nil
    }

    "sit so with the app drawn twice its size" in {
      wrong(2.0) shouldBe Nil
    }
  }

  "The browser's baseline" should {
    "be rounded to the screen's pixels, a system face's descent rounded down taking a pixel from its ascent" in {
      // Noto Sans (ascent 1.069 and descent 0.293 of its size) in a 15 px line, at 11 px: at 1 the ascent rounds to 12
      // and the descent to 3, the 0 left over split; at 2 to 24 and 6, the descent down, so 23 and 7 for a system face
      Face.webBaseline(11.759, 3.223, 15.0, 1.0, system = true) shouldBe 12.0
      Face.webBaseline(11.759, 3.223, 15.0, 2.0, system = false) shouldBe 12.0
      Face.webBaseline(11.759, 3.223, 15.0, 2.0, system = true) shouldBe 11.5
      // at 1.75, 20.58 and 5.64 round to 21 and 6, the descent up: as it was
      Face.webBaseline(11.759, 3.223, 15.0, 1.75, system = true) shouldBe (21.0 + math.floor((26.25 - 27.0) / 2.0)) / 1.75
      // a bundled face by its own metrics, as the pills above are drawn
      fonts.map(s => openSans.webBaseline(s, 1.0)) shouldBe fonts.map(browserBaseline)
    }
  }
}
