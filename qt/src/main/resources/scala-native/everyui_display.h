// The window system going away under the app (everyui_display.cpp): what the layer asks of it. Not part of the ABI
// (everyui.h).
#ifndef EVERYUI_DISPLAY_H
#define EVERYUI_DISPLAY_H

namespace eui {
// the status the process ends with where its window system went away: Qt's Wayland platform's own (`_exit(-1)`), which
// the layer cannot change, so an X server's going away ends the same
constexpr int DisplayGoneStatus = 255;

// before Qt's application is made: Qt's Wayland platform asked not to reconnect where its compositor goes away (what the
// environment asks, QT_WAYLAND_RECONNECT, kept for the processes the app starts), so it ends as it does without
void euiBeforeApp();
// the X server's going away heard wherever it is first heard, on the xcb platform (else nothing): Xlib's handlers set,
// once Qt's application is made
void euiWatchDisplay();
// Qt's loop over: where it ended because the X server went away (xcb's connection broken), the process ends here, Qt
// left as it is
void euiDisplayCheck();
// eui_test_display_lost: Qt's connection shut under it, and Xlib asked a round trip on a thread of its own
void euiTestDisplayLost();
}  // namespace eui

#endif
