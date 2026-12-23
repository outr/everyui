package everyui.qt

import everyui.Color
import everyui.component.{Component, Container, RichText, TextView, WebView}
import everyui.markdown.{ListView, MarkdownView}
import everyui.render.Platform
import everyui.ui

import java.io.File

/** `--demo=streamedlist` (the Qt example only): a message streamed into a chat's bubble as Voidcraft saw it on the JVM
  * edition under raster, Plasma on Wayland (2026-12-16): a paragraph ending "The plan is already set:", then a Markdown
  * list appended seven letters at a time, each item starting in bold and one holding a code span, into a measuring
  * `MarkdownView` in a rounded bubble that cuts what it holds and grows with it, then the whole settled. The paragraph
  * drew there, but the list kept its room in the grown bubble and drew nothing until a selection drew its words again.
  * QtStreamedListSpec holds that the window's store has the list; this demo is for QtStreamedListWaylandSpec, which runs
  * it on a compositor and reads what the compositor shows. In a 600 by 700 window; `--spin=1` turns a glyph in the
  * bubble (a streaming message's spinner: the bubble drawn through its effect), `--zoom=<factor>` draws the app larger,
  * `--embed=1` puts a WebView under the bubble (a terminal or an editor in the window, as Voidcraft's has: the window's
  * store then goes to the screen through the RHI). With `--shots=<dir>`: once streamed it logs `streamedlist streamed`
  * and each line of the list's words as `streamedlist row <left> <top> <width> <height>` (the window's logical
  * pixels), and waits, touching nothing, for `<dir>/captured-1` (the spec's capture of the compositor's picture, taken
  * before the app is asked to draw anything); then saves its store (eui_test_screen, `store-1.png`, where the platform
  * gives it) and a whole repaint (eui_screenshot, `whole-1.png`), logs `streamedlist pictures 1 <store's status>`, and
  * settles the words; once settled the same with 2 (`streamedlist settled`, `captured-2`), then `streamedlist done` and
  * quits. */
object StreamedListDemo {
  val paragraph: String = "Each of the three agents takes a part of the work, and none of them waits on another " +
    "before it starts. The plan is already set:"
  val list: String = "\n\n- **Writer:** reads the plan and writes the first pass of the code, file by file, " +
    "with its tests.\n- **Reviewer:** reviews each change as it lands and says what it would do differently.\n" +
    "- **Runner:** runs `agy usage` after every step and keeps the budget in view."
  val ground: String = "#0b1020"
  val bubbleColour: String = "#22304a"
  private val spin = "rotation 1 0 0:0:0 1:6.283:0"

  // the lists under `c`
  private def lists(c: Component): Vector[ListView] = c match {
    case l: ListView => Vector(l)
    case k: Container => k.children().flatMap(lists)
    case _ => Vector.empty
  }
  // the lines of words shown under `c` (not the probes a paragraph measures in, out of sight), each with words
  private def lines(c: Component): Vector[Component] =
    if (!c.visible()) Vector.empty
    else c match {
      case r: RichText => if (r.runs().exists(_.text.trim.nonEmpty)) Vector(r) else Vector.empty
      case k: Container => k.children().flatMap(lines)
      case _ => Vector.empty
    }

  def run(): Unit = {
    def arg(name: String): String = Host.args.getOrElse(name, "")
    def log(words: String): Unit = Platform.log("streamedlist " + words)
    val zoom = arg("zoom").toDoubleOption.getOrElse(1.0)
    val spinning = arg("spin") == "1"
    val shots = arg("shots")
    Platform.setUiScale(zoom)
    ui.backgroundColor @= Color.fromHex(ground)
    val column = new Container {
      position.left @= 12.0
      position.top @= 12.0
      size.width @= 576.0 / zoom - 12.0
      size.height @= 676.0 / zoom - 12.0
    }
    val md = new MarkdownView(measures = true, breaks = true)
    md.position.left @= 12.0
    md.position.top @= 8.0
    md.size.width @= math.min(440.0, 576.0 / zoom - 48.0)
    val bubble = new Container {
      position.left @= 8.0
      position.top @= 8.0
      size.width := md.size.width() + 24.0
      size.height := md.size.height() + 16.0
      radius @= 12.0
      backgroundColor @= Color.fromHex(bubbleColour)
      children += md
    }
    val glyph = new TextView {
      content @= "C"
      position.left @= 4.0
      position.top @= 4.0
    }
    if (spinning) bubble.children += glyph
    column.children += bubble
    ui.children += column
    if (arg("embed") == "1") {
      val view = new WebView("streamedListBridge")
      view.position.left @= 12.0
      view.position.top @= 560.0 / zoom
      view.size.width @= 300.0 / zoom
      view.size.height @= 120.0 / zoom
      view.source @= "data:text/html,<body style='background:%23304060;color:white'>an embed</body>"
      ui.children += view
    }

    // nothing asked of the app while the spec reads the compositor's picture: a look for its file every 50 ms
    def waitFor(name: String)(onward: () => Unit): Unit =
      if (shots.isEmpty || new File(shots, name).isFile) onward() else Platform.after(0.05, () => waitFor(name)(onward))
    def pictures(n: Int): Unit = if (shots.nonEmpty) {
      val store = Abi.eui_test_screen(new File(shots, "store-" + n + ".png").getAbsolutePath)
      Abi.eui_screenshot(new File(shots, "whole-" + n + ".png").getAbsolutePath)
      log("pictures " + n + " " + store)
    }
    def rows(): Unit = md.children().flatMap(lists).flatMap(lines).foreach { r =>
      log("row " + math.round(r.absoluteLeft * zoom) + " " + math.round(r.absoluteTop * zoom) + " " +
        math.round(r.size.width() * zoom) + " " + math.round(r.size.height() * zoom))
    }
    // the content streamed in, `size` letters at a time, a piece every 30 ms (a model's tokens)
    def stream(from: String, text: String, size: Int, at: Int)(onward: () => Unit): Unit =
      if (at >= text.length) onward() else {
        val next = math.min(text.length, at + size)
        md.content @= from + text.substring(0, next)
        Platform.after(0.03, () => stream(from, text, size, next)(onward))
      }
    Platform.after(0.5, () => {
      if (spinning) Abi.eui_motion(glyph.node.sg, spin)
      log("up")
      stream("", paragraph, 12, 0)(() => stream(paragraph, list, 7, 0)(() => Platform.after(0.3, () => {
        log("streamed")
        rows()
        waitFor("captured-1") { () =>
          pictures(1)
          md.content @= (paragraph + list).trim
          Platform.after(0.3, () => {
            log("settled")
            rows()
            waitFor("captured-2") { () =>
              pictures(2)
              log("done")
              if (shots.nonEmpty) Platform.quit()
            }
          })
        }
      })))
    })
  }
}
