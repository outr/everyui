package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Which renderer draws (DESIGN.md: "The quick renderer, the default"): the example as a program of its own
  * (`SpecApps.example`, on both editions), on an X display of the spec's own (QtOnDisplay), its walk logging the
  * layer's line, which names the renderer drawing. Quick draws with nothing asked for, and for a name the layer does
  * not know (said once); raster draws where it is asked for, saying nothing; and where Qt Quick cannot draw through a
  * GPU API (Qt's offscreen platform, with an X display and without, where it took its software adaptation unasked and
  * crashed on the first frame; no OpenGL on the platform; the software adaptation asked for) raster draws every window,
  * said once on stderr, and the app runs its walk to its end. Each run the same whichever renderer the specs' own layer
  * draws with. */
class QtRendererSpec extends AnyWordSpec with Matchers {
  private val fellBack = "[everyui] the quick renderer cannot draw here ("

  /** The example's widgets demo, its walk logging the renderer, with the renderer `asked` (EVERYUI_QT_RENDERER, "" for
    * none) and `env` besides: its exit code and lines. */
  private def drawn(name: String, asked: String, env: Map[String, String] = Map.empty): QtOnDisplay.Ran = {
    val dir = new File("target/everyui-qt-renderer/" + name + "-" + System.nanoTime()).getAbsoluteFile
    QtOnDisplay.run(SpecApps.example, Seq("--demo=widgets", "--assets=" + QtOnDisplay.assets), "wait:1;renderer;quit",
      "1", dir, seconds = 120, renderer = asked, env = _ => env)
  }

  private def renderer(ran: QtOnDisplay.Ran): String =
    ran.lines.find(_.contains("[walk] renderer ")).getOrElse("")

  private def check(ran: QtOnDisplay.Ran, drawing: String, said: List[String]): Unit =
    withClue(ran.lines.takeRight(30).mkString("the app's last words:\n", "\n", "\n")) {
      ran.code shouldBe 0
      ran.lines.exists(_.contains("[walk] quit")) shouldBe true
      renderer(ran) should include(" " + drawing + ", platform ")
      ran.lines.filter(l => l.contains("Unhandled signal") || l.contains("SIGSEGV")) shouldBe Nil
      ran.lines.filter(l => l.contains(fellBack) || l.contains("is no renderer")) shouldBe said
    }

  "The Qt layer's renderer" should {
    "be quick where nothing asks for one and Qt Quick has a GPU API, saying nothing" in {
      check(drawn("default", ""), "Quick (OpenGL)", Nil)
    }

    "be quick where it is asked for" in {
      check(drawn("quick", "quick"), "Quick (OpenGL)", Nil)
    }

    "be raster where it is asked for, saying nothing" in {
      check(drawn("raster", "raster"), "Widgets (raster)", Nil)
    }

    "be quick for a name it does not know, said once" in {
      check(drawn("unknown", "vulcan"), "Quick (OpenGL)",
        List("[everyui] EVERYUI_QT_RENDERER=vulcan is no renderer (quick, raster): quick, the default, draws"))
    }

    "fall back to raster on Qt's offscreen platform, said once, with an X display and without" in {
      for (display <- List("with", "without")) withClue("offscreen " + display + " a display: ") {
        val ran = drawn("offscreen-" + display, "", Map("QT_QPA_PLATFORM" -> "offscreen") ++
          (if (display == "without") Map("DISPLAY" -> "") else Map.empty))
        val said = ran.lines.filter(_.contains(fellBack))
        check(ran, "Widgets (raster)", said)
        said.size shouldBe 1
        said.head should include("(Qt's offscreen platform draws through no GPU API)")
        said.head should include("EVERYUI_QT_RENDERER=raster chooses raster from the start")
      }
    }

    "fall back to raster where no OpenGL context can be made, said once" in {
      val ran = drawn("no-gl", "", Map("QT_XCB_GL_INTEGRATION" -> "none"))
      val said = ran.lines.filter(_.contains(fellBack))
      check(ran, "Widgets (raster)", said)
      said.map(_.contains("(no OpenGL context can be made on Qt's xcb platform)")) shouldBe List(true)
    }

    "fall back to raster where Qt Quick is asked for its software adaptation, said once" in {
      val ran = drawn("software", "", Map("QT_QUICK_BACKEND" -> "software"))
      val said = ran.lines.filter(_.contains(fellBack))
      check(ran, "Widgets (raster)", said)
      said.map(_.contains("(Qt Quick is asked for its software adaptation")) shouldBe List(true)
    }
  }
}
