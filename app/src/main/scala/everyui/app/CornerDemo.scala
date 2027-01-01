package everyui.app

import everyui.component.{AudioPlayer, Backdrop, Button, Component, NowPlaying, TextView, VideoView}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** What an Apple device plays with AVPlayer beside VLC (swift/runtime/PlayRuntime.swift), a `part` at a time:
  *
  *  - `corner` (the first): the video `src` with a button that sends it to a corner of the screen (`Platform.toCorner`)
  *    and one that leaves its screen and comes back; `auto=1` sends it three seconds in. Its `corner`, `cornerback` and
  *    `cornerclosed` are logged as they are heard.
  *  - `spectrum`: the sound `src`, muted (`loud=1` to hear it), with its bands drawn.
  *  - `silent`: a backdrop's video `src`, round and round, which takes no sound from what else plays.
  *  - `clip`: the video `src`, a file of a server's, kept on the device (`keepClip`) and opened again after ten seconds.
  *  - `servers`: the media servers of the local network, looked for as the button is pressed (`auto=1`: at once).
  *
  * `src` is `media/test.mp4`, and `media/test.m4a` for the spectrum, in the app's bundle unless it is given. Each part
  * logs `corner <part> ok`, or `corner <part> failed` and why. */
object CornerDemo {
  private def arg(name: String, otherwise: String): String = {
    val named = Platform.launchArg(name)
    if (named.nonEmpty) named else otherwise
  }
  private val auto: Boolean = Platform.launchArg("auto") == "1"

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    arg("part", "corner") match {
      case "spectrum" => spectrum()
      case "silent" => silent()
      case "clip" => clip()
      case "servers" => servers()
      case _ => corner()
    }
  }

  private def ok(part: String): Unit = Platform.log("corner " + part + " ok")
  private def failed(part: String, why: String): Unit = Platform.log("corner " + part + " failed: " + why)

  private def under(c: Component, top: Double): Component = {
    c.position.left @= 24.0
    c.position.top @= top
    c
  }

  private def corner(): Unit = {
    val video = new VideoView
    video.position.left @= 24.0
    video.position.top @= 200.0
    video.size.width := math.min(960.0, ui.size.width() - 48.0)
    video.size.height := video.size.width() * 9.0 / 16.0
    video.nowPlaying @= NowPlaying("In a corner", "EveryUI", "Test media")
    val heard = Var("nothing yet")
    def send(): Unit = {
      Platform.log("corner possible " + Platform.corners().toString)
      if (!Platform.toCorner()) failed("corner", "this platform, or what plays, does not go there")
    }
    video.events { e =>
      heard @= e
      Platform.log("corner heard " + e + " at " + video.playhead().toString)
      if (e == "ready" && auto) Platform.after(3.0, () => send())
      if (e == "corner") ok("corner")
      if (e == "cornererror") failed("corner", "it could not go")
      if (e == "cornerback" && !ui.children().contains(video)) ui.children += video
    }
    val go = new Button("To the corner", () => send())
    val leave = new Button("Leave its screen, or come back",
      () => if (ui.children().contains(video)) ui.children -= video else ui.children += video)
    val said = TextView.bound("Heard: " + heard(), 16.0, Theme.text())
    ui.children ++= List(under(go, 48.0), under(leave, 104.0), under(said, 164.0), video)
    video.source @= arg("src", "media/test.mp4")
  }

  private def spectrum(): Unit = {
    val player = new AudioPlayer
    val said = TextView.bound(if (player.bands().isEmpty) "No bands yet"
      else player.bands().map(b => math.round(b * 9.0).toString).mkString(" "), 20.0, Theme.text())
    ui.children ++= List[Component](player, under(said, 120.0))
    player.spectrum @= true
    player.muted @= Platform.launchArg("loud") != "1"
    player.loop @= true
    player.events(e => Platform.log("corner heard " + e))
    val done = Var(false)
    player.bands.attach(b => if (!done() && b.exists(_ > 0.05)) {
      done @= true
      if (b.size == 24) ok("spectrum") else failed("spectrum", b.size.toString + " bands")
    })
    player.source @= arg("src", "media/test.m4a")
    Platform.after(15.0, () => if (!done()) failed("spectrum", "nothing heard in 15 s (a stream's is never heard)"))
  }

  private def silent(): Unit = {
    val back = new Backdrop
    back.size.width := ui.size.width()
    back.size.height := ui.size.height()
    back.videoShown.attach(on => if (on) ok("silent"))
    back.videoFailed.attach(f => if (f) failed("silent", "the video did not play"))
    ui.children += back
    back.videoSource @= arg("src", "media/test.mp4")
  }

  private def clip(): Unit = {
    val source = arg("src", "")
    val video = new VideoView
    video.size.width := ui.size.width()
    video.size.height := ui.size.height()
    video.muted @= true
    video.keepClip @= true
    val times = Var(0)
    video.events { e =>
      Platform.log("corner heard " + e)
      if (e == "ready") {
        times @= times() + 1
        // ("a clip kept" is logged between the two; with the network off by then, the second is the device's own)
        if (times() == 2) ok("clip")
        else Platform.after(10.0, () => video.open(source, 0.0))
      }
      if (e == "error") failed("clip", video.diagnostics.failure)
    }
    ui.children += video
    if (source.isEmpty) failed("clip", "it takes a src= on a server") else video.source @= source
  }

  private def servers(): Unit = {
    val said = Var("Not looked for yet")
    def look(): Unit = {
      said @= "Looking"
      Platform.findMediaServers(5.0, found => {
        said @= (if (found.isEmpty) "None found" else found.map(s => s.kind + ": " + s.name).mkString("\n"))
        if (found.isEmpty) failed("servers", "none answered") else ok("servers")
      })
    }
    ui.children ++= List(under(new Button("Look for media servers", () => look()), 48.0),
      under(TextView.bound(said(), 18.0, Theme.text()), 120.0))
    if (auto) look()
  }
}
