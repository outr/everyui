package everyui.media

import everyui.app.SamplePdf
import everyui.component.{Component, Container}
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent, ScrollEvent}

/** A PdfView's scroll bars on the JavaFX desktop, which draws none of its own (`ScrollBar.drawn`): five pages of the
  * sample PDF (`SamplePdf.pages`) in a view at (20, 20), 860 by 600, its pages' view 556 high under its bar of buttons.
  * Fitted to the width, 4.14 units to a point, the pages are 6290 high, so it scrolls as far as 5734, and the thumb down
  * its right side is 556 against 6290 of the view's height (49.1), 8 in from its right. The thumb at the top and after
  * the wheel; dragged to the middle, on the third page and saying so; a press on the track below it a view further; and
  * the bar along the foot only once a zoom makes the pages wider than the view. */
class PdfScrollBarSpec extends FxSpec {
  private val view = 556.0
  private val tall = 5 * 300.0 * 4.14 + 4 * PdfView.gap + 2 * PdfView.margin
  private val furthest = tall - view
  private val thumbLength = view * view / tall

  private def opened(): PdfView = fx {
    ui.children.clear()
    val v = new PdfView
    v.position.left @= 20.0
    v.position.top @= 20.0
    v.size.width @= 860.0
    v.size.height @= 600.0
    ui.children += v
    v.source @= Some(PdfSource.Bytes(SamplePdf.pages(5)))
    v
  }

  private def mouse(on: Component, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit = fx {
    javafx.event.Event.fireEvent(on.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false, false,
      false, kind != MouseEvent.MOUSE_RELEASED && kind != MouseEvent.MOUSE_ENTERED, false, false, false, false, true, null))
  }

  // the wheel over `on`, as JavaFX sends it (down is a negative delta)
  private def wheel(on: Component, dy: Double): Unit = fx {
    javafx.event.Event.fireEvent(on.node.fx, new ScrollEvent(ScrollEvent.SCROLL, 0, 0, 0, 0, false, false, false, false,
      false, false, 0.0, dy, 0.0, dy, ScrollEvent.HorizontalTextScrollUnits.NONE, 0, ScrollEvent.VerticalTextScrollUnits.NONE,
      0, 0, null))
  }

  // a thumb's box in its view: left, top, width, height
  private def box(t: Container): (Double, Double, Double, Double) =
    (t.position.left(), t.position.top(), t.size.width(), t.size.height())

  private def near(a: Double, b: Double, by: Double = 0.5): Boolean = math.abs(a - b) <= by

  private def onScreen[T](test: PdfView => T): T = {
    val v = opened()
    try {
      eventually(v.pageCount() == 5) shouldBe true
      // the pointer over the pages, which shows the bars as a rail's shows while the pointer is over it
      val pages = fx(v.pagesView)
      mouse(pages, MouseEvent.MOUSE_ENTERED, 450.0, 300.0)
      test(v)
    } finally fx {
      ui.children.clear()
      Focus.focused @= None
    }
  }

  "A PdfView's scroll bars on the desktop" should {
    "size the thumb to the view against the pages, at the top and after the wheel" in {
      onScreen { v =>
        eventually(v.downScrollBar.exists(_.thumbShown.nonEmpty)) shouldBe true
        val (left, top, width, height) = fx(box(v.downScrollBar.get.thumbShown.get))
        near(left, 852.0) shouldBe true
        near(top, 0.0) shouldBe true
        near(width, 6.0) shouldBe true
        near(height, thumbLength) shouldBe true
        // fitted to the width, nothing to scroll across: no bar along the foot
        fx(v.acrossScrollBar.flatMap(_.thumbShown)) shouldBe None
        val pages = fx(v.pagesView)
        // (as far as the app's wheel speed takes it: read, not assumed)
        wheel(pages, -600.0)
        eventually(v.scrolled._2 > 0.0) shouldBe true
        eventually(v.downScrollBar.flatMap(_.thumbShown).exists(t =>
          near(t.position.top(), v.scrolled._2 / furthest * (view - thumbLength)))) shouldBe true
        fx(v.downScrollBar.get.thumbShown.get.position.top()) should be > 0.0
        fx(v.downScrollBar.get.thumbShown.get.size.height()) shouldBe thumbLength +- 0.5
      }
    }
    "go where its thumb is dragged, the page said following" in {
      onScreen { v =>
        eventually(v.downScrollBar.exists(_.thumbShown.nonEmpty)) shouldBe true
        val (thumb, x, y) = fx {
          val t = v.downScrollBar.get.thumbShown.get
          (t, t.absoluteLeft + 3.0, t.absoluteTop + t.size.height() / 2.0)
        }
        // to the middle of its run: half way down the pages, on the third
        val to = y + (view - thumbLength) / 2.0
        mouse(thumb, MouseEvent.MOUSE_PRESSED, x, y)
        mouse(thumb, MouseEvent.MOUSE_DRAGGED, x, (y + to) / 2.0)
        mouse(thumb, MouseEvent.MOUSE_DRAGGED, x, to)
        mouse(thumb, MouseEvent.MOUSE_RELEASED, x, to)
        fx(v.scrolled._2) shouldBe (furthest / 2.0) +- 1.0
        fx(v.page()) shouldBe 2
        fx(v.pageSaid) shouldBe "3 of 5"
        fx(v.downScrollBar.get.dragging) shouldBe false
      }
    }
    "page by the view's height on a press on the track below the thumb" in {
      onScreen { v =>
        eventually(v.downScrollBar.exists(_.thumbShown.nonEmpty)) shouldBe true
        val pages = fx(v.pagesView)
        // the second page: its top 1270 down, less half the margin
        fx(v.page @= 1)
        val before = fx(v.scrolled._2)
        before shouldBe 1262.0 +- 0.5
        val (track, x, y) = fx {
          val t = v.downScrollBar.get.thumbShown.get
          val k = v.downScrollBar.get.trackShown.get
          // half way between the thumb's foot and the view's
          (k, k.absoluteLeft + 5.0, (t.absoluteTop + t.size.height() + pages.absoluteTop + view) / 2.0)
        }
        mouse(track, MouseEvent.MOUSE_PRESSED, x, y)
        mouse(track, MouseEvent.MOUSE_RELEASED, x, y)
        fx(v.scrolled._2) shouldBe (before + view) +- 0.5
        // and above it, back as far
        val (above, ay) = fx {
          val t = v.downScrollBar.get.thumbShown.get
          (v.downScrollBar.get.trackShown.get, (pages.absoluteTop + t.absoluteTop) / 2.0)
        }
        mouse(above, MouseEvent.MOUSE_PRESSED, x, ay)
        mouse(above, MouseEvent.MOUSE_RELEASED, x, ay)
        fx(v.scrolled._2) shouldBe before +- 0.5
      }
    }
    "show the bar along its foot only once a zoom makes the pages wider than the view" in {
      onScreen { v =>
        eventually(v.downScrollBar.exists(_.thumbShown.nonEmpty)) shouldBe true
        // three times a page's size: 800 and the margins, 832, narrower than the view's 860
        fx(v.zoom @= 3.0)
        fx(v.acrossScrollBar.flatMap(_.thumbShown)) shouldBe None
        // four times: 1066.7 and the margins, 1098.7, wider
        fx(v.zoom @= 4.0)
        eventually(v.acrossScrollBar.exists(_.thumbShown.nonEmpty)) shouldBe true
        val (left, top, width, height) = fx(box(v.acrossScrollBar.get.thumbShown.get))
        val wide = 200.0 * 4.0 * 4.0 / 3.0 + 2 * PdfView.margin
        near(top, view - 8.0) shouldBe true
        near(height, 6.0) shouldBe true
        // along the foot short of the corner the bar down the side runs into
        near(width, (860.0 - 8.0) * 860.0 / wide) shouldBe true
        // the thumb as far along its run as the pages are scrolled across
        val across = fx(v.scrolled._1)
        near(left, across / (wide - 860.0) * (860.0 - 8.0 - width)) shouldBe true
        // and back to the width, gone again
        fx(v.fit @= PdfFit.Width)
        eventually(v.acrossScrollBar.flatMap(_.thumbShown).isEmpty) shouldBe true
      }
    }
  }
}
