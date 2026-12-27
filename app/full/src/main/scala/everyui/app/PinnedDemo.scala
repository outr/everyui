package everyui.app

import everyui.component.{ImageView, VideoView}
import everyui.image.PictureLoad
import everyui.network.{HttpCall, Network, OriginRefusal, PinnedOrigin}
import everyui.render.Platform
import everyui.ui
import reactify.*

/** A server held to a key (`Network.origins`): `origin=` (`https://192.168.1.20:8443`), its `key=` and the `auth=` sent
  * to it as its Authorization, with a call made to it (`call=<path>`, `/`, again each
  * `every=` seconds), a picture (`picture=`) and a video (`video=`)
  * shown from it, each an address or a path on the origin. `fresh=` is what its hook answers a 401 with (none: the 401
  * stands), and `session=` the video's own Authorization; `reach=` is what the
  * paths the video may ask for begin with, and `retries=false` has it ask once. `strict=true` holds its certificate to
  * more than its key. Logs `pinned: call <status>`, `pinned: picture ok` or `failed <why>`, and
  * `pinned: video <event>`. */
object PinnedDemo {
  def run(): Unit = {
    val origin = Platform.launchArg("origin")
    val auth = Platform.launchArg("auth")
    val fresh = Platform.launchArg("fresh")
    def on(address: String): String = if (address.startsWith("/")) origin + address else address
    def authorization(value: String): List[(String, String)] =
      if (value.isEmpty) Nil else List("Authorization" -> value)
    Platform.log("pinned: pins " + Network.pins.toString)
    Network.origins @= List(PinnedOrigin(origin, keys = List(Platform.launchArg("key")),
      headers = () => authorization(auth), refreshed = answer => {
        Platform.log("pinned: asked for new headers")
        answer(if (fresh.isEmpty) None else Some(authorization(fresh)))
      }, strict = Platform.launchArg("strict") == "true"))
    val path = Platform.launchArg("call")
    def call(): Unit = {
      Network.http(HttpCall("GET", on(if (path.isEmpty) "/" else path), timeout = 15.0)).map { r =>
        Platform.log("pinned: call " + r.status.toString)
      }.handleError { t =>
        Platform.log("pinned: call failed " + t.getMessage)
        rapid.Task.unit
      }.start()
      Platform.launchArg("every").toDoubleOption.foreach(seconds => Platform.after(seconds, () => call()))
    }
    call()
    if (Platform.launchArg("picture").nonEmpty) picture(on(Platform.launchArg("picture")))
    if (Platform.launchArg("video").nonEmpty) video(on(Platform.launchArg("video")), Platform.launchArg("session"))
  }

  private def picture(address: String): Unit = {
    val view = new ImageView
    view.sizedByPicture @= false
    view.position.left @= 40.0
    view.position.top @= 60.0
    view.size.width @= 240.0
    view.size.height @= 136.0
    ui.children += view
    val load = new PictureLoad(view, came => {
      view.image @= came
      Platform.log("pinned: picture ok")
    })
    load.failed.attach { failed =>
      if (failed) Platform.log("pinned: picture failed " +
        PictureLoad.whyOf(address).map(w => OriginRefusal.words(w)).getOrElse("not reached"))
    }
    load.load(address)
  }

  private def video(address: String, session: String): Unit = {
    val view = new VideoView
    view.muted @= true
    view.position.left @= 40.0
    view.position.top @= 220.0
    view.size.width @= 320.0
    view.size.height @= 180.0
    view.events { said =>
      val told = view.diagnostics
      val why = told.refusal.orElse(told.captionRefusal).map(w => " (" + OriginRefusal.words(w) + ")").getOrElse("")
      Platform.log("pinned: video " + said + why)
    }
    if (session.nonEmpty) view.headers @= Map("Authorization" -> session)
    val reach = Platform.launchArg("reach")
    if (reach.nonEmpty) view.reaches @= Some(path => path.startsWith(reach))
    if (Platform.launchArg("retries") == "false") view.retries @= false
    ui.children += view
    view.source @= address
  }
}
