package everyui.component

import everyui.network.OriginRefusal

/** What the player actually decoded, as it says, for an app's report of what played: the server that named the stream
  * knows only what it told the device to fetch. `audio` is the sound's format, its channels, rate and bitrate
  * ("audio/ac3 ch=6 hz=48000 br=384000"), `video` the picture's format and size ("video/avc 1920x1080"), each "none"
  * where the stream has none; `audioTracks` the languages it can be heard in, the one chosen marked `*`, a label in
  * brackets and one the device cannot play marked `!unsupported` ("en*,fr(Commentary)"); and `failure` the last error,
  * its code and every cause under it, with no address (an address carries a token). Each "" where the platform does
  * not say.
  *
  * `refusal` is why a video on one of `Network.origins`, or one whose playlist led to one, was refused, where that is
  * its error: the server's status (a 401 or a 403, its session over), a wrong key, a redirect, another origin, a path it
  * may not ask for (`MediaSupport.reaches`) or a file changed since it was opened. It was
  * asked for once and is not asked for again: the app opens a new source. `captionRefusal` is the same of its captions
  * alone, told as `captionerror`, the film playing on. None on a failure of any other kind. */
case class MediaDiagnostics(audio: String = "", video: String = "", audioTracks: String = "", failure: String = "",
                            refusal: Option[OriginRefusal] = None, captionRefusal: Option[OriginRefusal] = None)
