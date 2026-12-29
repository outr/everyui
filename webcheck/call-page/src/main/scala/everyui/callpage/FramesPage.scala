package everyui.callpage

import everyui.component.{Container, InputView, WebView}
import everyui.render.Platform
import everyui.ui

/** `?case=frames` on the call page, for webcheck's FrameFocusCheck: a field over two sandboxed pages side by side, `a`
  * and `b`, which say the keys they hear. Logs `frames focused <a|b|none>` as the page that has the keyboard changes
  * (`WebView.focusedPage`), `frames <a|b> <words>` for what each page says, and `frames page ready` once both have. The
  * key `h` in a page hides its view and `x` takes it apart; `g` in the field gives `a` the keyboard
  * (`WebView.focusPage`), as a press on the box at the right of it does, logging `frames gave <true|false>`. */
object FramesPage {
  private val html: String = "<body>A page<script>addEventListener('keydown',function(e){" +
    "parent.postMessage('key '+e.key,'*')});parent.postMessage('ready','*')</script></body>"

  def run(): Unit = {
    val field = new InputView()
    field.position.left @= 20.0
    field.position.top @= 20.0
    field.size.width @= 400.0
    field.size.height @= 40.0
    var ready = 0
    val views = List("a", "b").zipWithIndex.map { (name, i) =>
      val view = new WebView("pageBridge")
      view.position.left @= 20.0 + i * 320.0
      view.position.top @= 100.0
      view.size.width @= 300.0
      view.size.height @= 200.0
      view.sandbox @= Some(Set("allow-scripts"))
      view.hearSandboxed { words =>
        Platform.log("frames " + name + " " + words)
        if (words == "ready") {
          ready += 1
          if (ready == 2) Platform.log("frames page ready")
        }
        else if (words == "key h") view.visible @= false
        else if (words == "key x") view.dispose()
      }
      view.source @= "data:text/html;charset=utf-8," + scala.scalajs.js.URIUtils.encodeURIComponent(html)
      name -> view
    }
    WebView.focusedPage.attach(page =>
      Platform.log("frames focused " + page.flatMap(p => views.find(_._2 eq p)).map(_._1).getOrElse("none")))
    def give(): Unit = Platform.log("frames gave " + views.head._2.focusPage())
    field.text.attach(words => if (words.endsWith("g")) give())
    val button = new Container
    button.position.left @= 440.0
    button.position.top @= 20.0
    button.size.width @= 100.0
    button.size.height @= 40.0
    button.backgroundColor @= everyui.Color.fromHex("#406080")
    button.event.click.attach(_ => give())
    ui.children += button
    ui.children += field
    views.foreach(v => ui.children += v._2)
  }
}
