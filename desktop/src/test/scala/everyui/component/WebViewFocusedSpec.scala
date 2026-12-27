package everyui.component

import everyui.render.RenderNode
import everyui.{FxSpec, ui}
import javafx.scene.layout.Pane

/** Which WebView's page has the keyboard (`WebView.focusedPage`, `pageFocused`), the same on every platform: the one
  * whose engine says so while it is on the screen, and none held on to that is hidden, out of the window or taken apart.
  * The engine is a node the spec tells whether its page has it. */
class WebViewFocusedSpec extends FxSpec {
  /** A node whose engine's page takes the keyboard or loses it as it is told to (`keyboard`). */
  private class Engine extends RenderNode(new Pane) {
    private var has: Boolean = false
    private var tell: () => Unit = () => ()
    override def onWebFocus(f: () => Unit): Unit = tell = f
    override def webHasFocus(): Boolean = has
    def keyboard(on: Boolean): Unit = {
      has = on
      tell()
    }
  }

  // `n` views in the window, each with its engine, and `f` of them; the window cleared after, and nothing left focused
  private def shown(n: Int)(f: List[(WebView, Engine)] => Unit): Unit = {
    val views = fx {
      ui.children.clear()
      List.fill(n) {
        val node = new Engine
        val view = new WebView("bridge", node)
        ui.children += view
        (view, node)
      }
    }
    try f(views)
    finally fx {
      views.foreach(_._1.dispose())
      ui.children.clear()
    }
    fx(WebView.focusedPage()) shouldBe None
  }

  private def focused(view: Option[WebView]): Unit = {
    fx(WebView.focusedPage()).map(System.identityHashCode) shouldBe view.map(System.identityHashCode)
    view.foreach(v => fx(v.pageFocused()) shouldBe true)
  }

  "WebView.focusedPage" should {
    "be the view whose page has the keyboard, and none once it has not" in shown(1) { views =>
      val (view, node) = views.head
      focused(None)
      fx(view.pageFocused()) shouldBe false
      fx(node.keyboard(true))
      focused(Some(view))
      fx(node.keyboard(false))
      focused(None)
      fx(view.pageFocused()) shouldBe false
    }

    "go from one page to another, whichever of the two is told first" in shown(2) { views =>
      val List((a, first), (b, second)) = views: @unchecked
      fx(first.keyboard(true))
      fx(second.keyboard(true))
      focused(Some(b))
      fx(a.pageFocused()) shouldBe false
      fx(first.keyboard(false))
      focused(Some(b))
      fx(second.keyboard(false))
      focused(None)
      fx(first.keyboard(true))
      focused(Some(a))
    }

    "be none while the view is hidden, and it again as it shows with its page still focused" in shown(1) { views =>
      val (view, node) = views.head
      fx(node.keyboard(true))
      fx(view.visible @= false)
      focused(None)
      fx(view.visible @= true)
      focused(Some(view))
      fx(view.visible @= false)
      fx(node.keyboard(false))
      fx(view.visible @= true)
      focused(None)
    }

    "hold no view taken out of the window or apart" in shown(2) { views =>
      val List((a, first), (b, second)) = views: @unchecked
      fx(first.keyboard(true))
      fx(ui.children -= a)
      focused(None)
      fx(second.keyboard(true))
      focused(Some(b))
      fx(b.dispose())
      focused(None)
      fx(b.pageFocused()) shouldBe false
      fx(second.keyboard(true))
      focused(None)
    }

    "hold no view what hears of it takes apart at once" in shown(1) { views =>
      val (view, node) = views.head
      val heard = fx(view.pageFocused.attach(on => if (on) view.dispose()))
      fx(node.keyboard(true))
      focused(None)
      fx(view.pageFocused.reactions -= heard)
    }

    "leave EveryUI's own focus, and the view's, as they were" in shown(1) { views =>
      val (view, node) = views.head
      val before = fx(everyui.focus.Focus.focused())
      fx(node.keyboard(true))
      fx(everyui.focus.Focus.focused()) shouldBe before
      fx(view.focused()) shouldBe false
    }

    "be none where no engine shows a page" in {
      val view = fx(new WebView("bridge"))
      fx(view.source @= "page.html")
      focused(None)
      fx(view.pageFocused()) shouldBe false
      fx(view.dispose())
    }
  }
}
