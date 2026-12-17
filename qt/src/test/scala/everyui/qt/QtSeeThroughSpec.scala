package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Web guests on translucent grounds over boxes of the app's own, as the screen shows them (the example's
  * `--demo=seethrough`, SeeThroughDemo, on an X display of the spec's own, QtOnDisplay), where Voidcraft's terminal, its
  * theme's ground a surface at 70% over the app's backdrop, was opaque under raster (0.1.94): the page given the colour
  * its embed sits on, the boxes over the window's grey laid one over another, so the picture behind never showed. A clear
  * WebView whose page's ground is blue at 70% shows the blend of that blue over the red box under it, not over the
  * window's grey; so does an embed whose own ground is that blue at 70% where its page is clear, its page's magenta
  * solid; a WebView not drawn clear with the same page is on its own black ground, as before, the green under it unseen;
  * and each page's white square is white. A box of the app's put over the clear WebView is drawn over it, and the guest
  * is seen through again once the box is gone. Under each renderer; raster lays a guest seen through over the window's
  * pixels (DESIGN.md: "A guest seen through under raster"). */
class QtSeeThroughSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-see-through-spec").getAbsoluteFile

  private def mix(over: Int, under: Int): Int = math.round(over * SeeThroughDemo.alpha + under * (1 - SeeThroughDemo.alpha)).toInt
  private def hex(r: Int, g: Int, b: Int): String = "%02x%02x%02x".format(r, g, b)
  private def over(under: everyui.Color): String = {
    val b = SeeThroughDemo.blue
    hex(mix(b.redInt, under.redInt), mix(b.greenInt, under.greenInt), mix(b.blueInt, under.blueInt))
  }
  // the blue at 70% over the red box, over the window's grey (what raster showed before), and over black
  private val onRed = over(SeeThroughDemo.red)
  private val onGrey = over(SeeThroughDemo.grey)
  private val onBlack = over(everyui.Color.fromHex("#000000"))

  // the points checked, in the window: each guest's ground, its page's white square, the embed's magenta, the cover
  private val (cx, cy) = SeeThroughDemo.clearAt
  private val (ex, ey) = SeeThroughDemo.embedAt
  private val (ox, oy) = SeeThroughDemo.opaqueAt
  private val clearGround = (cx + 130.0, cy + 350.0)
  private val clearSquare = (cx + 50.0, cy + 50.0)
  private val embedMagenta = (ex + 90.0, ey + 300.0)
  private val embedClear = (ex + 225.0, ey + 300.0)
  private val opaqueGround = (ox + 130.0, oy + 350.0)
  private val opaqueSquare = (ox + 50.0, oy + 50.0)
  private val coverMiddle = (SeeThroughDemo.coverAt._1 + SeeThroughDemo.coverAt._3 / 2,
    SeeThroughDemo.coverAt._2 + SeeThroughDemo.coverAt._4 / 2)

  private def shows(at: (Double, Double), rgb: String, seconds: Int): String =
    "shows:" + at._1.toInt + ":" + at._2.toInt + ":" + rgb + ":12:" + seconds

  private def close(c: Int, rgb: String, by: Int): Boolean = {
    val want = Integer.parseInt(rgb, 16)
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((want >> s) & 0xff)) <= by)
  }

  "The colours checked" should {
    "tell the blend over the red box from the colour raster drew before" in {
      close(Integer.parseInt(onRed, 16), onGrey, 12) shouldBe false
    }
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"Web guests on translucent grounds under the $renderer renderer" should {
      lazy val dir = new File(root, renderer)
      // what a clear WebView shows: under quick the blend over the red box; under raster the colour it sits on, the
      // window's grey, as before (its page is not laid over the window there: Platform.webNotSeenThrough)
      val clearShows = if (renderer == "raster") onGrey else onRed
      lazy val ran = {
        List("before.png", "covered.png", "after.png").foreach(n => new File(dir, n).delete())
        val walk = List("until:seethrough clear loaded:90", "until:seethrough opaque loaded:60",
          "until:seethrough embed ready:60", "wait:1",
          shows(clearGround, clearShows, 15), shows(clearSquare, "ffffff", 5), shows(embedMagenta, "ff00ff", 5),
          shows(embedClear, onRed, 5), shows(opaqueGround, onBlack, 5), shows(opaqueSquare, "ffffff", 5),
          "screen:" + new File(dir, "before.png"),
          "log:covering", "key:F9", "until:seethrough covered:5", shows(coverMiddle, "ffd000", 5),
          "screen:" + new File(dir, "covered.png"),
          "log:uncovering", "key:F10", "until:seethrough uncovered:5", shows(clearGround, clearShows, 5),
          "screen:" + new File(dir, "after.png"), "quit").mkString(";")
        QtOnDisplay.run(SpecApps.example, Seq("--demo=seethrough", "--size=900x640", "--assets=" + QtOnDisplay.assets),
          walk, "1", dir, renderer = renderer, env = _ => QtWebFileSpec.silent)
      }
      def at(name: String, p: (Double, Double)): Int = {
        val f = new File(dir, name)
        withClue(name + " was not saved: " + ran.lines.takeRight(30).mkString("\n")) { f.isFile shouldBe true }
        val (px, w, _) = QtOnDisplay.decode(f)
        val k = w / 900.0
        px(math.floor(p._2 * k).toInt * w + math.floor(p._1 * k).toInt)
      }
      def check(name: String, what: String, p: (Double, Double), rgb: String): Unit = {
        val c = at(name, p)
        withClue(what + " in " + name + " is #" + "%06x".format(c & 0xffffff) + ", not #" + rgb + ": ") {
          close(c, rgb, 12) shouldBe true
        }
      }

      "run the demo to its end" in {
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          ran.lines.exists(_.contains("seethrough none")) shouldBe false
        }
      }
      "show the red box through a clear page's translucent ground, its white square white" in {
        check("before.png", "the clear page's ground", clearGround, clearShows)
        check("before.png", "the clear page's square", clearSquare, "ffffff")
      }
      "show the red box through an embed's translucent ground where its page is clear, its magenta solid" in {
        check("before.png", "the embed's clear part", embedClear, onRed)
        check("before.png", "the embed's magenta", embedMagenta, "ff00ff")
      }
      "draw a page not drawn clear on its own ground, as before" in {
        check("before.png", "the page not clear's ground", opaqueGround, onBlack)
        check("before.png", "the page not clear's square", opaqueSquare, "ffffff")
      }
      "draw a box of the app's over a guest seen through, and see through the guest again once it is gone" in {
        check("covered.png", "the box over the clear page", coverMiddle, "ffd000")
        check("after.png", "the clear page's ground", clearGround, clearShows)
        check("after.png", "where the box was", coverMiddle, clearShows)
      }
    }
  }
}
