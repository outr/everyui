package everyui.qt

import everyui.component.{AudioPlayer, Component, MediaSupport, VideoView}
import everyui.media.{MediaTypes, PlayIn}
import everyui.render.Platform
import everyui.ui

/** `--demo=plays` (the Qt example only): whether what `Platform.canPlay` says of a player is so, for its check
  * (QtCanPlaySpec). Each of `--files=` (`<content type>=<path>`, by commas) is played from its start to its end in turn,
  * a sound in an AudioPlayer and the rest in a VideoView, at no volume but not muted: a muted player opens no output, and
  * Qt Multimedia then decodes none of the sound. Logs `plays <type> <file's name> said <canPlay> played <b> <why>` for
  * each: played where the player said `ready` and then `ended` and no `error`; and `plays done` after the last. */
object PlaysDemo {
  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#203040")
    next(Host.args.getOrElse("files", "").split(',').filter(_.contains('=')).toList)
  }

  private def next(files: List[String]): Unit = files match {
    case Nil => Platform.log("plays done")
    case file :: rest =>
      val kind = file.takeWhile(_ != '=')
      val path = java.nio.file.Paths.get(file.drop(kind.length + 1))
      val player: Component & MediaSupport = if (MediaTypes.isAudio(kind)) new AudioPlayer else {
        val video = new VideoView
        video.size.width @= 320.0
        video.size.height @= 240.0
        video
      }
      var ready = false
      var over = false
      def ended(how: String): Unit = if (!over) {
        over = true
        Platform.log("plays " + kind + " " + path.getFileName + " said " + Platform.canPlay(kind, PlayIn.VideoView) +
          " played " + (ready && how == "ended") + " " + how + " " + player.diagnostics)
        // (the player let go on a turn of its own, not as it tells its news)
        Platform.later(() => {
          ui.children -= player
          player.dispose()
          next(rest)
        })
      }
      player.events {
        case "ready" => ready = true
        case e @ ("ended" | "error") => ended(e)
        case _ => ()
      }
      player.volume @= 0.0
      ui.children += player
      player.source @= path.toUri.toString
  }
}
