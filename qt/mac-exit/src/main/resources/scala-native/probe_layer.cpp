// The probe's stand-in for the Qt layer (QtMacExitCheck): Qt's application and a window of words drawn on Qt's offscreen
// platform, held and let go as everyui_qt.cpp holds and lets go its own, around the layer's own exit (everyui_exit.cpp),
// which asks it for Qt's thread (euiQtThread) and lets Qt go through eui_end and eui_quit, and which its loop tells as
// eui_run does. A window of words, drawn, so that Qt has made its window's backing store and its fonts' statics after the
// application (each registered for C++'s teardown as it is first used), as the layer's do.
#include "everyui.h"
#include "everyui_exit.h"

#include <QApplication>
#include <QLabel>
#include <QThread>
#include <QTimer>
#include <cstdio>
#include <cstdlib>
#include <mutex>

namespace {
QApplication *app = nullptr;
// the application, guarded from the threads that ask for it while it is let go
std::mutex appGuard;
QLabel *window = nullptr;

// the window, then the application, let go as everyui_qt.cpp's `ended` lets them go, and said (the check reads it)
void ended() {
  fprintf(stderr, "probe: Qt let go\n");
  delete window;
  window = nullptr;
  QApplication *ending;
  {
    std::lock_guard<std::mutex> held(appGuard);
    ending = app;
    app = nullptr;
  }
  delete ending;
}
}  // namespace

QThread *eui::euiQtThread() {
  std::lock_guard<std::mutex> held(appGuard);
  return app ? app->thread() : nullptr;
}

extern "C" {
int32_t probe_init() {
  static int argc = 1;
  static char name[] = "everyui-exit-probe";
  static char *argv[] = {name, nullptr};
  app = new QApplication(argc, argv);
  QApplication::setQuitOnLastWindowClosed(false);
  window = new QLabel(QStringLiteral("EveryUI's exit on macOS"));
  window->resize(320, 180);
  window->show();
  return 0;
}

void probe_settle() {
  for (int i = 0; i < 10; i++) {
    QApplication::processEvents();
    QThread::msleep(10);
  }
  window->repaint();
}

void probe_after(int32_t ms, void (*fn)()) { QTimer::singleShot(ms, app, fn); }

int32_t probe_run() {
  eui::euiLoopStarts();
  const int code = QApplication::exec();
  eui::euiLoopOver();
  ended();
  eui::euiLoopLetGo();
  return code;
}

void eui_end() {
  if (app && QThread::currentThread() == app->thread() && QThread::currentThread()->loopLevel() == 0) ended();
}

void eui_quit() {
  std::lock_guard<std::mutex> held(appGuard);
  if (app) QMetaObject::invokeMethod(app, [] { QApplication::quit(); }, Qt::QueuedConnection);
}
}

// A handler of C's exit that lets Qt go (eui_end), registered now: as Scala Native registers its shutdown hooks' handler
// when the first hook is added (`atexit-early`, before Qt starts: what ended the specs' Qt after its statics had gone),
// or as a layer of its own would register one as Qt starts (`atexit-init`, after the application, before the window is
// drawn), the way out weighed against the layer's own exit (DESIGN.md: "Ending with Qt up on Scala Native").
namespace {
void endAtExit() { eui_end(); }
}  // namespace

extern "C" void probe_end_at_exit() { atexit(endAtExit); }
