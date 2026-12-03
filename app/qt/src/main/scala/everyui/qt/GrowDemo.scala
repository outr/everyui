package everyui.qt

import everyui.chat.Composer
import everyui.component.{Component, InputView}
import everyui.render.Platform
import everyui.text.TextArea
import everyui.ui

/** `--demo=grow` (the Qt example only): boxes of lines that grow with their lines up to their most and then scroll, for
  * the check that each shows every line until it is at its most, and past it keeps the caret's line in view
  * (QtGrowSpec; Voidcraft on 0.1.79: Shift+Enter in a Composer grew the box only part way and its first line scrolled
  * out of view, a bar beside it). In a 1240 by 700 window (`at`): a Composer and a growing TextArea to type into
  * ("composer", "area"), and a Composer and a growing TextArea given their words as a draft is restored
  * ("composerDraft", "areaDraft"), one line more each `step` seconds from a second after launch up to `lines`. Each,
  * as it changes, logs `grow <name> n <lines> h <its box's height> max <0|1: at its most> range <the lines Qt scrolls>
  * scrolled <how far its words scrolled> qtbar <Qt's bar shown> thin <its thin bar shown> fits <its words within what
  * shows, a last line half shown or more counting> caret <its caret's line in view> vp <the height that shows> words
  * <the height its words take>`; `grow up` once drawn, and `grow restored` once the drafts are all given. */
object GrowDemo {
  /** Each box's place in the window: left, top, width. */
  val at: Map[String, (Double, Double, Double)] = Map(
    "composer" -> (20.0, 20.0, 560.0),
    "area" -> (20.0, 340.0, 560.0),
    "composerDraft" -> (640.0, 20.0, 560.0),
    "areaDraft" -> (640.0, 340.0, 560.0))

  /** How tall each may grow. */
  val most: Double = 200.0
  /** How many lines the drafts are given, one more at a time, and how often. */
  val lines: Int = 16
  val step: Double = 0.4

  private def placed(c: Component, name: String): Unit = {
    val (l, t, w) = at(name)
    c.position.left @= l
    c.position.top @= t
    c.size.width @= w
  }

  // where a line ends: a new line, or the line separator Qt's box types for Shift+Enter
  private def breaks(c: Char): Boolean = c == '\n' || c == '\u2028'

  /** `n` lines of words, as a draft holds them. */
  def draft(n: Int): String = (1 to n).map(i => "line " + i).mkString("\n")

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#f4f4f4")
    def log(words: String): Unit = Platform.log("grow " + words)
    def composer(name: String): Composer = {
      val c = new Composer(_ => (), maxHeight = most)
      placed(c, name)
      c
    }
    def area(name: String): TextArea = {
      val a = new TextArea(width = at(name)._3, grow = true, minHeight = 40.0, maxHeight = most)
      placed(a, name)
      a
    }
    val typed = composer("composer")
    val typedArea = area("area")
    val restored = composer("composerDraft")
    val restoredArea = area("areaDraft")
    ui.children ++= List(typed, typedArea, restored, restoredArea)

    // each box: its field, its own height, its words
    val boxes: List[(String, Component, () => Option[InputView], () => String)] = List(
      ("composer", typed.field, () => typed.field.field, () => typed.text()),
      ("area", typedArea, () => typedArea.field, () => typedArea.value()),
      ("composerDraft", restored.field, () => restored.field.field, () => restored.text()),
      ("areaDraft", restoredArea, () => restoredArea.field, () => restoredArea.value()))
    var said = Map.empty[String, String]
    def watch(): Unit = {
      boxes.foreach { (name, box, field, words) =>
        field().foreach { v =>
          val out = new Array[Double](5)
          Abi.eui_test_area_bar(v.node.sg, 0, out)
          val text = words()
          val n = text.count(GrowDemo.breaks) + 1
          val scrolled = v.scrolled()
          // its caret's line, and the lines that show: the first by how far its words scrolled, as many as fit, a last
          // line short of the box by half a line or less counting as shown (as the box counts its words as fitting:
          // EuiArea's `fit`)
          val line = math.max(0.0, out(4) / n)
          val room = out(3) + line / 2.0 + 0.5
          val caret = text.take(v.selected().end).count(GrowDemo.breaks)
          val first = if (line <= 0.0) 0 else math.round(scrolled / line).toInt
          val shown = if (line <= 0.0) n else math.max(1, math.floor(room / line).toInt)
          val seen = caret >= first && caret < first + shown
          val h = box.size.height()
          val now = "n " + n + " h " + math.round(h) + " max " + (if (h >= most - 0.5) 1 else 0) + " range " +
            out(1).toInt + " scrolled " + math.round(scrolled) + " qtbar " + out(0).toInt + " thin " + out(2).toInt +
            " fits " + (if (out(4) <= room) 1 else 0) + " caret " + (if (seen) 1 else 0) + " vp " + math.round(out(3)) +
            " words " + math.round(out(4))
          if (!said.get(name).contains(now)) {
            said += name -> now
            log(name + " " + now)
          }
        }
      }
      Platform.after(0.05, () => watch())
    }
    // the drafts, a line more at a time, as restoring a longer and longer draft gives them
    def restore(n: Int): Unit = if (n > lines) log("restored") else {
      restored.text @= draft(n)
      restoredArea.value @= draft(n)
      Platform.after(step, () => restore(n + 1))
    }
    Platform.after(0.5, () => {
      log("up")
      watch()
      Platform.after(0.5, () => restore(1))
    })
  }
}
