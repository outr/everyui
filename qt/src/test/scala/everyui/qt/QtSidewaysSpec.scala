package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A scroll sideways in a page that scrolls down takes the turns sideways and leaves the turns down to the page, and
  * shows a thin bar along its foot while the pointer is over it: Voidcraft found a nine-column DataTable in a box about
  * 660 wide could not be scrolled sideways on Qt at all, by a sideways wheel or by Shift with the wheel, and showed no
  * bar. The example's `--demo=wheel` (WheelDemo: a rail and a table that scroll sideways, in a page that scrolls down)
  * as a program on an X display of the spec's own (QtOnDisplay), under each renderer, its walk handing the pointer and
  * the wheel to the window as the system does. Each renderer: the rail's thin bar shows as the pointer comes over it,
  * and dragged scrolls it; a sideways notch (buttons 6 and 7) and Shift with a notch down scroll the rail and leave the
  * page; the bar goes once the pointer has left; a notch down over the table scrolls the page; a sideways notch, Shift
  * with a notch down, a touchpad's pixels across and a sideways notch as Wayland gives it scroll the table, its bar
  * showing, and a touchpad's pixels down over it the page; and a sideways notch beside the table moves nothing.
  * The page's own bar, down its side, shows while the pointer is over the page, pages at a press on its track and
  * scrolls the page as it is dragged. */
class QtSidewaysSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val notch = 120.0
  // the rail's thin bar: as long against it as what shows is against the whole, its middle 3 above the rail's foot
  private val railWidth = WheelDemo.at("rail")._3
  private val thumbLength = railWidth * railWidth / WheelDemo.railLength
  private val thumbY = WheelDemo.at("rail")._2 + WheelDemo.at("rail")._4 - 5.0
  private val thumbX = WheelDemo.at("rail")._1 + thumbLength / 2.0
  // a drag of the bar 100 along: the rail as much further as the bar's track is shorter than what it scrolls
  private val dragged = 100.0 * (WheelDemo.railLength - railWidth) / (railWidth - thumbLength)

  private val walk: String = List(
    "until:wheel up:60", "activate", "wait:0.5",
    "log:hover", "hover:300:60", "wait:0.4",
    "log:drag", s"wdrag:$thumbX:$thumbY:${thumbX + 100.0}:$thumbY", "wait:0.4",
    "log:railside", "notchacross:300:60:1:0:0", "wait:0.6",
    "log:railshift", "notchat:300:60:1:0:8", "wait:0.6",
    "log:leave", "hover:730:560", "wait:1.5",
    // (the page scrolled by a notch: the table's top at the window's 0 from here)
    "log:down", "notchat:300:250:1:0:0", "wait:0.6",
    "log:tableside", "hover:300:200", "notchacross:300:200:1:0:0", "wait:0.6",
    "log:tableshift", "notchat:300:200:1:0:8", "wait:0.6",
    "log:pan", "pan:300:200:50:0", "wait:0.3", "pan:300:200:0:30", "wait:0.3",
    "log:wayland", "notchacross:300:200:-1:-15:0", "wait:0.6",
    "log:beside", "notchacross:730:250:1:0:0", "wait:0.6",
    "log:off", "hover:850:300", "wait:1.6",
    // the page's own bar, down its right side: the pointer over the page, two presses at the foot of its track (a view
    // further each, as far as it goes), then its handle dragged up from the foot
    "log:over", "hover:730:300", "wait:0.4",
    "log:track", "wclick:775:612", "wait:0.3", "wclick:775:612", "wait:0.3", "wclick:775:612", "wait:0.3",
    "log:lift", "wdrag:775:612:775:512", "wait:0.4",
    "log:end", "quit").mkString(";")

  for (renderer <- QtOnDisplay.renderers) {
    s"A scroll sideways in a page under the $renderer renderer" should {
      lazy val ran = {
        val dir = SpecTarget("everyui-qt-sideways-spec/" + renderer).getAbsoluteFile
        QtOnDisplay.run(SpecApps.example, Seq("--demo=wheel", "--size=900x640"), walk, "1", dir, renderer = renderer)
      }
      // what the demo said last by the end of the walk's `log:<step>` (the next `log:`): page, rail, table, and the
      // rail's and the table's thin bars
      def at(step: String): Map[String, Double] = {
        val said = ran.before("[walk] log:" + step).filter(_.contains("wheel page ")).lastOption.getOrElse("")
        val words = said.substring(said.indexOf("wheel page ") + 6).trim.split(' ')
        Map("page" -> words(1).toDouble, "rail" -> words(3).toDouble, "table" -> words(5).toDouble,
          "railThumb" -> words(7).toDouble, "tableThumb" -> words(8).toDouble, "pageThumb" -> words(9).toDouble)
      }
      // (each step's state as the next step begins)
      def after(step: String): Map[String, Double] = {
        val steps = List("hover", "drag", "railside", "railshift", "leave", "down", "tableside", "tableshift", "pan",
          "wayland", "beside", "off", "over", "track", "lift", "end")
        at(steps(steps.indexOf(step) + 1))
      }
      def clue: String = ran.lines.filter(l => l.contains("[walk]") || l.contains("wheel ")).mkString("\n")

      "show the rail's thin bar as the pointer comes over it, and scroll it as the bar is dragged" in withClue(clue) {
        ran.code shouldBe 0
        after("hover")("railThumb") shouldBe 1.0
        after("hover")("tableThumb") shouldBe 0.0
        after("drag")("rail") shouldBe dragged +- 4.0
        after("drag")("page") shouldBe 0.0
      }
      "scroll the rail by a sideways notch and by Shift with a notch down, the page left" in withClue(clue) {
        after("railside")("rail") shouldBe after("drag")("rail") + notch +- 1.0
        after("railshift")("rail") shouldBe after("drag")("rail") + 2 * notch +- 1.0
        after("railshift")("page") shouldBe 0.0
      }
      "hide the rail's bar once the pointer has left and it has stopped" in withClue(clue) {
        after("leave")("railThumb") shouldBe 0.0
      }
      "scroll the page by a notch down over the table, the table left" in withClue(clue) {
        after("down")("page") shouldBe notch +- 1.0
        after("down")("table") shouldBe 0.0
      }
      "scroll the table by a sideways notch, by Shift with a notch down and by a touchpad across" in withClue(clue) {
        after("tableside")("table") shouldBe notch +- 1.0
        after("tableside")("tableThumb") shouldBe 1.0
        after("tableshift")("table") shouldBe 2 * notch +- 1.0
        after("tableshift")("page") shouldBe notch +- 1.0
        after("pan")("table") shouldBe 2 * notch + 50.0 +- 1.0
        // (a touchpad's pixels down over the table: the page's)
        after("pan")("page") shouldBe notch + 30.0 +- 1.0
        // a sideways notch back as Wayland gives it, the compositor's pixels beside its angle
        after("wayland")("table") shouldBe notch + 50.0 +- 1.0
        after("wayland")("page") shouldBe notch + 30.0 +- 1.0
      }
      "move nothing by a sideways notch beside the table, where nothing scrolls sideways" in withClue(clue) {
        after("beside") shouldBe after("wayland").updated("tableThumb", after("beside")("tableThumb"))
      }
      "show the page's own bar down its side while the pointer is over it, page at a press on its track and scroll as " +
        "its handle is dragged" in withClue(clue) {
        after("hover")("pageThumb") shouldBe 1.0
        after("off")("pageThumb") shouldBe 0.0
        after("over")("pageThumb") shouldBe 1.0
        after("over")("page") shouldBe after("beside")("page")
        // the foot of the page: 600 a press, as far as it goes
        after("track")("page") should be > after("over")("page") + 900.0
        // 100 of its run of at most 576: more than a sixth of the way back
        after("lift")("page") should be < after("track")("page") - 170.0
        after("lift")("page") should be > 0.0
        after("lift")("rail") shouldBe after("over")("rail")
        after("lift")("table") shouldBe after("over")("table")
      }
    }
  }
}
