package everyui.voicepage

import everyui.audio.{CaptureEnd, Microphone, Pcm, PcmPlayer}
import org.scalajs.dom

/** The page webcheck's MicrophoneCheck drives: the microphone captured twice, one after the other, each until sound has
  * been heard in it, then a quiet tone played to its end through a `PcmPlayer`. It says on the console what came of
  * each: `[voice-page] capture <n> chunks=<n> samples=<n> level=<loudest>`, `[voice-page] ended <n> <why>`,
  * `[voice-page] drained`, and `[voice-page] done` last. */
object VoicePage {
  private def say(line: String): Unit = dom.console.log("[voice-page] " + line)

  // `n`th capture, stopped once it has had a few chunks and one with sound in it
  private def capture(n: Int)(next: () => Unit): Unit = {
    var chunks = 0
    var samples = 0
    var loudest = 0.0
    lazy val recording: everyui.audio.Capture = Microphone.capture(16000, 2048)(
      chunk => {
        chunks += 1
        samples += chunk.samples.length
        loudest = math.max(loudest, chunk.level)
        if (chunks >= 5 && loudest > 0.0) recording.stop()
      },
      why => {
        say("capture " + n + " chunks=" + chunks + " samples=" + samples + " level=" + loudest)
        say("ended " + n + " " + (why match {
          case CaptureEnd.Failed(words) => "Failed: " + words
          case other => other.toString
        }))
        next()
      })
    say("started " + n + " running=" + recording.running)
  }

  private def play(): Unit = {
    val player = new PcmPlayer(24000)
    player.drained.attach { _ =>
      say("drained")
      player.close()
      say("done")
    }
    player.play(Pcm.tone(440.0, 0.3, 24000, 0.05))
  }

  def main(args: Array[String]): Unit = capture(1)(() => capture(2)(() => play()))
}
