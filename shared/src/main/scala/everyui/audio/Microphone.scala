package everyui.audio

import everyui.render.AudioAccess

/** The microphone, as 16-bit mono PCM chunks at the rate an app asks for (16 kHz for most speech to text), cut into
  * chunks of about `frames` samples (2048 at 16 kHz is 128 ms), each with its level for a meter. The platform records
  * at its own rate and it is resampled here. Everything is heard on the thread that draws.
  *
  * The web records through `getUserMedia` and an AudioWorklet, the desktop through Java Sound's `TargetDataLine`
  * (JavaFX) or Qt Multimedia (Qt),
  * Android through `AudioRecord`. A Roku and an Apple TV do not (`supported` is false, and a capture ends at once with
  * [[CaptureEnd.Unavailable]]).
  *
  * The first capture asks for the microphone where the platform asks (the browser's prompt, Android's RECORD_AUDIO,
  * which the app's manifest must declare); refused, it ends with [[CaptureEnd.Denied]]. `echoCancellation` asks the
  * platform to take out what the app itself is playing, for talking over a [[PcmPlayer]]: `getUserMedia`'s
  * echoCancellation (with its noise suppression and gain control), Android's VOICE_COMMUNICATION source and its
  * AcousticEchoCanceler. Java Sound has none, so on the JavaFX desktop it is the system's (a headset, or the sound
  * server's echo cancelling), and so it is on the Qt desktop unless the app asks for `desktopCanceller` too: PipeWire's
  * own canceller (Linux; not yet a Mac or Windows). That one takes the app's voice out nearly whole, and with it half
  * or more of what a person says while the voice is speaking, which is why it is asked for apart.
  * [[cancelsEcho]] says whether an echo can be cancelled here, and a capture's own `cancelsEcho` whether it is being: a
  * capture opens either way.
  *
  * {{{
  *   val capture = Microphone.capture(16000, 2048)(
  *     chunk => { meter @= chunk.level; transcriber.send(chunk.bytes) },
  *     why => if (why == CaptureEnd.Denied) Toast.show("The microphone is off"))
  *   ...
  *   capture.stop()
  * }}} */
object Microphone {
  /** Whether this platform can record from a microphone at all (whether one is plugged in is found on capturing). */
  def supported: Boolean = AudioAccess.capturable()

  /** Whether the platform can take what the speakers play out of a recording, so the person can be heard while the app
    * speaks and the app does not hear itself: the web where the browser does, Android where the device has an
    * AcousticEchoCanceler, the Qt desktop on Linux with PipeWire, its echo-cancel module and that module's WebRTC plugin
    * (for a capture that asks for `desktopCanceller`). False on the JavaFX desktop, a Mac, Windows and plain PulseAudio,
    * where a headset does it, and where nothing records. (0.1.107) */
  def cancelsEcho: Boolean = AudioAccess.cancelsEcho()

  /** Starts recording: `chunk` hears each chunk as it fills, and `ended` why it ended. `desktopCanceller` (0.1.107) has
    * the Qt desktop cancel the echo itself, where [[cancelsEcho]] says it can and `echoCancellation` is on; without it a
    * capture there is the microphone's own sound. Other platforms have no use for it. */
  def capture(sampleRate: Int = 16000, frames: Int = 2048, echoCancellation: Boolean = true,
              desktopCanceller: Boolean = false)
             (chunk: AudioChunk => Unit, ended: CaptureEnd => Unit): Capture = {
    val capture = new Capture(sampleRate, frames, chunk, ended)
    capture.begin(AudioAccess.capture(sampleRate, echoCancellation, desktopCanceller, capture.opened, capture.heard,
      capture.end))
    capture
  }
}
