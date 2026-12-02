package everyui.event

import everyui.event.Key.*

/** The keys by name; apart from the enum, since the emitter does not carry an enum's companion. */
object Keys {
  /** The name of Enter typed as text rather than pressed (a Roku's phone app's Enter, ECP's `Enter`, where the remote's
    * OK is "Enter"): what is being typed into is done (`TextEntry.enter`); with nothing to type into, it is OK. */
  val TypedEnter: String = "\n"

  /** The key for a platform's name — the web's names, which every backend reports (`Platform.onKey`). */
  def of(name: String): Key =
    if (name == "Enter" || name == TypedEnter) Enter
    else if (name == "Escape") Escape
    else if (name == "Back" || name == "BrowserBack" || name == "GoBack" || name == "XF86Back") Back
    else if (name == "ArrowUp") ArrowUp
    else if (name == "ArrowDown") ArrowDown
    else if (name == "ArrowLeft") ArrowLeft
    else if (name == "ArrowRight") ArrowRight
    else if (name == "PageUp") PageUp
    else if (name == "PageDown") PageDown
    else if (name == "Tab") Tab
    else if (name == "Backspace") Backspace
    else if (name == " ") Space
    else if (name == "MediaPlay") MediaPlay
    else if (name == "MediaPause") MediaPause
    else if (name == "MediaPlayPause") MediaPlayPause
    else if (name == "MediaStop") MediaStop
    else if (name == "MediaRewind") MediaRewind
    else if (name == "MediaFastForward") MediaFastForward
    else if (name == "MediaReplay") MediaReplay
    else if (name == "MediaTrackNext") MediaTrackNext
    else if (name == "MediaTrackPrevious") MediaTrackPrevious
    else if (name == "ContextMenu") ContextMenu
    else if (name == "Home") Home
    else if (name == "End") End
    else if (name == "Delete") Delete
    else if (name.length == 2 || name.length == 3) function(name)
    else Other

  // F1 to F12 by name, any other name Other
  private def function(name: String): Key =
    if (name == "F1") F1 else if (name == "F2") F2 else if (name == "F3") F3 else if (name == "F4") F4
    else if (name == "F5") F5 else if (name == "F6") F6 else if (name == "F7") F7 else if (name == "F8") F8
    else if (name == "F9") F9 else if (name == "F10") F10 else if (name == "F11") F11 else if (name == "F12") F12
    else Other

  def isArrow(key: Key): Boolean = key == ArrowUp || key == ArrowDown || key == ArrowLeft || key == ArrowRight

  /** A remote's own transport keys, which mean what they say wherever the focus happens to be: Play plays, even
    * with a button under the focus and a menu open over it. */
  def isMedia(key: Key): Boolean = key == MediaPlay || key == MediaPause || key == MediaPlayPause ||
    key == MediaStop || key == MediaRewind || key == MediaFastForward || key == MediaReplay
}
