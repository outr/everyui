package everyui.qt

import everyui.{Window, WindowGeometry}
import everyui.component.Container
import everyui.render.Platform
import everyui.window.Windows
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A window's place on the desktop (`Window.geometry`): followed as it moves, resizes and is maximised, and a session of
  * windows (`Windows.session`: each one's path and place) brought back with `Platform.openWindow(path, Some(geometry))`,
  * each at its path, its size and its place; one whose screen is gone on the primary screen, held on it. On both
  * editions, Qt's offscreen platform placing windows where they are asked; QtWindowsProcessSpec has `--maximized`. */
class QtWindowGeometrySpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterAll {
  QtLayerSpec.started

  private def pump(ms: Double = 80.0): Unit = Abi.eui_test_pump(ms)
  private def until(seconds: Double)(f: => Boolean): Boolean = {
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (!f && System.nanoTime() < end) pump(20.0)
    f
  }
  private def root(w: Window): Long = QtWindow.of(w).root
  private def geometry(w: Window): WindowGeometry = w.geometry().get

  // windows the spec opens, each a box of its own
  private def open(path: String, at: Option[WindowGeometry] = None): Window = {
    QtDesktop.content = () => everyui.ui.children += new Container
    // (as the launcher has it: `Platform.openWindow` opening in this process)
    Windows.openAt = (p, g) => {
      QtDesktop.opened(p, g)
      true
    }
    val w = QtDesktop.opened(path, at)
    pump()
    w
  }

  override def afterAll(): Unit = OnQtThread.run {
    Window.all.filterNot(_.number == 1).foreach(_.close())
    pump(200.0)
    QtDesktop.content = () => ()
  }

  "A window's geometry" should {
    "follow it as it moves, resizes and is maximised" in OnQtThread.run {
      val w = open("/g/moved")
      Abi.eui_window_place(root(w), 40, 50)
      Abi.eui_window(root(w), 500, 400, -1)
      until(5.0)(w.geometry().exists(g => g.x == 40 && g.y == 50 && g.width == 500 && g.height == 400)) shouldBe true
      geometry(w).maximized shouldBe false
      geometry(w).screen.nonEmpty shouldBe true
      Abi.eui_window_place(root(w), 70, 60)
      until(5.0)(w.geometry().exists(g => g.x == 70 && g.y == 60)) shouldBe true
      Abi.eui_window(root(w), 420, 300, -1)
      until(5.0)(w.geometry().exists(g => g.width == 420 && g.height == 300)) shouldBe true
      // maximised: said so, its size and place still the ones it goes back to
      Abi.eui_window_restore(root(w), 0, 0, 0, 0, 1, 0, "")
      until(5.0)(w.geometry().exists(_.maximized)) shouldBe true
      geometry(w).width shouldBe 420
      geometry(w).height shouldBe 300
      Abi.eui_window_restore(root(w), 0, 0, 0, 0, 0, 0, "")
      until(5.0)(w.geometry().exists(g => !g.maximized && g.width == 420)) shouldBe true
      w.close()
      pump(200.0)
    }

    "bring a session of windows back with their paths, sizes and places" in OnQtThread.run {
      val a = open("/g/a")
      Abi.eui_window_place(root(a), 30, 40)
      Abi.eui_window(root(a), 380, 260, -1)
      val b = open("/g/b")
      Abi.eui_window_place(root(b), 200, 150)
      Abi.eui_window(root(b), 300, 200, -1)
      Abi.eui_window_restore(root(b), 0, 0, 0, 0, 1, 0, "")
      until(5.0)(a.geometry().exists(_.width == 380) && b.geometry().exists(_.maximized)) shouldBe true
      // kept as the app would keep it, then every window closed
      val kept = Windows.session.filter(p => p._1 == "/g/a" || p._1 == "/g/b")
      kept.map(_._1) shouldBe List("/g/a", "/g/b")
      a.close()
      b.close()
      until(5.0)(!a.isOpen && !b.isOpen) shouldBe true
      // and brought back
      kept.foreach((path, at) => Platform.openWindow(path, at) shouldBe true)
      pump(200.0)
      val back = Window.all.filter(w => Set("/g/a", "/g/b").contains(w.within(Platform.path())))
      back.map(w => w.within(Platform.path())) shouldBe List("/g/a", "/g/b")
      until(5.0)(back.forall(_.geometry().nonEmpty)) shouldBe true
      back.map(geometry) shouldBe kept.map(_._2.get)
      back.foreach(_.close())
      pump(200.0)
    }

    "put a window whose screen is gone on the primary screen, held on it" in OnQtThread.run {
      val w = open("/g/gone", Some(WindowGeometry(5000, 4000, 400, 300, false, "a screen long gone")))
      until(5.0)(w.geometry().nonEmpty) shouldBe true
      val out = new Array[Int](4)
      Abi.eui_screen_area(-1, 0, out)
      val g = geometry(w)
      (g.width, g.height) shouldBe ((math.min(400, out(2)), math.min(300, out(3))))
      g.x should be >= out(0)
      g.y should be >= out(1)
      g.x + g.width should be <= out(0) + out(2)
      g.y + g.height should be <= out(1) + out(3)
      w.close()
      pump(200.0)
    }
  }
}
