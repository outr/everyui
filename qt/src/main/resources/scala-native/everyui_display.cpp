// The window system going away under the app (DESIGN.md: "The window system going away").
//
// X11. Where the X server goes away (an X session ending, Xwayland stopped, the server killed), Qt's xcb platform hears
// it on its connection and ends its loop with xcb's error, but Xlib, which Qt's platform and the GL beneath it (Mesa's
// GLX, a driver's) share the connection through, hears it first wherever a call of its own fails: on Qt Quick's render
// thread as it swaps a frame, on Qt's thread as the loop's end lets a window's GL go. Xlib's handler then calls C's
// `exit(1)` from inside the call, and C++ let Qt's statics go with the application up and its threads still drawing: a
// SIGSEGV in QThreadStorage's cleanup or the GL driver's teardown, an hs_err on the JVM. Neither the layer's exit
// (everyui_exit.cpp: libX11 calls libc's own `exit`, which no wrap reaches) nor the JVM's guard saw it. Nothing of
// Qt's can be let go once its server is gone (its windows' and GL's teardown asks the server again), so the process
// ends where it is first heard, at once, with a line saying so and DisplayGoneStatus, as Qt's Wayland platform ends
// where its compositor goes away (`_exit(-1)`): the program's shutdown hooks do not run (they did not before either:
// C's exit runs none of the JVM's, and on Scala Native Qt's statics went first).
//
// Wayland. Qt ends the process itself where the compositor goes away, unless it is asked to reconnect
// (QT_WAYLAND_RECONNECT, which Plasma's session sets so that apps outlive a KWin restarted on the same socket, which
// kwin_wayland_wrapper keeps). Qt's reconnect works then, but it connects once, at once, and trusts what it reaches: a
// compositor that takes the connection and goes (one shutting down, the socket's last holder) gives it no globals, and
// it makes its windows' surfaces with no wl_compositor (a SIGSEGV under QWaylandWindow::initializeWlSurface in
// QWaylandDisplay::reconnect, with Qt alone as well), or waits for ever on one that never answers. So where Qt is asked
// to reconnect, the layer looks first: a connection of its own watches the compositor, and once it has gone, before Qt
// acts on what it posted itself to reconnect, the layer connects and waits for a compositor that offers wl_compositor
// (a KWin restarting). One there, Qt reconnects; none, the process ends as on X. Where nobody holds the socket (the
// session ended) that is at once. Where somebody does (kwin_wayland_wrapper, which starts KWin again) one is on its way,
// and the wait is as long as it may take: 27 s, where NVIDIA's driver held the dead KWin's screens for six waits of its
// own of 3 s (2026-12-30: "Flip event timeout", and Qt's other programs, which wait for ever, lived through it).
#include "everyui_display.h"

#include <QApplication>
#include <QPointer>
#include <QTimer>
#include <QWidget>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <poll.h>
#include <sys/socket.h>
#include <thread>
#include <unistd.h>

#if defined(__linux__) && QT_CONFIG(xcb)
#define EVERYUI_DISPLAY_X 1
#endif

namespace {
std::atomic<bool> said{false};

[[noreturn]] void gone(const char *what) {
  if (!said.exchange(true))
    fprintf(stderr, "[everyui] the window system went away (%s): the app ends (status %d), nothing of Qt's let go\n",
            what, eui::DisplayGoneStatus);
  fflush(nullptr);
  _exit(eui::DisplayGoneStatus);
}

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
// Qt's display's name, copied as it is watched: a display whose connection broke is never read again, its name
// neither (XDisplayString, on another thread as Qt's let it go, was a strlen through freed memory: a SIGSEGV in libc
// under the JVM, quick, the X server stopped, 2026-12-07)
char qtDisplayName[256] = {0};

[[noreturn]] void xGone(void *display) {
  const char *name = display == qtDisplay && qtDisplayName[0] ? qtDisplayName : getenv("DISPLAY");
  static char what[320];   // (nothing allocated on the way out)
  snprintf(what, sizeof what, "the connection to the X server %s broke", name ? name : "");
  gone(what);
}

// Xlib's fatal IO error, on whichever thread's call failed, for any display of the process's (Qt's, or one another
// library opened): Qt's own handed on to its exit handler (libX11 1.7 on: it is called next), any other ended here
// (Xlib's own handler would call C's exit, and before 1.7 so would Xlib once this returned)
int ioError(void *display) {
  if (display == qtDisplay && exitHandled) return 0;
  xGone(display);
}

// Qt's display's exit, where Xlib's own calls C's (libX11 1.7 on: XSetIOErrorExitHandler)
void ioExit(void *display, void *) { xGone(display); }

void watchX(QNativeInterface::QX11Application *x) {
  // (loaded where Qt's platform has not: GLX, which Mesa loads with the first GL context, takes this one, its handler set)
  void *xlib = dlopen("libX11.so.6", RTLD_NOW | RTLD_GLOBAL);
  if (!xlib) return;   // (no Xlib here: nothing that could call C's exit for it)
  auto setHandler = reinterpret_cast<SetIOErrorHandler>(dlsym(xlib, "XSetIOErrorHandler"));
  auto setExitHandler = reinterpret_cast<SetIOErrorExitHandler>(dlsym(xlib, "XSetIOErrorExitHandler"));
  auto displayString = reinterpret_cast<DisplayString>(dlsym(xlib, "XDisplayString"));
  qtDisplay = x->display();
  if (qtDisplay && displayString)
    if (const char *n = displayString(qtDisplay)) snprintf(qtDisplayName, sizeof qtDisplayName, "%s", n);
  if (setExitHandler && qtDisplay) {
    setExitHandler(qtDisplay, ioExit, nullptr);
    exitHandled = true;
  }
  if (setHandler) setHandler(ioError);
}
#endif

// --- Wayland: Qt's reconnect guarded ------------------------------------------------------------------------------
// libwayland-client's, by name: the layer links none of its own (Qt's Wayland platform loads it)
struct Wl {
  void *(*connect)(const char *) = nullptr;
  void (*disconnect)(void *) = nullptr;
  int (*fd)(void *) = nullptr;
  int (*flush)(void *) = nullptr;
  int (*prepareRead)(void *) = nullptr;
  int (*readEvents)(void *) = nullptr;
  void (*cancelRead)(void *) = nullptr;
  int (*dispatchPending)(void *) = nullptr;
  int (*error)(void *) = nullptr;
  void *(*marshalFlags)(void *, uint32_t, const void *, uint32_t, uint32_t, ...) = nullptr;
  int (*addListener)(void *, void (**)(void), void *) = nullptr;
  void (*destroy)(void *) = nullptr;
  const void *registryInterface = nullptr;

  bool load() {
    void *lib = dlopen("libwayland-client.so.0", RTLD_NOW | RTLD_NOLOAD);
    if (!lib) return false;
    auto f = [lib](const char *n) { return dlsym(lib, n); };
    connect = reinterpret_cast<decltype(connect)>(f("wl_display_connect"));
    disconnect = reinterpret_cast<decltype(disconnect)>(f("wl_display_disconnect"));
    fd = reinterpret_cast<decltype(fd)>(f("wl_display_get_fd"));
    flush = reinterpret_cast<decltype(flush)>(f("wl_display_flush"));
    prepareRead = reinterpret_cast<decltype(prepareRead)>(f("wl_display_prepare_read"));
    readEvents = reinterpret_cast<decltype(readEvents)>(f("wl_display_read_events"));
    cancelRead = reinterpret_cast<decltype(cancelRead)>(f("wl_display_cancel_read"));
    dispatchPending = reinterpret_cast<decltype(dispatchPending)>(f("wl_display_dispatch_pending"));
    error = reinterpret_cast<decltype(error)>(f("wl_display_get_error"));
    marshalFlags = reinterpret_cast<decltype(marshalFlags)>(f("wl_proxy_marshal_flags"));
    addListener = reinterpret_cast<decltype(addListener)>(f("wl_proxy_add_listener"));
    destroy = reinterpret_cast<decltype(destroy)>(f("wl_proxy_destroy"));
    registryInterface = f("wl_registry_interface");
    return connect && disconnect && fd && flush && prepareRead && readEvents && cancelRead && dispatchPending && error &&
           marshalFlags && addListener && destroy && registryInterface;
  }
};

// how long a compositor whose socket is held, and which has yet to answer, is waited for
constexpr double ReconnectSeconds = 120.0;

Wl wl;
void *watch = nullptr;   // the layer's own connection to the compositor Qt is on, which hears it go

// the registry's events: whether the compositor offers wl_compositor, which Qt makes its windows' surfaces with
void global(void *data, void *, uint32_t, const char *name, uint32_t) {
  if (strcmp(name, "wl_compositor") == 0) *static_cast<bool *>(data) = true;
}
void globalRemove(void *, void *, uint32_t) {}

// A compositor on WAYLAND_DISPLAY that answers with wl_compositor within `seconds`: its connection (kept as the next
// watch), else none. Waits for one restarting behind a socket kept for it (kwin_wayland_wrapper's): a connection to it is
// taken as the new one starts.
void *compositor(double seconds) {
  void *display = wl.connect(nullptr);
  if (!display) return nullptr;
  bool offered = false;
  void (*listener[2])(void) = {reinterpret_cast<void (*)(void)>(global), reinterpret_cast<void (*)(void)>(globalRemove)};
  void *registry = wl.marshalFlags(display, 1 /* wl_display.get_registry */, wl.registryInterface, 1, 0, nullptr);
  if (!registry || wl.addListener(registry, listener, &offered) != 0) {
    wl.disconnect(display);
    return nullptr;
  }
  const auto until = std::chrono::steady_clock::now() + std::chrono::milliseconds(int64_t(seconds * 1000));
  bool failed = false;
  while (!offered && !failed) {
    const auto left = std::chrono::duration_cast<std::chrono::milliseconds>(until - std::chrono::steady_clock::now());
    if (left.count() <= 0) break;
    wl.flush(display);
    while (wl.prepareRead(display) != 0) wl.dispatchPending(display);
    pollfd p{wl.fd(display), POLLIN, 0};
    if (poll(&p, 1, int(left.count())) > 0) failed = wl.readEvents(display) != 0;
    else wl.cancelRead(display);
    if (wl.dispatchPending(display) < 0) failed = true;
  }
  wl.destroy(registry);
  if (offered) return display;
  wl.disconnect(display);
  return nullptr;
}

// whether the watch has heard its compositor go (its connection ended), without waiting
bool watchLost() {
  pollfd p{wl.fd(watch), POLLIN, 0};
  if (poll(&p, 1, 0) <= 0) return false;
  if (p.revents & (POLLHUP | POLLERR)) return true;
  char c;
  return recv(p.fd, &c, 1, MSG_PEEK | MSG_DONTWAIT) == 0;   // (an end, not an event: the watch asks for none)
}

// Qt's own connection to the compositor (its wl_display, from its Wayland platform's native interface, called by name:
// the layer builds against Qt 6.4, whose public API has no QWaylandApplication) and whether it has failed, as Qt's own
// event thread finds before it posts its reconnect: the watch alone heard the compositor go a moment after Qt now and
// then (KWin's sockets closed one by one as it died), and Qt reconnected unguarded
void *qtConnectionFailed() {
  using Resource = void *(*)(void *, const QByteArray &);
  static void *client = dlopen("libQt6WaylandClient.so.6", RTLD_NOW | RTLD_NOLOAD);   // (the platform plugin's, not global)
  static Resource resource = reinterpret_cast<Resource>(!client ? nullptr :
      dlsym(client, "_ZN15QtWaylandClient23QWaylandNativeInterface28nativeResourceForIntegrationERK10QByteArray"));
  static const QByteArray name("wl_display");
  void *native = QGuiApplication::platformNativeInterface();
  void *display = resource && native ? resource(native, name) : nullptr;
  return display && wl.error(display) != 0 ? display : nullptr;
}

// Under raster an embed's view (a web page, named by its `euiEmbed`) draws what it was last given with the window's GPU
// context, which went with the compositor, and a page that does not change gives nothing new: its place stayed empty.
// Hidden and shown again it makes both anew, the keys left where they were. Not before Qt has found the context lost, at
// the window's next flush, and told the views that drew with it (WindowChangeInternal): a picture made sooner went with
// the old context. (Quick's pages are items, made again by it.)
QList<QPointer<QWidget>> lostEmbeds;   // those in view as Qt reconnected, till their context is found lost

void embedsLost() {
  lostEmbeds.clear();
  const auto all = QApplication::allWidgets();
  for (QWidget *w : all)
    if (w->property("euiEmbed").isValid() && w->isVisible()) lostEmbeds << w;
}

void contextChanged(QWidget *view) {
  for (int i = 0; i < lostEmbeds.size(); i++) {
    QPointer<QWidget> embed = lostEmbeds[i];
    if (!embed || (embed != view && !embed->isAncestorOf(view))) continue;
    lostEmbeds.removeAt(i);
    QTimer::singleShot(0, embed, [embed] {   // (once the view has taken it in)
      if (!embed->isVisible()) return;
      QPointer<QWidget> keys = QApplication::focusWidget();
      embed->hide();
      if (embed) embed->show();
      if (keys && QApplication::focusWidget() != keys) keys->setFocus(Qt::OtherFocusReason);
    });
    return;
  }
}

void *probed = nullptr;   // Qt's failed connection a compositor was found for already (Qt has yet to reconnect)

// Qt's own calls posted to its Wayland display (its reconnect among them), looked at before they run: where Qt's
// connection has failed, or the watch has heard the compositor go, a compositor is waited for first, or the process ends
class ReconnectGuard : public QObject {
public:
  bool eventFilter(QObject *o, QEvent *e) override {
    if (!lostEmbeds.isEmpty() && e->type() == QEvent::WindowChangeInternal && o->isWidgetType())
      contextChanged(static_cast<QWidget *>(o));
    if (e->type() != QEvent::MetaCall || !watch || strncmp(o->metaObject()->className(), "QtWaylandClient::", 17) != 0)
      return false;
    void *failed = qtConnectionFailed();
    if (watchLost() || (failed && failed != probed)) {
      probed = failed;
      wl.disconnect(watch);
      fprintf(stderr, "[everyui] the Wayland compositor went: another is waited for\n");
      watch = compositor(ReconnectSeconds);
      if (!watch) gone("the Wayland compositor went, and none came back for Qt to reconnect to");
      fprintf(stderr, "[everyui] the Wayland compositor went and another is there: Qt reconnects\n");
      embedsLost();
    }
    return false;
  }
};

void watchWayland() {
  if (!qEnvironmentVariableIsSet("QT_WAYLAND_RECONNECT")) return;   // (Qt ends the process itself)
  if (!wl.load()) return;
  watch = compositor(5.0);
  if (watch) qGuiApp->installEventFilter(new ReconnectGuard);
}
}  // namespace

void eui::euiWatchDisplay() {
  if (!qGuiApp) return;
  if (QGuiApplication::platformName().startsWith("wayland")) {
    watchWayland();
    return;
  }
#ifdef EVERYUI_DISPLAY_X
  if (auto *x = qGuiApp->nativeInterface<QNativeInterface::QX11Application>()) watchX(x);
#endif
}

void eui::euiDisplayCheck() {
#ifdef EVERYUI_DISPLAY_X
  auto *x = qGuiApp ? qGuiApp->nativeInterface<QNativeInterface::QX11Application>() : nullptr;
  if (!x || !x->connection()) return;
  void *xcb = dlopen("libxcb.so.1", RTLD_NOW | RTLD_NOLOAD);
  auto hasError = xcb ? reinterpret_cast<ConnectionHasError>(dlsym(xcb, "xcb_connection_has_error")) : nullptr;
  if (hasError && hasError(x->connection()) != 0) xGone(qtDisplay);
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
