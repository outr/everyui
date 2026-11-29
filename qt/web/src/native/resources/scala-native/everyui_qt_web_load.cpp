// Scala Native's side of everyui-qt-web's calls (everyui.h's eui_web_*): Qt WebEngine is not linked into the program,
// where it would be mapped into every window, made or not (its library and Qt Quick's under it, tens of megabytes of
// each process's own). The web guests' layer (everyui_qt_web.cpp) is a library apart, libeveryui_qt_web.so, which
// sbt-everyui builds as the app links and embeds in the binary; eui_web_load opens it from those bytes as the first
// guest is made, and these calls go on to it. It finds the Qt layer's own functions in the program, which exports them
// (EveryUIQtPlugin's link options).

#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif

#include "everyui.h"

#include <QCoreApplication>
#include <cstdio>
#include <dlfcn.h>
#include <sys/mman.h>
#include <unistd.h>

namespace {
void *library = nullptr;
void (*embed)(uint64_t, const char *, const char *) = nullptr;
void (*run)(uint64_t, const char *) = nullptr;
void (*focus)(uint64_t, int32_t) = nullptr;
void (*release)(uint64_t) = nullptr;
void (*reply)(uint64_t, const uint8_t *, size_t, const char *) = nullptr;

template <typename F> bool find(F &f, const char *name) {
  f = reinterpret_cast<F>(dlsym(library, name));
  return f != nullptr;
}
}  // namespace

extern "C" {

// the web guests' library, from its bytes: 0 where it is open (now or before), else 1, with why on stderr
int32_t eui_web_load(const uint8_t *bytes, size_t length) {
  if (library) return 0;
  int fd = memfd_create("libeveryui_qt_web.so", MFD_CLOEXEC);
  if (fd < 0) {
    perror("[everyui] the web guests' library: memfd_create");
    return 1;
  }
  size_t done = 0;
  while (done < length) {
    ssize_t w = write(fd, bytes + done, length - done);
    if (w <= 0) {
      perror("[everyui] the web guests' library: write");
      close(fd);
      return 1;
    }
    done += size_t(w);
  }
  char path[64];
  snprintf(path, sizeof path, "/proc/self/fd/%d", fd);
  library = dlopen(path, RTLD_NOW | RTLD_LOCAL);
  close(fd);
  if (!library) {
    fprintf(stderr, "[everyui] the web guests' library did not load (Qt WebEngine installed?): %s\n", dlerror());
    return 1;
  }
  if (!(find(embed, "eui_web_embed") && find(run, "eui_web_run") && find(focus, "eui_web_focus") &&
        find(release, "eui_web_release") && find(reply, "eui_web_reply"))) {
    fprintf(stderr, "[everyui] the web guests' library lacks a call: %s\n", dlerror());
    dlclose(library);
    library = nullptr;
    return 1;
  }
  return 0;
}

// before the application is made, without the library: contexts shared as WebEngine wants
void eui_web_prepare() {
  QCoreApplication::setAttribute(Qt::AA_ShareOpenGLContexts);
}

void eui_web_embed(uint64_t node, const char *url, const char *name) { if (embed) embed(node, url, name); }
void eui_web_run(uint64_t node, const char *script) { if (run) run(node, script); }
void eui_web_focus(uint64_t node, int32_t on) { if (focus) focus(node, on); }
void eui_web_release(uint64_t node) { if (release) release(node); }
void eui_web_reply(uint64_t job, const uint8_t *bytes, size_t length, const char *mime) {
  if (reply) reply(job, bytes, length, mime);
}

}  // extern "C"
