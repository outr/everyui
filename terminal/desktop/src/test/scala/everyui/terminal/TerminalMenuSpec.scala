package everyui.terminal

import everyui.component.Modal
import everyui.component.types.PasteAction
import everyui.render.Host
import everyui.seam.{Action, ActionProvider}
import everyui.ui
import javafx.scene.Node
import javafx.scene.web.WebView

/** A terminal's context menu in JavaFX's web view: a secondary click in the page (its `contextmenu`, as a right-click
  * fires it) heard as `onSecondary` with its point and the selection, and EveryUI's own Menu opened there with Copy,
  * Paste, Select all and Clear (Copy only with a selection); Copy onto the platform's clipboard, Paste from it through
  * the `pasted` hook, as is the keys' paste once the hook is set; and its entries a seam: the app's added among them,
  * EveryUI's taken away, and no menu with none left, the click still heard. */
class TerminalMenuSpec extends TerminalFxSpec {
  private def webView(node: Node): Option[WebView] = node match {
    case w: WebView => Some(w)
    case p: javafx.scene.Parent => p.getChildrenUnmodifiable.toArray.iterator.map(n => webView(n.asInstanceOf[Node])).collectFirst { case Some(w) => w }
    case _ => None
  }

  private def script(view: WebView, js: String): Any = view.getEngine.executeScript(js)

  // a right-click's contextmenu at the page's point, as the engine fires it
  private def secondary(view: WebView, x: Int, y: Int): Unit = fx(script(view,
    s"document.elementFromPoint($x, $y).dispatchEvent(new MouseEvent('contextmenu', {bubbles: true, cancelable: true, clientX: $x, clientY: $y, button: 2}))"))

  private def labels(t: Terminal, s: TerminalSecondary): List[String] =
    t.menuActions.menu(s).filterNot(_.separator).map(e => e.label + (if (e.enabled) "" else " (off)"))

  "A terminal's context menu" should {
    "open at a secondary click, copy and paste through the clipboard, and be a seam" in {
      val heard = new scala.collection.mutable.ArrayBuffer[TerminalSecondary]
      val sent = new StringBuilder
      val t = fx {
        val t = new Terminal()
        t.position.left @= 50.0
        t.position.top @= 40.0
        t.size.width @= 800.0
        t.size.height @= 480.0
        t.onSecondary.attach(s => heard += s)
        t.onInput.attach(d => sent.append(d))
        ui.children += t
        t
      }
      withClue("the terminal was made: ") { eventually(60.0)(t.ready()) shouldBe true }
      val view = fx(webView(Host.root)).get
      fx(t.write("hello world\r\n"))
      Thread.sleep(300L)

      // no selection: Copy is there, out of use
      secondary(view, 100, 30)
      eventually(5.0)(heard.nonEmpty) shouldBe true
      val first = heard.head
      (first.x, first.y, first.finger, first.selection) shouldBe ((100.0, 30.0, false, None))
      eventually(2.0)(Modal.showing) shouldBe true
      fx(labels(t, first)) shouldBe List("Copy (off)", "Paste", "Select all", "Clear")
      fx(Modal.close())
      eventually(2.0)(!Modal.showing) shouldBe true

      // with a selection, Copy puts it on the clipboard
      fx(t.selectAll())
      eventually(5.0)(t.selection().exists(_.contains("hello world"))) shouldBe true
      secondary(view, 120, 40)
      eventually(5.0)(heard.size == 2) shouldBe true
      heard(1).selection.exists(_.contains("hello world")) shouldBe true
      fx(labels(t, heard(1))).head shouldBe "Copy"
      val clipboard = fx(javafx.scene.input.Clipboard.getSystemClipboard)
      val before = fx(Option(clipboard.getString))
      try {
        fx(t.menuActions(heard(1)).find(_.id == "terminal.copy").get.perform())
        eventually(5.0)(Option(clipboard.getString).exists(_.contains("hello world"))) shouldBe true
        fx(Modal.close())

        // Paste: the clipboard's words, through the hook
        fx {
          everyui.render.Platform.copyText("pasted words")
          t.pasted @= Some(words => PasteAction.InsertText(words.toUpperCase))
        }
        fx(t.menuActions(heard(1)).find(_.id == "terminal.paste").get.perform())
        eventually(5.0)(sent.toString.contains("PASTED WORDS")) shouldBe true
        // the keys' paste, offered to the hook the same way, the engine sending nothing of its own
        sent.clear()
        fx(script(view, "(function () { var d = new DataTransfer(); d.setData('text/plain', 'keyed words'); " +
          "Object.values(terminalBridge.terminals)[0].term.textarea.dispatchEvent(new ClipboardEvent('paste', " +
          "{clipboardData: d, bubbles: true, cancelable: true})); })()"))
        eventually(5.0)(sent.toString == "KEYED WORDS") shouldBe true
      } finally fx(before.foreach(text => everyui.render.Platform.copyText(text)))

      // the app's entry among EveryUI's, then alone, then none: no menu, the click still heard
      val remove = fx(Terminal.menuActions.add(ActionProvider("spec", _ => List(Action.now("spec.open", "Open here")(() => ())))))
      try {
        fx(labels(t, heard(1))) shouldBe List("Copy", "Paste", "Select all", "Clear", "Open here")
        fx(t.menuActions.remove("terminal"))
        fx(labels(t, heard(1))) shouldBe List("Open here")
        fx(t.menuActions.remove("spec"))
        secondary(view, 140, 50)
        eventually(5.0)(heard.size == 3) shouldBe true
        Thread.sleep(300L)
        fx(Modal.showing) shouldBe false
      } finally fx(remove())

      fx(t.dispose())
    }
  }
}
