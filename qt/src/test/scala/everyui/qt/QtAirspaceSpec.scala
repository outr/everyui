package everyui.qt

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** EveryUI's overlays over an embed, as the screen shows them (the example's `--demo=airspace` on an X display of the
  * spec's own, QtOnDisplay, at 1 and 1.75 screen pixels to the window's): a web guest painting magenta under a dialog,
  * a menu, a toast and a tip, each drawn over the guest where it lies on it, and the sheet a dialog dims the screen
  * with dimming the guest too. Where the page left itself clear, the colour the embed sits on shows. A click on a menu
  * over the guest is the menu's, and the guest's again at the same place once it has closed. The window is the same
  * native window, never let go, from before the first embed's web view to after its page has drawn. Under the quick
  * renderer a guest is seen through where its page is clear: a picture under it shows (`--behind=1`). */
class QtAirspaceSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private def press(name: String): String = {
    val (x, y) = AirspaceDemo.press(name)
    x.toString + ":" + y.toString
  }
  private val (ex, ey, ew, eh) = AirspaceDemo.embedBox
  // a click on the menu's first entry, over the guest's magenta
  private val (cx, cy) = (AirspaceDemo.menuAt._1 + 40.0, AirspaceDemo.menuAt._2 + 22.0)

  private def walk(dir: File): String = List(
    "until:airspace up", "window", "point:" + press("Show"), "until:airspace guest ready:90", "wait:1", "window",
    "screen:" + new File(dir, "base.png"),
    "point:" + press("Dialog"), "until:airspace shown dialog:10", "screen:" + new File(dir, "dialog.png"),
    "point:" + press("Close"), "wait:0.6",
    "point:" + press("Menu"), "until:airspace shown menu:10", "screen:" + new File(dir, "menu.png"),
    "log:first click", "click:" + cx + ":" + cy, "until:airspace chose:10", "wait:0.6",
    "log:second click", "click:" + cx + ":" + cy, "until:airspace guest down:10", "log:clicked",
    "point:" + press("Toast"), "until:airspace shown toast:10", "screen:" + new File(dir, "toast.png"),
    "point:" + press("Close"), "wait:0.6",
    "point:" + press("Tip"), "until:airspace shown tip:10", "screen:" + new File(dir, "tip.png"),
    "point:" + press("Close"), "wait:0.6", "screen:" + new File(dir, "after.png"), "quit").mkString(";")

  private def magenta(c: Int): Boolean = {
    val (r, g, b) = ((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)
    r > 225 && g < 40 && b > 225
  }
  private def close(c: Int, rgb: Int, by: Int): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((rgb >> s) & 0xff)) <= by)
  private def hex(c: Int): String = "#%06x".format(c & 0xffffff)

  for (scale <- List("1", "1.75")) {
    s"An embed at a scale of $scale" should {
      lazy val dir = new File("target/everyui-qt-airspace-spec/" + scale).getAbsoluteFile
      lazy val ran = {
        new File(dir, "base.png").delete()
        QtOnDisplay.run(SpecApps.example, Seq("--demo=airspace", "--size=900x640", "--assets=" + QtOnDisplay.assets),
          walk(dir), scale, dir)
      }
      // a screenshot's pixels and how many of the screen's there are to the window's
      def shot(name: String): (Array[Int], Int, Double) = {
        val f = new File(dir, name)
        withClue(name + " was not saved: " + ran.lines.takeRight(30).mkString("\n")) { f.isFile shouldBe true }
        val (px, w, _) = QtOnDisplay.decode(f)
        (px, w, w / 900.0)
      }
      def at(s: (Array[Int], Int, Double), x: Double, y: Double): Int =
        s._1(math.floor(y * s._3).toInt * s._2 + math.floor(x * s._3).toInt)
      // an overlay's box as the demo logged it
      def box(what: String): (Double, Double, Double, Double) = {
        val line = ran.lines.find(_.contains("airspace shown " + what + " "))
        withClue(what + " was never shown: " + ran.lines.takeRight(30).mkString("\n")) { line.nonEmpty shouldBe true }
        val n = line.get.split(' ').takeRight(4).map(_.toDouble)
        (n(0), n(1), n(2), n(3))
      }
      // the points inside an overlay's box (its rounded edge kept clear of) where the guest was magenta before it
      def overGuest(what: String): List[(Double, Double)] = {
        val (l, t, w, h) = box(what)
        val base = shot("base.png")
        val inset = 14.0
        val points = for (i <- 0 to 6; j <- 0 to 4) yield
          (l + inset + (w - 2 * inset) * i / 6.0, t + inset + (h - 2 * inset) * j / 4.0)
        points.toList.filter(p => magenta(at(base, p._1, p._2)))
      }
      def drawnOver(what: String, file: String): Unit = {
        val points = overGuest(what)
        withClue(what + " lies on the guest's magenta at no point checked: ") { points.size should be >= 3 }
        val s = shot(file)
        val under = points.filter(p => magenta(at(s, p._1, p._2)))
        withClue(what + " is drawn under the guest at " + under.mkString(", ") + ": ") { under shouldBe Nil }
      }

      "run the demo to its end" in {
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
        }
      }
      "keep its window, never made again, from before the first web view to after its page has drawn" in {
        val windows = ran.lines.filter(_.contains("[walk] window ")).map(_.split(' ').takeRight(3))
        withClue(windows.map(_.mkString(" ")).mkString("; ")) {
          windows.size shouldBe 2
          windows.head(0) should not be "0"
          windows.head(0) shouldBe windows(1)(0)
          windows.map(_(2)) shouldBe List("0", "0")
        }
      }
      "show the guest's page, and the colour the embed sits on where the page is clear" in {
        val base = shot("base.png")
        magenta(at(base, ex + 30.0, ey + 30.0)) shouldBe true
        val clear = at(base, ex + ew * 0.9, ey + eh * 0.5)
        withClue(hex(clear) + ": ") { close(clear, 0x336699, 6) shouldBe true }
      }
      "draw a dialog over the guest, and dim the guest with the rest of the screen" in {
        drawnOver("dialog", "dialog.png")
        val dimmed = at(shot("dialog.png"), ex + 30.0, ey + 30.0)
        withClue(hex(dimmed) + ": ") { ((dimmed >> 16) & 0xff) should be < 200 }
      }
      "draw a menu over the guest" in drawnOver("menu", "menu.png")
      "draw a toast over the guest" in drawnOver("toast", "toast.png")
      "draw a tip over the guest" in drawnOver("tip", "tip.png")
      "give a click on a menu over the guest to the menu, and the next at the same place to the guest" in {
        val first = ran.after("[walk] log:first click").takeWhile(!_.contains("[walk] log:second click"))
        val second = ran.after("[walk] log:second click").takeWhile(!_.contains("[walk] log:clicked"))
        withClue(first.mkString("\n") + "\n--\n" + second.mkString("\n")) {
          first.exists(_.contains("[ui] airspace chose First")) shouldBe true
          first.exists(_.contains("[ui] airspace guest down")) shouldBe false
          second.exists(_.contains("[ui] airspace guest down")) shouldBe true
          second.exists(_.contains("[ui] airspace chose")) shouldBe false
        }
      }
      "stay one process with one native window as its first embed loads, launched as from the desktop" in {
        // no walk (a walk keeps a launch by itself): the app elected as it is, by its lock; the embed shown once the
        // window is drawn. Every process with the run's mark on its command line is this launch or one it started.
        val mark = "--airspace-run=" + System.nanoTime().toString
        val auto = QtOnDisplay.run(SpecApps.example, Seq("--demo=airspace", "--auto=1", "--size=900x640",
          "--assets=" + QtOnDisplay.assets, mark), "", scale, new File(dir, "auto"), seconds = 120)
        val left = QtOnDisplay.holding(mark)
        QtOnDisplay.stop(left)
        val said = auto.lines.filter(_.contains("[ui] airspace window ")).map(_.split(' ').takeRight(3).toList)
        withClue(auto.lines.takeRight(30).mkString("\n")) {
          auto.code shouldBe 0
          left shouldBe Nil
          said.size shouldBe 2
          said.head(1) should not be "0"
          said.head shouldBe said(1)
          said.head(2) shouldBe "0"
          // composed through the RHI, its frames swapped without waiting for the screen (eui_share_gl)
          auto.lines.filter(_.contains("[ui] airspace swap ")).map(_.split(' ').last) shouldBe List("0")
        }
      }
      "show a picture lying under a guest through the page where it is clear, under the quick renderer" in {
        assume(QtOnDisplay.renderer == "quick", "a guest is seen through under the quick renderer (raster gives its page " +
          "the colour it sits on: an embed's web view is drawn apart from the window's pixels)")
        val behindDir = new File(dir, "behind")
        val file = new File(behindDir, "behind.png")
        file.delete()
        val run = QtOnDisplay.run(SpecApps.example, Seq("--demo=airspace", "--behind=1", "--size=900x640",
          "--assets=" + QtOnDisplay.assets), List("until:airspace up", "point:" + press("Show"),
          "until:airspace guest ready:90", "wait:1", "screen:" + file, "quit").mkString(";"), scale, behindDir)
        withClue(run.lines.takeRight(30).mkString("\n")) {
          run.code shouldBe 0
          file.isFile shouldBe true
        }
        val (px, w, _) = QtOnDisplay.decode(file)
        val s = (px, w, w / 900.0)
        val size = AirspaceDemo.pictureSize
        val (bx, by) = AirspaceDemo.behindAt
        val (sx, sy) = AirspaceDemo.besideAt
        // the same points of the picture under the guest and of the one beside the panel, each the same colour, and
        // not all the panel's (the picture is there)
        val points = for (i <- 1 to 5; j <- 1 to 5) yield (size * i / 6.0, size * j / 6.0)
        val pairs = points.toList.map(p => (at(s, bx + p._1, by + p._2), at(s, sx + p._1, sy + p._2)))
        val differ = pairs.filterNot(p => close(p._1, p._2, 16))
        withClue("under the guest and beside it: " + pairs.map(p => hex(p._1) + "/" + hex(p._2)).mkString(" ") + ": ") {
          differ shouldBe Nil
          pairs.count(p => !close(p._1, 0x2a3440, 8)) should be > 12
        }
      }
      "tell the guest's page the pointer has gone as it moves onto a menu over the guest, and out of the window" in {
        val hoverDir = new File(dir, "hover")
        val (gx, gy) = (ex + 300.0, ey + 400.0)   // the guest's magenta, clear of the menu
        val run = QtOnDisplay.run(SpecApps.example, Seq("--demo=airspace", "--size=900x640",
          "--assets=" + QtOnDisplay.assets), List("until:airspace up", "point:" + press("Show"),
          "until:airspace guest ready:90", "wait:1", "hover:" + gx + ":" + gy, "until:airspace guest over 1:10",
          "log:menu", "point:" + press("Menu"), "until:airspace shown menu:10", "hover:" + cx + ":" + cy,
          "until:airspace guest left 1:10", "log:on the menu", "point:" + press("Close"), "wait:0.6",
          "hover:" + (gx + 10.0) + ":" + gy, "until:airspace guest over 2:10", "log:out of the window", "leave",
          "until:airspace guest left 2:10", "log:gone", "quit").mkString(";"), scale, hoverDir)
        def between(from: String, to: String): List[String] =
          run.after("[walk] log:" + from).takeWhile(!_.contains("[walk] log:" + to))
        withClue(run.lines.takeRight(40).mkString("\n")) {
          run.code shouldBe 0
          run.lines.exists(_.contains("[walk] until ran out")) shouldBe false
          // (gone once the menu is up and the pointer on it: as it comes up, where it lies under the pointer, or as the
          // pointer comes onto it)
          between("menu", "on the menu").exists(_.contains("[ui] airspace guest left 1")) shouldBe true
          between("out of the window", "gone").exists(_.contains("[ui] airspace guest left 2")) shouldBe true
        }
      }

      "open a dropdown of the guest's page over it, and choose in it" in {
        // a page's <select>: its options are a popup window of Qt WebEngine's own over the guest (Chromium's list, drawn
        // in a QQuickWindow under the quick renderer, a widget under raster), which a click on them reaches as the
        // system gives a mouse's to the window on top
        val selectDir = new File(dir, "select")
        val (sx, sy) = AirspaceDemo.selectAt
        val run = QtOnDisplay.run(SpecApps.example, Seq("--demo=airspace", "--size=900x640",
          "--assets=" + QtOnDisplay.assets), List("until:airspace up", "point:" + press("Show"),
          "until:airspace guest ready:90", "wait:1", "click:" + sx + ":" + sy, "wait:1.5", "log:opened",
          // an option two or three down the list the dropdown opened under it
          "click:" + sx + ":" + (sy + 70.0), "until:airspace guest chose:10", "log:chosen", "wait:0.6",
          "click:" + sx + ":" + (sy + 70.0), "wait:0.6", "log:closed", "quit").mkString(";"), scale, selectDir)
        def between(from: String, to: String): List[String] =
          run.after("[walk] log:" + from).takeWhile(!_.contains("[walk] log:" + to))
        val said = run.lines.filter(_.contains("[ui] airspace guest chose "))
        withClue(run.lines.takeRight(40).mkString("\n")) {
          run.code shouldBe 0
          // the option's click the dropdown's, and what it chose the page's
          between("opened", "chosen").exists(_.contains("[walk] click on a popup")) shouldBe true
          said.size shouldBe 1
          said.head.split(' ').last should not be "none"
          // and closed once chosen: the same place again is the page's
          between("chosen", "closed").exists(_.contains("[walk] click on a popup")) shouldBe false
        }
      }

      "leave the guest as it was once every overlay has closed" in {
        val after = shot("after.png")
        magenta(at(after, ex + 30.0, ey + 30.0)) shouldBe true
        close(at(after, ex + ew * 0.9, ey + eh * 0.5), 0x336699, 6) shouldBe true
      }
    }
  }
}
