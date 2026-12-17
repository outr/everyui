package everyui.qt

import everyui.Color
import everyui.component.{Container, Embed, WebView}
import everyui.render.Platform
import everyui.ui

/** `--demo=seethrough` (the Qt example only): web guests on translucent grounds over boxes of the app's own, for the
  * check of what shows through them (QtSeeThroughSpec). On the window's grey, a red box lies under two guests and a
  * green one under a third, each 260 by 480: a clear WebView (`clearAt`) whose page's ground is its blue at 70%, a white
  * square in its corner; an embed (`embedAt`, AirspaceDemo's site: magenta on its left 70%, clear on its right) whose
  * own ground is the same blue at 70%; and a WebView not drawn clear (`opaqueAt`) with the same page, on its own ground.
  * F9 puts a yellow box over the clear WebView (`coverAt`, 160 by 80) and F10 takes it away again. Logs `seethrough
  * clear loaded`, `seethrough opaque loaded`, `seethrough embed ready`, `seethrough covered` and `seethrough uncovered`. */
object SeeThroughDemo {
  /** Each guest's corner in the window. */
  val clearAt: (Double, Double) = (30.0, 100.0)
  val embedAt: (Double, Double) = (310.0, 100.0)
  val opaqueAt: (Double, Double) = (610.0, 100.0)
  val guestSize: (Double, Double) = (260.0, 480.0)
  /** The box F9 puts over the clear WebView: its corner and size. */
  val coverAt: (Double, Double, Double, Double) = (60.0, 300.0, 160.0, 80.0)

  /** The guests' blue, the alpha of their grounds, and what lies under them. */
  val blue: Color = Color.fromHex("#3070e0")
  val alpha: Double = 0.7
  val red: Color = Color.fromHex("#e02020")
  val green: Color = Color.fromHex("#20c040")
  val grey: Color = Color.fromHex("#808080")
  val yellow: Color = Color.fromHex("#ffd000")

  // the page: its ground the blue at `alpha`, once (on the root alone: given to body as well it was laid twice, 91%), a
  // white square 60 px across at 20, 20
  private def page: String = {
    val html = "<!doctype html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;height:100%;overflow:hidden}" +
      s"html{background:rgba(${blue.redInt},${blue.greenInt},${blue.blueInt},$alpha)}body{background:transparent}" +
      "div{position:absolute;left:20px;top:20px;width:60px;height:60px;background:white}</style></head><body><div></div>" +
      "</body></html>"
    "data:text/html;charset=utf-8," + html.replace("%", "%25").replace("#", "%23").replace(" ", "%20")
  }

  private def box(colour: Color, left: Double, top: Double, width: Double, height: Double): Container = {
    val b = new Container
    b.backgroundColor @= colour
    b.position.left @= left
    b.position.top @= top
    b.size.width @= width
    b.size.height @= height
    b
  }

  private def placed[C <: everyui.component.Component](c: C, at: (Double, Double)): C = {
    c.position.left @= at._1
    c.position.top @= at._2
    c.size.width @= guestSize._1
    c.size.height @= guestSize._2
    c
  }

  def run(): Unit = {
    ui.backgroundColor @= grey
    val clear = placed(new WebView("pageBridge"), clearAt)
    clear.clear @= true
    val opaque = placed(new WebView("pageBridge"), opaqueAt)
    val embed = placed(new Embed("airspace", AirspaceDemo.site), embedAt)
    embed.backgroundColor @= blue.withAlpha(alpha)
    embed.hear(said => if (said == "ready") Platform.log("seethrough embed ready"))
    clear.loaded.attach(on => if (on) Platform.log("seethrough clear loaded"))
    opaque.loaded.attach(on => if (on) Platform.log("seethrough opaque loaded"))
    val cover = box(yellow, coverAt._1, coverAt._2, coverAt._3, coverAt._4)
    cover.visible @= false
    ui.children ++= List(box(red, 20.0, 80.0, 560.0, 520.0), box(green, 600.0, 80.0, 280.0, 520.0), clear, embed, opaque,
      cover)
    everyui.keymap.Keymap.global.add("seethrough.cover", "Cover", everyui.keymap.Chord.parse("F9")) {
      cover.visible @= true
      Platform.log("seethrough covered")
    }
    everyui.keymap.Keymap.global.add("seethrough.uncover", "Uncover", everyui.keymap.Chord.parse("F10")) {
      cover.visible @= false
      Platform.log("seethrough uncovered")
    }
    if (!Platform.webViews()) Platform.log("seethrough none")
    else {
      clear.source @= page
      opaque.source @= page
    }
    Platform.log("seethrough up")
  }
}
