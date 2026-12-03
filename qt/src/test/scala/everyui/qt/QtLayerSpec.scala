package everyui.qt

import everyui.render.{Nodes, Platform, RenderNode}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The Qt layer as the backend uses it, without a window on any screen (Qt's offscreen platform): words measured as
  * they are drawn, fields edited, the clipboard, pictures, time zones, the language's order, snapshots and nodes let
  * go. Synchronous: no event loop runs here, so nothing that waits on one is asked. */
class QtLayerSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def words(text: String, size: Double = 20.0, weight: Int = 400): RenderNode = {
    val n = Nodes.text()
    n.setFont("Open Sans", weight, size)
    n.setText(text)
    n
  }

  "Words" should {
    "be measured as their face lays them out: wider for more, and bold wider than regular" in {
      val short = words("Hello")
      val long = words("Hello, world")
      short.getWidth() should be > 0.0
      long.getWidth() should be > short.getWidth()
      words("Hello", weight = 700).getWidth() should be > short.getWidth()
    }

    "be one shared line tall where they do not wrap, as every backend lays a line out" in {
      words("Hello", 20.0).getHeight() shouldBe everyui.font.Faces("Open Sans", 400).lineHeight(20.0)
    }

    "wrap at their width into more lines, as tall as the lines laid there" in {
      val n = words("The quick brown fox jumps over the lazy dog and keeps running far away", 20.0)
      val one = n.getHeight()
      n.setWhiteSpace("normal")
      n.setWidth(120.0)
      n.getHeight() should be > one * 3
    }

    "take their letter spacing into their width" in {
      val n = words("Spaced")
      val before = n.getWidth()
      n.setLetterSpacing(4.0)
      n.getWidth() shouldBe (before + 6 * 4.0) +- 1.0
    }
  }

  "A field" should {
    "hold its value, its caret and what is chosen in it" in {
      val f = Nodes.input(false)
      f.setValue("hello world")
      f.getValue() shouldBe "hello world"
      f.setSelection(0, 5)
      (f.getSelectionStart(), f.getSelectionEnd()) shouldBe ((0, 5))
      f.replaceInput(0, 5, "goodbye")
      f.getValue() shouldBe "goodbye world"
      f.getCaret() shouldBe 7
    }

    "be a box of lines that keeps its line breaks" in {
      val a = Nodes.textArea()
      a.setValue("one\ntwo")
      a.getValue() shouldBe "one\ntwo"
    }

    "hear each edit with its new contents" in {
      val f = Nodes.input(false)
      var heard = List.empty[String]
      f.onValue(v => heard = heard :+ v)
      f.setValue("abc")
      heard.lastOption shouldBe Some("abc")
    }
  }

  "The clipboard" should {
    "take what is copied, and say that it did" in {
      var landed = false
      Platform.copyThen("copied by the spec", ok => landed = ok)
      landed shouldBe true
      var read: Option[String] = None
      everyui.render.ClipboardAccess.read(r => read = r)
      read shouldBe Some("copied by the spec")
    }
  }

  "Pictures" should {
    "be known by their natural size, a file's and an SVG's given by its bytes" in {
      var size = (0.0, 0.0)
      Platform.loadImage("/images/everyui-mark.png", (w, h) => size = (w, h))
      size._1 should be > 0.0
      val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"40\" height=\"30\"><rect width=\"40\" height=\"30\"/></svg>"
      Platform.loadImage("data:image/svg+xml," + svg.replace("\"", "%22").replace("<", "%3C").replace(">", "%3E").replace(" ", "%20"),
        (w, h) => size = (w, h))
      size shouldBe ((40.0, 30.0))
    }
  }

  "The time zone" should {
    "be named, and its offset a whole number of minutes" in {
      Platform.timeZone() should not be empty
      (Platform.zoneOffset(System.currentTimeMillis()) % 60000L) shouldBe 0L
      Platform.localDateTime(0L - Platform.zoneOffset(0L)) shouldBe "1970-01-01 00:00:00"
    }
  }

  "Words in a language's order" should {
    "sort a letter with an accent beside the letter, not after z" in {
      everyui.render.TableAccess.collate("é", "f") should be < 0
      everyui.render.TableAccess.collate("b", "a") should be > 0
    }
  }

  "A snapshot" should {
    "be a PNG of the node at its size" in {
      val box = Nodes.container()
      box.setWidth(30.0)
      box.setHeight(20.0)
      box.setBackgroundColor("#ff0000")
      var shot: Option[everyui.capture.SnapshotImage] = None
      everyui.render.SnapshotAccess.node(box, 2.0, s => shot = s)
      shot.map(s => (s.width, s.height)) shouldBe Some((60, 40))
      shot.get.png.take(4).toList shouldBe List(0x89.toByte, 'P'.toByte, 'N'.toByte, 'G'.toByte)
    }
  }

  "A box that does not clip" should {
    "draw what of its children spills out of it, as JavaFX does" in {
      val outer = Nodes.container()
      outer.setWidth(40.0)
      outer.setHeight(40.0)
      outer.setBackgroundColor("#ffffff")
      val inner = Nodes.container()
      inner.setX(20.0)
      inner.setY(20.0)
      inner.setWidth(10.0)
      inner.setHeight(10.0)
      val spill = Nodes.container()
      spill.setX(-15.0)
      spill.setY(-15.0)
      spill.setWidth(10.0)
      spill.setHeight(10.0)
      spill.setBackgroundColor("#ff0000")
      inner.append(spill)
      outer.append(inner)
      var shot: Option[everyui.capture.SnapshotImage] = None
      everyui.render.SnapshotAccess.node(outer, 1.0, s => shot = s)
      QtLayerSpec.pixel(shot.get.png, 8, 8) shouldBe 0xffff0000
      QtLayerSpec.pixel(shot.get.png, 30, 30) shouldBe 0xffffffff
    }
  }

  "A turned node" should {
    "be found by the pointer where it is drawn, not where it would stand unturned" in {
      Abi.eui_window(0L, 800, 600, 1)
      val parent = Nodes.container()
      parent.setWidth(200.0)
      parent.setHeight(200.0)
      val bar = Nodes.container()
      bar.setX(50.0)
      bar.setY(90.0)
      bar.setWidth(100.0)
      bar.setHeight(20.0)
      bar.setBackgroundColor("#ff0000")
      bar.setRotation(math.Pi / 2.0)
      parent.append(bar)
      QtLayerSpec.rootNode.append(parent)
      var clicks = 0
      bar.onPointer(everyui.event.PointerKind.Click, (_, _) => clicks += 1)
      Abi.eui_test_point(100.0, 60.0)   // on the bar as drawn, upright: above where it stands
      clicks shouldBe 1
      Abi.eui_test_point(60.0, 100.0)   // where it stands, but not where it is drawn
      clicks shouldBe 1
      parent.dispose()
    }
  }

  "A node disposed of" should {
    "be let go by the layer" in {
      val before = Abi.eui_get_f64(0L, Ids.Live)
      val n = Nodes.container()
      Abi.eui_get_f64(0L, Ids.Live) shouldBe before + 1
      n.dispose()
      n.dispose()
      Abi.eui_get_f64(0L, Ids.Live) shouldBe before
    }
  }

  "The settings" should {
    "be kept in a file under XDG_CONFIG_HOME, and forgotten for \"\"" in {
      Platform.saveSetting("spec.key", "value")
      Platform.setting("spec.key") shouldBe "value"
      new java.io.File(Settings.directory("config"), "settings.json").isFile shouldBe true
      Platform.saveSetting("spec.key", "")
      Platform.setting("spec.key") shouldBe ""
    }
  }
}

object QtLayerSpec {
  var rootNode: RenderNode = null
  /** The colour of a PNG's pixel, ARGB, as the layer decodes it. */
  def pixel(png: Array[Byte], x: Int, y: Int): Int = {
    val size = new Array[Int](2)
    Abi.eui_decode(png, size)(y * size(0) + x)
  }

  /** The layer started once for every spec, offscreen, its settings in a directory of the run's own, on the thread the
    * specs drive it from (OnQtThread). */
  lazy val started: Unit = OnQtThread.run {
    // no bus of the desktop's reached by a spec: PortalSpec gives the portal buses of its own
    Portal.sessionPath = Some("/nonexistent/everyui-spec-bus")
    Portal.systemPath = Some("/nonexistent/everyui-spec-bus")
    // nor the notification server: QtNoticeSpec gives the notices a bus of its own
    everyui.tray.DesktopNotices.busPath = Some("/nonexistent/everyui-spec-bus")
    val home = java.nio.file.Files.createTempDirectory("everyui-qt-spec").toFile
    SpecEnvironment.offscreen(home)
    Host.app = "everyui-spec"
    Host.assets = Seq("assets", "../assets").map(new java.io.File(_)).find(_.isDirectory).getOrElse(new java.io.File("assets")).getAbsolutePath
    Host.drawing = Thread.currentThread()
    Abi.eui_init("everyui-spec", 800, 600)
    Option(new java.io.File(Host.assets, "fonts").listFiles()).getOrElse(Array.empty[java.io.File])
      .filter(_.getName.endsWith(".ttf")).foreach(f => Abi.eui_load_font(f.getAbsolutePath))
    // the app's own root (`everyui.ui`), which a view made in a spec (a chat's) reaches for: one window's content for all
    rootNode = everyui.ui.node
    up = true
    // the layer let go of on its thread as the specs' process ends, its players first, as an app's loop lets it go
    // (eui_end): left up, C++'s own teardown at the exit let go of Qt Multimedia with the application still there, and
    // it reached for what had gone before it (a SIGSEGV in libQt6Multimedia as the JVM edition's process ended, every
    // spec passed, once players had been made). From a shutdown hook on the JVM, whose hooks run before C's exit; on
    // Scala Native as the run ends (QtSpecFramework), its hooks running inside C's exit, after Qt's statics have gone
    Runtime.getRuntime.addShutdownHook(new Thread(() => end(), "everyui-qt-spec-end"))
    ()
  }

  // whether the layer was started in this process
  @volatile private var up = false

  /** The layer let go of on its thread, where it was started in this process (eui_end), waited for up to 10 s. */
  def end(): Unit = if (up) {
    OnQtThread.within(10.0)(Abi.eui_end())
    ()
  }
}
