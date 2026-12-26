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
void (*page)(uint64_t, const char *) = nullptr;
void (*go)(uint64_t, const char *) = nullptr;
void (*agent)(uint64_t, const char *) = nullptr;
void (*sandbox)(uint64_t, int32_t, const char *) = nullptr;
void (*clear)(uint64_t, int32_t) = nullptr;
void (*ground)(uint64_t, int32_t) = nullptr;
void (*asks)(uint64_t, int32_t) = nullptr;
void (*fresh)(uint64_t, int32_t) = nullptr;
void (*scheme)(const char *) = nullptr;
void (*auth)(uint64_t, int32_t, const char *) = nullptr;
int32_t (*plays)(const char *) = nullptr;
void (*call)(const char *) = nullptr;
void (*callRun)(const char *) = nullptr;
void (*callAnswer)(int32_t, int32_t) = nullptr;
void (*callScreen)(int32_t, int32_t, int32_t) = nullptr;
void (*tile)(uint64_t) = nullptr;
void (*preparePlays)() = nullptr;
int32_t (*playsKnown)() = nullptr;
void (*warm)() = nullptr;
int32_t (*lose)(uint64_t, int32_t) = nullptr;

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
        find(release, "eui_web_release") && find(reply, "eui_web_reply") && find(page, "eui_web_page") &&
        find(go, "eui_web_go") && find(agent, "eui_web_agent") && find(sandbox, "eui_web_sandbox") && find(clear, "eui_web_clear") &&
        find(ground, "eui_web_ground") && find(scheme, "eui_web_scheme") &&
        find(asks, "eui_web_asks") && find(fresh, "eui_web_fresh") &&
        find(auth, "eui_web_auth") && find(plays, "eui_web_plays") &&
        find(call, "eui_web_call") && find(callRun, "eui_web_call_run") && find(callAnswer, "eui_web_call_answer") &&
        find(callScreen, "eui_web_call_screen") && find(tile, "eui_web_tile") &&
        find(preparePlays, "eui_web_prepare_plays") && find(playsKnown, "eui_web_plays_known") &&
        find(warm, "eui_web_warm") && find(lose, "eui_web_lose"))) {
    fprintf(stderr, "[everyui] the web guests' library lacks a call: %s\n", dlerror());
    dlclose(library);
    library = nullptr;
    return 1;
  }
  return 0;
}

void eui_web_embed(uint64_t node, const char *url, const char *name) { if (embed) embed(node, url, name); }
void eui_web_run(uint64_t node, const char *script) { if (run) run(node, script); }
void eui_web_focus(uint64_t node, int32_t on) { if (focus) focus(node, on); }
void eui_web_release(uint64_t node) { if (release) release(node); }
void eui_web_reply(uint64_t job, const uint8_t *bytes, size_t length, const char *mime) {
  if (reply) reply(job, bytes, length, mime);
}
void eui_web_page(uint64_t node, const char *mark) { if (page) page(node, mark); }
void eui_web_go(uint64_t node, const char *url) { if (go) go(node, url); }
void eui_web_agent(uint64_t node, const char *said) { if (agent) agent(node, said); }
void eui_web_sandbox(uint64_t node, int32_t flags, const char *script) { if (sandbox) sandbox(node, flags, script); }
void eui_web_clear(uint64_t node, int32_t on) { if (clear) clear(node, on); }
void eui_web_ground(uint64_t node, int32_t rgb) { if (ground) ground(node, rgb); }
void eui_web_asks(uint64_t node, int32_t on) { if (asks) asks(node, on); }
void eui_web_fresh(uint64_t node, int32_t on) { if (fresh) fresh(node, on); }
void eui_web_scheme(const char *said) { if (scheme) scheme(said); }
void eui_web_auth(uint64_t node, int32_t action, const char *value) { if (auth) auth(node, action, value); }
int32_t eui_web_plays(const char *type) { return plays ? plays(type) : 0; }
void eui_web_call(const char *url) { if (call) call(url); }
void eui_web_call_run(const char *script) { if (callRun) callRun(script); }
void eui_web_call_answer(int32_t ask, int32_t allow) { if (callAnswer) callAnswer(ask, allow); }
void eui_web_call_screen(int32_t ask, int32_t kind, int32_t index) { if (callScreen) callScreen(ask, kind, index); }
void eui_web_tile(uint64_t node) { if (tile) tile(node); }
void eui_web_prepare_plays(void) { if (preparePlays) preparePlays(); }
int32_t eui_web_plays_known(void) { return playsKnown ? playsKnown() : 0; }
void eui_web_warm(void) { if (warm) warm(); }
int32_t eui_web_lose(uint64_t node, int32_t on) { return lose ? lose(node, on) : 0; }

}  // extern "C"
