package everyui.event

/** A key, by what it does rather than what the platform calls it: every remote's OK is `Enter`, and its back button
  * (Android's Back, the Roku's back, the Siri Remote's Menu, a TV browser's GoBack, a mouse's back button) is `Back`,
  * which returns to the previous screen; `Escape` is the keyboard's. A key with no name here is `Other`, and the event
  * still carries the platform's name.
  *
  * A mouse's back button is named "BrowserBack" (Back) and its forward button "BrowserForward" (Other), on the web, the
  * desktop and Android, over an embed too: a keymap binds them by name (`Chord("BrowserBack")`), and the back button
  * no chord takes is Back.
  *
  * Home, End, Delete and the function keys F1 to F12 are keys of their own; a key matched by name (`Chord("Home")`)
  * is matched the same either way. */
enum Key {
  case Enter, Escape, Back, ArrowUp, ArrowDown, ArrowLeft, ArrowRight, PageUp, PageDown, Tab, Backspace, Space,
    MediaPlay, MediaPause, MediaPlayPause, MediaStop, MediaRewind, MediaFastForward, MediaReplay, MediaTrackNext,
    MediaTrackPrevious, ContextMenu, Home, End, Delete, F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12, Other
}
