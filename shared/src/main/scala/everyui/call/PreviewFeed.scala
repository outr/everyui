package everyui.call

/** What an engine's [[PreviewMedia]] tells the [[CallPreview]] it opens devices for: the device a track opened, how
  * loud the microphone hears the room, and a device lost by itself (taken out, or stopped by the system). Told on the
  * thread that draws. */
final class PreviewFeed private[call] (preview: CallPreview) {
  /** The track of `kind` opened the device `id`, called `label` (as its live track gives them; "" where it gives none):
    * told before its opening is answered, so `MediaDevices` lists it as it goes live, whatever the platform's own list
    * said (read before the person let it). */
  def opened(kind: DeviceKind, id: String, label: String): Unit = preview.opened(kind, id, label)

  /** The open microphone hears this loud now, from 0 (silence) to 1. */
  def level(level: Double): Unit = preview.heard(level)

  /** The open device of `kind` is gone, for `why` (unplugged: `MediaRefusal.NoDevice`). */
  def lost(kind: DeviceKind, why: MediaRefusal): Unit = preview.lost(kind, why)
}
