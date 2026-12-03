package everyui.qt

import everyui.chat.Composer
import everyui.component.{Component, InputView}
import everyui.render.Platform
import everyui.rich.RichTextEditor
import everyui.text.TextArea
import everyui.ui

/** `--demo=grow` (the Qt example only): boxes of lines that grow with their lines up to their most and then scroll, for
  * the check that each shows every line until it is at its most, and past it keeps the caret's line in view
  * (QtGrowSpec; Voidcraft on 0.1.79: Shift+Enter in a Composer grew the box only part way and its first line scrolled
  * out of view, a bar beside it). In a 1240 by 700 window (`at`): a Composer and a growing TextArea to type into
  * ("composer", "area"), and a Composer and a growing TextArea given their words as a draft is restored
  * ("composerDraft", "areaDraft"), one line more each `step` seconds from a second after launch up to `lines`.
  * With `--grow=tall` (a window 1240 by 760), as Voidcraft's email reply: each grows to 700 over 40 lines, six narrower
  * boxes side by side, with a RichTextEditor (minHeight 72, maxHeight 700; on Qt its Markdown TextArea) typed into and
  * one given drafts ("rich", "richDraft"). Each, as it changes, logs `grow <name> n <lines> h <its box's height> max
  * <0|1: at its most> range <the lines Qt scrolls> scrolled <how far its words scrolled> qtbar <Qt's bar shown> thin
  * <its thin bar shown> fits <its words within what shows, a last line half shown or more counting> caret <its caret's
  * line in view> vp <the height that shows> words <the height its words take> spill <how far its words reach past what
  * shows, in hundredths of the window's pixels>`; `grow up` once drawn, and `grow restored` once the drafts are all
  * given. */
object GrowDemo {
  /** Whether it runs as Voidcraft's email reply (`--grow=tall`). */
  def tall: Boolean = Host.args.get("grow").contains("tall")

  /** Each box's place in the window: left, top, width. */
  def at: Map[String, (Double, Double, Double)] = if (tall) List("composer", "area", "rich", "composerDraft",
    "areaDraft", "richDraft").zipWithIndex.map((name, i) => name -> (20.0 + i * 203.0, 20.0, 190.0)).toMap
  else Map(
    "composer" -> (20.0, 20.0, 560.0),
    "area" -> (20.0, 340.0, 560.0),
    "composerDraft" -> (640.0, 20.0, 560.0),
    "areaDraft" -> (640.0, 340.0, 560.0))

  /** How tall each may grow. */
  def most: Double = if (tall) 700.0 else 200.0
  /** How many lines the drafts are given, one more at a time, and how often. */
  def lines: Int = if (tall) 40 else 16
  val step: Double = 0.4

  private def placed(c: Component, name: String): Unit = {
    val (l, t, w) = at(name)
    c.position.left @= l
    c.position.top @= t
    c.size.width @= w
  }

  // where a line ends: a new line, or the line separator Qt's box types for Shift+Enter
  private def breaks(c: Char): Boolean = c == '\n' || c == ' '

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
      val a = new TextArea(width = at(name)._3, grow = true, minHeight = if (tall) 72.0 else 40.0, maxHeight = most)
      placed(a, name)
      a
    }
    def rich(name: String): RichTextEditor = {
      val r = new RichTextEditor(width = at(name)._3, minHeight = 72.0, maxHeight = most)
      placed(r, name)
      r
    }
    // a rich editor's Markdown TextArea (its fallback where the platform edits no rich text, as here)
    def fallback(r: RichTextEditor): TextArea = r.children().collectFirst { case t: TextArea => t }.get
    val typed = composer("composer")
    val typedArea = area("area")
    val restored = composer("composerDraft")
    val restoredArea = area("areaDraft")
    val typedRich = if (tall) Some(rich("rich")) else None
    val restoredRich = if (tall) Some(rich("richDraft")) else None
    ui.children ++= List(typed, typedArea, restored, restoredArea) ++ typedRich.toList ++ restoredRich.toList

    // each box: its field, its own height, its words
    val boxes: List[(String, Component, () => Option[InputView], () => String)] = List(
      ("composer", typed.field, () => typed.field.field, () => typed.text()),
      ("area", typedArea, () => typedArea.field, () => typedArea.value()),
      ("composerDraft", restored.field, () => restored.field.field, () => restored.text()),
      ("areaDraft", restoredArea, () => restoredArea.field, () => restoredArea.value())) ++
      typedRich.toList.map(r => ("rich", r, () => fallback(r).field, () => fallback(r).value())) ++
      restoredRich.toList.map(r => ("richDraft", r, () => fallback(r).field, () => fallback(r).value()))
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
            " words " + math.round(out(4)) + " spill " + math.round((out(4) - out(3)) * 100.0)
          if (!said.get(name).contains(now)) {
            said += name -> now
            log(name + " " + now)
          }
        }
      }
      Platform.after(0.05, () => watch())
    }
    // the drafts, a line more at a time, as restoring a longer and longer draft gives them (a rich editor's into its
    // Markdown field, as its words come back as they were typed)
    def restore(n: Int): Unit = if (n > lines) log("restored") else {
      restored.text @= draft(n)
      restoredArea.value @= draft(n)
      restoredRich.foreach(r => fallback(r).value @= draft(n))
      Platform.after(step, () => restore(n + 1))
    }
    Platform.after(0.5, () => {
      log("up")
      watch()
      Platform.after(0.5, () => restore(1))
    })
  }
}
