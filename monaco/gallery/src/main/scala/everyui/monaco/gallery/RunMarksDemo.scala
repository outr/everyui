package everyui.monaco.gallery

import everyui.component.Container
import everyui.menu.{Menu, MenuItem}
import everyui.monaco.*
import everyui.monaco.Monaco.uiThread
import everyui.render.Platform

import scala.concurrent.Future

/** Tests run from the editor: a mark in the margin beside each, which a press runs (it turns while it does, then says how
  * it went) and a right click, or a finger held, opens a menu at; and "Run | Debug" above each, a code lens. */
object RunMarksDemo {
  val code: String =
    """class CartSpec extends AnyWordSpec with Matchers {
      |  "A cart" should {
      |    "start empty" in {
      |      new Cart().items shouldBe Nil
      |    }
      |    "add an item" in {
      |      new Cart().add(Item("tea")).items.size shouldBe 1
      |    }
      |    "refuse a hundred of one" in {
      |      an[Exception] should be thrownBy new Cart().add(Item("tea"), 100)
      |    }
      |  }
      |}
      |""".stripMargin

  // Material's own drawings, in their 24 by 24 box
  val run: MonacoGlyph = MonacoGlyph("run", "M8 5v14l11-7z", "#3fb950")
  val passed: MonacoGlyph = MonacoGlyph("passed", "M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z", "#3fb950")
  val failed: MonacoGlyph = MonacoGlyph("failed",
    "M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z", "#f85149")
  val running: MonacoGlyph = MonacoGlyph("running",
    "M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46C19.54 15.03 20 13.57 20 12c0-4.42-3.58-8-8-8z",
    "#d29922", spins = true)

  def apply(demo: Demo): DemoPage = {
    val controller = MonacoController(initialValue = code, language = "scala",
      options = MonacoEditorOptions(glyphMargin = Some(true)))
    val log = new EventLog("event log", "Press a mark, right-click one, or press Run above a test...")
    val tests = List(3, 6, 9)
    var state = tests.map(_ -> run).toMap
    var ids: List[String] = Nil
    var last: Future[Unit] = Future.unit

    // one call at a time: each replaces the ids the one before was given
    def show(): Unit = last = last.flatMap(_ => controller.deltaDecorations(ids, tests.map(line =>
      MonacoDecoration.mark(line, state(line), Some("Run this test")))).map(made => ids = made))

    lazy val lenses: MonacoCodeLensProvider = MonacoCodeLensProvider(p => Future.successful(tests.flatMap { line =>
      val at = MonacoRange(line, 1, line, 1)
      if (state(line) == running) List(MonacoCodeLens(at, "$(loading~spin) Running"))
      else List(MonacoCodeLens(at, "$(play) Run", Some("Run this test"), Some("run")),
        MonacoCodeLens(at, "Debug", Some("Debug this test"), Some("debug")))
    }))(press => if (press.lens.data.nonEmpty) start(press.lens.range.startLine, press.lens.data.getOrElse("").capitalize))

    def become(line: Int, glyph: MonacoGlyph): Unit = {
      state = state.updated(line, glyph)
      show()
      lenses.changed @= ()
    }

    def start(line: Int, how: String): Unit = if (state(line) != running) {
      log.say(s"$how: line $line")
      become(line, running)
      Platform.after(2.0, () => become(line, if (line == 9) failed else passed))
    }

    controller.onGutterPress.attach { p =>
      log.say(s"${if (p.secondary) "secondary press" else "press"} on ${p.part}, line ${p.line}, ${p.marks.size} marks, at ${p.x.toInt}, ${p.y.toInt}")
      if (p.marks.nonEmpty && tests.contains(p.line)) {
        if (p.secondary) Menu.at(p.x, p.y, List(MenuItem("Run", () => start(p.line, "Run")),
          MenuItem("Debug", () => start(p.line, "Debug"))))
        else if (p.part == MonacoGutterPart.GlyphMargin) start(p.line, "Run")
      }
    }
    show()
    val registered = MonacoLanguages.registerCodeLensProvider("scala", lenses)

    val editor = new MonacoEditor(controller)
    val body = new Container {
      editor.size.width := size.width()
      editor.size.height := size.height() - 120.0
      log.position.top := size.height() - 120.0
      log.size.width := size.width()
      log.size.height @= 120.0
      children ++= List(editor, log)
    }
    new DemoPage(demo, body, Nil, () => {
      registered.foreach(_.dispose())
      controller.dispose()
    })
  }
}
