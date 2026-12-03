// Scala Native's side of everyui-qt-media's PDFs (everyui.h's eui_pdf_*): Qt PDF is not linked into the program, where a
// machine without it would not start it at all, players and all. The PDFs' layer (everyui_qt_pdf.cpp) is a library
// apart, libeveryui_qt_pdf.so, which sbt-everyui builds as the app links and embeds in the binary (QtPdfLibrary);
// eui_pdf_load opens it from those bytes as the first PdfView needs it, and these calls go on to it. Where it does not
// open (no Qt PDF here), each call answers as a PDF that is not there would, and the view says it has no renderer. It
// finds the Qt layer's own functions in the program, which exports them (EveryUIQtPlugin's link options).

#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif

#include "everyui.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <sys/mman.h>
#include <unistd.h>

namespace {
void *library = nullptr;
uint64_t (*openDoc)(const uint8_t *, size_t, int32_t *) = nullptr;
int32_t (*pages)(uint64_t) = nullptr;
int32_t (*pageSize)(uint64_t, int32_t, double *) = nullptr;
uint64_t (*render)(uint64_t, int32_t, double, const char *) = nullptr;
void (*release)(const char *) = nullptr;
char *(*words)(uint64_t, int32_t) = nullptr;
void (*closeDoc)(uint64_t) = nullptr;

template <typename F> bool find(F &f, const char *name) {
  f = reinterpret_cast<F>(dlsym(library, name));
  return f != nullptr;
}
}  // namespace

extern "C" {

// the PDFs' library, from its bytes: 0 where it is open (now or before), else 1, with why on stderr
int32_t eui_pdf_load(const uint8_t *bytes, size_t length) {
  if (library) return 0;
  int fd = memfd_create("libeveryui_qt_pdf.so", MFD_CLOEXEC);
  if (fd < 0) {
    perror("[everyui] the PDFs' library: memfd_create");
    return 1;
  }
  size_t done = 0;
  while (done < length) {
    ssize_t w = write(fd, bytes + done, length - done);
    if (w <= 0) {
      perror("[everyui] the PDFs' library: write");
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
    fprintf(stderr, "[everyui] the PDFs' library did not load (Qt PDF installed?): %s\n", dlerror());
    return 1;
  }
  if (!(find(openDoc, "eui_pdf_open") && find(pages, "eui_pdf_pages") && find(pageSize, "eui_pdf_page_size") &&
        find(render, "eui_pdf_render") && find(release, "eui_pdf_release") && find(words, "eui_pdf_words") &&
        find(closeDoc, "eui_pdf_close"))) {
    fprintf(stderr, "[everyui] the PDFs' library lacks a call: %s\n", dlerror());
    dlclose(library);
    library = nullptr;
    return 1;
  }
  return 0;
}

uint64_t eui_pdf_open(const uint8_t *bytes, size_t length, int32_t *status) {
  if (openDoc) return openDoc(bytes, length, status);
  *status = 1;
  return 0;
}
int32_t eui_pdf_pages(uint64_t doc) { return pages ? pages(doc) : 0; }
int32_t eui_pdf_page_size(uint64_t doc, int32_t page, double *out) { return pageSize ? pageSize(doc, page, out) : 1; }
uint64_t eui_pdf_render(uint64_t doc, int32_t page, double scale, const char *name) {
  return render ? render(doc, page, scale, name) : 0;
}
void eui_pdf_release(const char *name) { if (release) release(name); }
char *eui_pdf_words(uint64_t doc, int32_t page) { return words ? words(doc, page) : strdup(""); }
void eui_pdf_close(uint64_t doc) { if (closeDoc) closeDoc(doc); }

}  // extern "C"
