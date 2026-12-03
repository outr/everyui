// The window system going away under the app (DESIGN.md: "The window system going away"). Where the X server goes away
// (an X session ending, Xwayland stopped, the server killed), Qt's xcb platform hears it on its connection and ends its
// loop with xcb's error, but Xlib, which Qt's platform and the GL beneath it (Mesa's GLX, a driver's) share the
// connection through, hears it first wherever a call of its own fails: on Qt Quick's render thread as it swaps a frame,
// on Qt's thread as the loop's end lets a window's GL go. Xlib's handler then calls C's `exit(1)` from inside the call,
// and C++ let Qt's statics go with the application up and its threads still drawing: a SIGSEGV in QThreadStorage's
// cleanup or the GL driver's teardown, an hs_err on the JVM. Neither the layer's exit (everyui_exit.cpp: libX11 calls
// libc's own `exit`, which no wrap reaches) nor the JVM's guard saw it. Nothing of Qt's can be let go once its server is
// gone (its windows' and GL's teardown asks the server again), so the process ends where it is first heard, at once,
// with a line saying so and DisplayGoneStatus, as Qt's Wayland platform ends where its compositor goes away
// (`_exit(-1)`; asked not to reconnect, which crashed: euiBeforeApp): the program's shutdown hooks do not run (they
// did not before either: C's exit runs none of the JVM's, and on Scala Native Qt's statics went first).
#include "everyui_display.h"

#include <QGuiApplication>
#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <dlfcn.h>
#include <sys/socket.h>
#include <thread>
#include <unistd.h>

#if defined(__linux__) && QT_CONFIG(xcb)
#define EVERYUI_DISPLAY_X 1
#endif

namespace {
// what the environment asked of Qt's Wayland platform (QT_WAYLAND_RECONNECT), put back once Qt has read it
QByteArray reconnect;
bool reconnectAsked = false;

#ifdef EVERYUI_DISPLAY_X
// Xlib's and xcb's, by name: the layer links neither (Qt's xcb platform loads them)
using IOErrorHandler = int (*)(void *);
using IOErrorExitHandler = void (*)(void *, void *);
using SetIOErrorHandler = IOErrorHandler (*)(IOErrorHandler);
using SetIOErrorExitHandler = void (*)(void *, IOErrorExitHandler, void *);
using DisplayString = char *(*)(void *);
using ConnectionHasError = int (*)(xcb_connection_t *);

void *qtDisplay = nullptr;   // Qt's own (Xlib's Display), whose exit handler is the layer's where libX11 has it
bool exitHandled = false;
DisplayString displayString = nullptr;
std::atomic<bool> said{false};

[[noreturn]] void gone(void *display) {
  const char *name = display && displayString ? displayString(display) : getenv("DISPLAY");
  if (!said.exchange(true))
    fprintf(stderr, "[everyui] the window system went away (the connection to the X server %s broke): the app ends "
            "(status %d), nothing of Qt's let go\n", name ? name : "", eui::DisplayGoneStatus);
  fflush(nullptr);
  _exit(eui::DisplayGoneStatus);
}

// Xlib's fatal IO error, on whichever thread's call failed, for any display of the process's (Qt's, or one another
// library opened): Qt's own handed on to its exit handler (libX11 1.7 on: it is called next), any other ended here
// (Xlib's own handler would call C's exit, and before 1.7 so would Xlib once this returned)
int ioError(void *display) {
  if (display == qtDisplay && exitHandled) return 0;
  gone(display);
}

// Qt's display's exit, where Xlib's own calls C's (libX11 1.7 on: XSetIOErrorExitHandler)
void ioExit(void *display, void *) { gone(display); }
#endif
}  // namespace

void eui::euiBeforeApp() {
  // Qt's Wayland platform reconnects where the compositor goes away and this is set (Plasma's session sets it): it
  // crashed doing so where no compositor came back at once (a SIGSEGV in QWaylandWindow::initializeWlSurface under
  // QWaylandDisplay::reconnect, about one end in twelve; an hs_err on the JVM), and ended with 1 where none did. Not
  // asked, Qt ends the process itself as the compositor goes away (`_exit(-1)`), as the layer ends it on X
  reconnectAsked = qEnvironmentVariableIsSet("QT_WAYLAND_RECONNECT");
  if (!reconnectAsked) return;
  reconnect = qgetenv("QT_WAYLAND_RECONNECT");
  qunsetenv("QT_WAYLAND_RECONNECT");
}

void eui::euiWatchDisplay() {
  if (reconnectAsked) qputenv("QT_WAYLAND_RECONNECT", reconnect);   // (read by Qt's platform as the application was made)
#ifdef EVERYUI_DISPLAY_X
  auto *x = qGuiApp ? qGuiApp->nativeInterface<QNativeInterface::QX11Application>() : nullptr;
  if (!x) return;   // (not the xcb platform)
  // (loaded where Qt's platform has not: GLX, which Mesa loads with the first GL context, takes this one, its handler set)
  void *xlib = dlopen("libX11.so.6", RTLD_NOW | RTLD_GLOBAL);
  if (!xlib) return;   // (no Xlib here: nothing that could call C's exit for it)
  auto setHandler = reinterpret_cast<SetIOErrorHandler>(dlsym(xlib, "XSetIOErrorHandler"));
  auto setExitHandler = reinterpret_cast<SetIOErrorExitHandler>(dlsym(xlib, "XSetIOErrorExitHandler"));
  displayString = reinterpret_cast<DisplayString>(dlsym(xlib, "XDisplayString"));
  qtDisplay = x->display();
  if (setExitHandler && qtDisplay) {
    setExitHandler(qtDisplay, ioExit, nullptr);
    exitHandled = true;
  }
  if (setHandler) setHandler(ioError);
#endif
}

void eui::euiDisplayCheck() {
#ifdef EVERYUI_DISPLAY_X
  auto *x = qGuiApp ? qGuiApp->nativeInterface<QNativeInterface::QX11Application>() : nullptr;
  if (!x || !x->connection()) return;
  void *xcb = dlopen("libxcb.so.1", RTLD_NOW | RTLD_NOLOAD);
  auto hasError = xcb ? reinterpret_cast<ConnectionHasError>(dlsym(xcb, "xcb_connection_has_error")) : nullptr;
  if (hasError && hasError(x->connection()) != 0)
    gone(qtDisplay);
#endif
}

void eui::euiTestDisplayLost() {
#ifdef EVERYUI_DISPLAY_X
  void *xlib = dlopen("libX11.so.6", RTLD_NOW | RTLD_NOLOAD);
  auto number = xlib ? reinterpret_cast<int (*)(void *)>(dlsym(xlib, "XConnectionNumber")) : nullptr;
  auto sync = xlib ? reinterpret_cast<int (*)(void *, int)>(dlsym(xlib, "XSync")) : nullptr;
  if (!qtDisplay || !number || !sync) return;
  shutdown(number(qtDisplay), SHUT_RDWR);
  // (joined: Qt's thread never comes to xcb's error first)
  std::thread([sync] { sync(qtDisplay, 0); }).join();
#endif
}
