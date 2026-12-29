package everyui.component

import everyui.render.RenderNode
import everyui.{FxSpec, ui}
import javafx.scene.layout.Pane

/** Which WebView's page has the keyboard (`WebView.focusedPage`, `pageFocused`), the same on every platform: the one
  * whose engine says so while it is on the screen, and none held on to that is hidden, out of the window or taken apart.
  * The engine is a node the spec tells whether its page has it. And the page given it by the app (`focusPage`): at once,
  * or once it is on the screen and loaded, unless the person has gone elsewhere meanwhile. */
class WebViewFocusedSpec extends FxSpec {
  /** A node whose engine's page takes the keyboard or loses it as it is told to (`keyboard`), or is given it
    * (`asked`, each time in order), and loads as it is told to (`load`) where it `loads`. */
  private class Engine(loads: Boolean = false) extends RenderNode(new Pane) {
    private var has: Boolean = false
    private var tell: () => Unit = () => ()
    var asked: List[Boolean] = Nil
    var load: () => Unit = () => ()
    override def webReportsLoads(): Boolean = loads
    override def onWebLoaded(f: () => Unit): Unit = load = f
    override def webTakesFocus(): Boolean = true
    override def focusWeb(on: Boolean): Unit = {
      asked = asked :+ on
      if (has != on) keyboard(on)
    }
    override def onWebFocus(f: () => Unit): Unit = tell = f
    override def webHasFocus(): Boolean = has
    def keyboard(on: Boolean): Unit = {
      has = on
      tell()
    }
  }

  // `n` views in the window, each with its engine, and `f` of them; the window cleared after, and nothing left focused
  private def shown(n: Int, loads: Boolean = false)(f: List[(WebView, Engine)] => Unit): Unit = {
    val views = fx {
      ui.children.clear()
      List.fill(n) {
        val node = new Engine(loads)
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
      fx(view.focusPage()) shouldBe false
      fx(view.dispose())
    }
  }

  "WebView.focusPage" should {
    "give the page the keyboard, a field of the app's letting go of it, and again as often as it is asked" in shown(1) { views =>
      val (view, node) = views.head
      val field = fx {
        val f = new TextInput("Name")
        ui.children += f
        f.focus()
        f
      }
      fx(field.focused()) shouldBe true
      fx(view.focusPage()) shouldBe true
      focused(Some(view))
      fx(field.focused()) shouldBe false
      fx(field.editing()) shouldBe false
      fx(view.focusPage()) shouldBe true
      focused(Some(view))
      node.asked shouldBe List(true, true)
      // and the app's again as its focus goes to something
      fx(field.focus())
      focused(None)
      fx(field.focused()) shouldBe true
      node.asked shouldBe List(true, true, false)
    }

    "wait for its page to load, a field typed in keeping the keyboard until then" in shown(1, loads = true) { views =>
      val (view, node) = views.head
      val field = fx {
        val f = new TextInput("Name")
        ui.children += f
        f.focus()
        f
      }
      fx(view.focusPage()) shouldBe true
      fx(view.source @= "https://example.com/slow")
      node.asked shouldBe Nil
      fx(field.focused()) shouldBe true
      fx(node.load())
      focused(Some(view))
      fx(field.focused()) shouldBe false
    }

    "give up as the field that has the app's focus already is clicked" in shown(1, loads = true) { views =>
      val (view, node) = views.head
      val field = fx {
        val f = new TextInput("Name")
        ui.children += f
        f.focus()
        f
      }
      fx(view.focusPage()) shouldBe true
      fx(everyui.focus.Focus.clicked(field, takes = true))
      fx(node.load())
      node.asked shouldBe Nil
      fx(field.focused()) shouldBe true
    }

    "wait for the view to be on the screen" in shown(1) { views =>
      val (view, node) = views.head
      fx(view.visible @= false)
      fx(view.focusPage()) shouldBe true
      node.asked shouldBe Nil
      fx(view.visible @= true)
      // (given on a turn of its own, this one after it)
      fx(())
      focused(Some(view))
    }

    "give up as something else is focused, another page has it or is asked for it, or the view is hidden" in
      shown(2, loads = true) { views =>
        val List((a, first), (b, second)) = views: @unchecked
        val field = fx {
          val f = new TextInput("Name")
          ui.children += f
          f
        }
        fx(a.focusPage()) shouldBe true
        fx(field.focus())
        fx(first.load())
        first.asked shouldBe Nil
        fx(field.focused()) shouldBe true

        fx(a.source @= "https://example.com/again")
        fx(a.focusPage()) shouldBe true
        fx(second.keyboard(true))
        fx(first.load())
        first.asked shouldBe Nil
        focused(Some(b))
        fx(second.keyboard(false))

        fx(a.source @= "https://example.com/more")
        fx(a.focusPage()) shouldBe true
        fx(b.focusPage()) shouldBe true
        fx(first.load())
        first.asked shouldBe Nil
        fx(second.load())
        focused(Some(b))
        fx(second.keyboard(false))
      }

    "do nothing once the view is taken apart" in shown(1, loads = true) { views =>
      val (view, node) = views.head
      fx(view.focusPage()) shouldBe true
      fx(view.dispose())
      fx(node.load())
      node.asked shouldBe Nil
      fx(view.focusPage()) shouldBe false
    }
  }
}
