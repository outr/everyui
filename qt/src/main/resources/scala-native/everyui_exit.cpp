// The program's exit with Qt up: Qt let go before C's teardown of its statics, however the program ends (DESIGN.md:
// "Ending with Qt up on Scala Native"). Apart from the rest of the layer so that a program of its own can stand in for
// the layer around it (everyui_exit.h), as QtMacExitCheck's probe does on a Mac with Homebrew's Qt Widgets alone.
#include "everyui.h"
#include "everyui_exit.h"

#include <QThread>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <mutex>
#include <unistd.h>

#if defined(EVERYUI_EXIT_WRAPPED) && defined(__APPLE__)
#include <dlfcn.h>
#endif

using namespace eui;

namespace {
// whether Qt's loop runs (eui_run), to which an exit asked for on another thread hands itself (beforeExit)
std::atomic<bool> looping{false};
#ifndef EVERYUI_EXIT_WRAPPED
// whether the loop's thread is letting Qt go after it (from euiLoopOver to euiLoopLetGo)
std::atomic<bool> lettingGo{false};
#endif

// The process ended where Qt is still up and cannot be let go first (its thread never comes back to end it: the program
// ends on it, from a handler of its own; or the thread that made it is not one whose loop runs): C++'s teardown of Qt's
// statics would run with the application and what it made still there, in whatever order they were registered, and Qt
// Multimedia's reached for one already gone (a SIGSEGV as the process ended, every spec passed). The process ends here
// instead, with what it was ending with, its output flushed: nothing is left to let go that the system does not take back.
[[noreturn]] void endGuarded(int status) {
  fprintf(stderr, "[everyui] the process ended with Qt still up (its thread did not come back in time to end it): ended without "
          "Qt's own teardown\n");
  fflush(nullptr);
  _exit(status);
}

#if defined(__GLIBC__) && !defined(EVERYUI_EXIT_WRAPPED)
// At the process's exit (C's `exit`) on the JVM, whose shutdown hooks run before it (eui_exit_guard). Qt still being let
// go as well as still up: the hook that ends the loop waits for its thread three seconds and no more, and on a machine
// busy enough letting go took longer. Its application is no longer the layer's by then (euiQtThread is none) but still
// being taken apart, and Qt's statics went under it (a SIGSEGV in QAccessible::removeActivationObserver as an app sent
// SIGTERM ended).
void exitGuarded(int status, void *) {
  if (lettingGo || euiQtThread()) endGuarded(status);
}
#endif
}  // namespace

void eui_exit_guard() {
#if defined(__GLIBC__) && !defined(EVERYUI_EXIT_WRAPPED)
  on_exit(exitGuarded, nullptr);
#endif
}

// --- the program's exit on Scala Native ---------------------------------------------------------------------------
// Scala Native runs a program's shutdown hooks from a handler of C's `exit` that it registers as the first hook is added
// (as the layer starts, or before), and C runs those handlers (atexit's and C++'s statics' alike, on glibc and on macOS)
// the last registered first: every static Qt registered after it (its global statics, each made as it is first used, Qt
// Multimedia's and WebEngine's among them) was let go before any hook ran. A hook was too late to end Qt or to guard the
// exit: the specs' hook ended Qt with its statics gone, a SIGSEGV after "All tests passed" (in QBackingStore,
// QOffscreenWindow, QPointingDevice, QApplication's post routines), and an app's System.exit let Qt's statics go with its
// application up, while its loop ran on the other thread. A handler of the layer's own registered as Qt starts would be
// too late as well, for every static made after it (Qt Multimedia's, as the first player is made). So every way the
// program ends comes here before C's handlers run, EveryUIQtPlugin linking it (EVERYUI_EXIT_WRAPPED) so that:
//   - C's `exit` is the layer's first: on Linux wrapped (-Wl,--wrap=exit; the real one `__real_exit`), on macOS, whose
//     linker has no --wrap, defined here (the program's own calls are bound to it, an object's definition taken before
//     a library's; the system's is the next image's, libSystem's, found by dlsym);
//   - main's return reaches it too: on Linux main is wrapped (-Wl,--wrap=main: C's start calls `__wrap_main`), on macOS
//     the program's entry is `eui_entry` (-Wl,-e,_eui_entry), each calling the program's main and then `exit` with what
//     it returned, where C's start would call the system's own `exit` with it.
// System.exit on any thread, an uncaught exception's end (Scala Native's main returns 1), main's return, a signal's
// (Scala Native's SIGINT and SIGTERM handlers call exit) and the end of a run of specs all come here. Qt is let go
// first, as an app's loop lets it go, wherever that can be done:
//   - on Qt's own thread, its loop not running (before the loop, after main's own end, or the specs' thread): let go
//     here (eui_end), then exit;
//   - on Qt's own thread in its loop (a handler of the program's): its thread never comes back, so the exit is guarded;
//   - on another thread while the loop runs: the loop is asked to end, and its thread, once it has let Qt go, ends the
//     process with this status (euiLoopLetGo), this thread waiting; where the loop has not ended within three seconds
//     (as the JVM's hook waits), the exit is guarded;
//   - on another thread, Qt's not looping: nothing of Qt's is this thread's to let go, and the exit is guarded.
// What a library calls the system's `exit` with itself does not come here: Xlib's, where its X connection breaks, on
// whichever thread's call failed, is handled apart (everyui_display.cpp). The JVM's hooks run before C's exit, where
// eui_exit_guard and the JVM's own hook (Abi.onGuiThread) do the same.
#ifdef EVERYUI_EXIT_WRAPPED
// Scala Native's collector, told this thread runs none of the program's code while it waits (1, unmanaged), so a
// collection asked for by the loop's thread as it ends does not wait on it
extern "C" void scalanative_GC_set_mutator_thread_state(int state);
#ifndef __APPLE__
extern "C" [[noreturn]] void __real_exit(int status);
#endif

namespace {
std::mutex exitHeld;
std::condition_variable exitTaken;
// 0: no exit asked; 1: asked of the loop by another thread; 2: taken on by the loop's thread; 3: given up (guarded);
// 4: the loop over, Qt let go, with no exit asked of it
int exitState = 0;
int exitStatus = 0;

// this thread waiting for the process to end on another, running none of the program's code meanwhile
[[noreturn]] void waitForTheEnd() {
  scalanative_GC_set_mutator_thread_state(1);
  for (;;) pause();
}

// C's own exit, its handlers run: Scala Native's shutdown hooks, then C++'s teardown of the statics
#ifdef __APPLE__
[[noreturn]] void systemExit(int status) {
  reinterpret_cast<void (*)(int)>(dlsym(RTLD_NEXT, "exit"))(status);
  __builtin_unreachable();
}
#else
[[noreturn]] void systemExit(int status) { __real_exit(status); }
#endif

void beforeExit(int status) {
  QThread *qt = euiQtThread();
  if (!qt) return;
  if (QThread::currentThread() == qt) {
    if (qt->loopLevel() == 0) {
      eui_end();
      return;
    }
    endGuarded(status);
  }
  std::unique_lock<std::mutex> held(exitHeld);
  if (exitState == 4) return;   // (the loop ended meanwhile, and let Qt go)
  if (exitState != 0) {   // (another thread's exit already handed on: this one waits with it)
    held.unlock();
    waitForTheEnd();
  }
  if (!looping) {
    held.unlock();
    endGuarded(status);
  }
  exitState = 1;
  exitStatus = status;
  held.unlock();
  eui_quit();
  scalanative_GC_set_mutator_thread_state(1);
  held.lock();
  // the loop's end waited for up to three seconds, then its letting Qt go, however long that takes
  if (!exitTaken.wait_for(held, std::chrono::seconds(3), [] { return exitState == 2 || !looping; })) {
    exitState = 3;
    held.unlock();
    endGuarded(status);
  }
  exitTaken.wait(held, [] { return exitState == 2; });
  held.unlock();
  waitForTheEnd();   // (the loop's thread ends the process)
}
}  // namespace

void eui::euiLoopStarts() { looping = true; }

void eui::euiLoopOver() {
  {
    std::lock_guard<std::mutex> held(exitHeld);
    looping = false;
  }
  exitTaken.notify_all();
}

void eui::euiLoopLetGo() {
  std::unique_lock<std::mutex> held(exitHeld);
  if (exitState == 0) exitState = 4;
  else if (exitState == 1) {
    exitState = 2;
    const int status = exitStatus;
    held.unlock();
    exitTaken.notify_all();
    systemExit(status);
  } else if (exitState == 3) {   // (given up on: the other thread ends the process)
    held.unlock();
    waitForTheEnd();
  }
}

#ifdef __APPLE__
// (C's own declaration says it does not return: __dead2)
extern "C" void exit(int status) {
  beforeExit(status);
  systemExit(status);
}

// the program's main (Scala Native's), by its symbol: C++ names no main of its own
extern "C" int programMain(int argc, char **argv) __asm__("_main");
// the program's entry (-Wl,-e,_eui_entry): its main, then this program's exit with what main returned
extern "C" int eui_entry(int argc, char **argv) { exit(programMain(argc, argv)); }
#else
extern "C" [[noreturn]] void __wrap_exit(int status) {
  beforeExit(status);
  systemExit(status);
}

// (weak: a program linked without main wrapped, by an sbt-everyui before it, still links, and never calls this)
extern "C" __attribute__((weak)) int __real_main(int argc, char **argv);
// C's start calls this for main (-Wl,--wrap=main): the program's main, then its exit with what main returned
extern "C" int __wrap_main(int argc, char **argv) { __wrap_exit(__real_main(argc, argv)); }
#endif
#else
void eui::euiLoopStarts() { looping = true; }
void eui::euiLoopOver() {
  lettingGo = true;
  looping = false;
}
void eui::euiLoopLetGo() { lettingGo = false; }
#endif
