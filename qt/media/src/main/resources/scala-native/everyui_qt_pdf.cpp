// PDFs on Qt PDF (everyui.media.PdfView; everyui-qt-media, beside the players): a document opened from its bytes, its
// pages' sizes, a page drawn on Qt PDF's own threads (QPdfPageRenderer) into the layer's pictures under a name of the
// program's choosing (`keepPicture`), which a picture node shows as it shows any (raster's widgets draw it, the quick
// renderer's items take it as their texture), and the words on a page with their boxes, for a selection. Pdfium, Qt
// PDF's renderer, is under BSD-3-Clause and Apache-2.0; Qt PDF itself under the LGPL, as the rest of Qt.

#include "everyui_qt.h"

#include <QBuffer>
#include <QEventLoop>
#include <QHash>
#include <QPdfDocument>
#include <QPdfDocumentRenderOptions>
#include <QPdfPageRenderer>
#include <QPdfSelection>
#include <QTimer>

namespace eui {
namespace {

// an open document: its bytes (Qt PDF reads them as it draws), and the renderer of its pages, with what each request
// draws into
struct Doc {
  QBuffer *buffer = nullptr;
  QPdfDocument *pdf = nullptr;
  QPdfPageRenderer *renderer = nullptr;
  QHash<quint64, QString> asked;
};
QHash<uint64_t, Doc *> docs;
uint64_t made = 0;

void letGo(Doc *d) {
  delete d->renderer;
  delete d->pdf;
  delete d->buffer;
  delete d;
}

}  // namespace
}  // namespace eui

using namespace eui;

extern "C" {

uint64_t eui_pdf_open(const uint8_t *bytes, size_t length, int32_t *status) {
  auto *d = new Doc;
  d->buffer = new QBuffer;
  d->buffer->setData(reinterpret_cast<const char *>(bytes), qsizetype(length));
  d->buffer->open(QIODevice::ReadOnly);
  d->pdf = new QPdfDocument;
  d->pdf->load(d->buffer);
  if (d->pdf->status() == QPdfDocument::Status::Loading) {   // (a random-access device is read at once; else waited for)
    QEventLoop wait;
    QObject::connect(d->pdf, &QPdfDocument::statusChanged, &wait, [&wait, d] {
      if (d->pdf->status() != QPdfDocument::Status::Loading) wait.quit();
    });
    QTimer::singleShot(30000, &wait, &QEventLoop::quit);
    wait.exec();
  }
  const QPdfDocument::Error error = d->pdf->error();
  if (d->pdf->status() != QPdfDocument::Status::Ready || error != QPdfDocument::Error::None || d->pdf->pageCount() <= 0) {
    *status = error == QPdfDocument::Error::IncorrectPassword || error == QPdfDocument::Error::UnsupportedSecurityScheme
                ? 2 : 1;
    letGo(d);
    return 0;
  }
  d->renderer = new QPdfPageRenderer;
  d->renderer->setRenderMode(QPdfPageRenderer::RenderMode::MultiThreaded);
  d->renderer->setDocument(d->pdf);
  const uint64_t id = ++made;
  QObject::connect(d->renderer, &QPdfPageRenderer::pageRendered, d->renderer,
                   [d](int, QSize, const QImage &image, QPdfDocumentRenderOptions, quint64 request) {
                     const QString name = d->asked.take(request);
                     if (name.isEmpty()) return;
                     const bool drawn = !image.isNull();
                     if (drawn) keepPicture(name, image);
                     emitEvent(0, EUI_PDF_DRAWN, double(request), drawn ? 1 : 0, &name);
                   });
  docs[id] = d;
  *status = 0;
  return id;
}

int32_t eui_pdf_pages(uint64_t doc) {
  Doc *d = docs.value(doc);
  return d ? d->pdf->pageCount() : 0;
}

int32_t eui_pdf_page_size(uint64_t doc, int32_t page, double *out) {
  Doc *d = docs.value(doc);
  if (!d || page < 0 || page >= d->pdf->pageCount()) return 1;
  const QSizeF s = d->pdf->pagePointSize(page);
  out[0] = s.width();
  out[1] = s.height();
  return 0;
}

uint64_t eui_pdf_render(uint64_t doc, int32_t page, double scale, const char *name) {
  Doc *d = docs.value(doc);
  if (!d || page < 0 || page >= d->pdf->pageCount()) return 0;
  const QSizeF s = d->pdf->pagePointSize(page) * scale;
  const quint64 request = d->renderer->requestPage(page, QSize(qMax(1, qRound(s.width())), qMax(1, qRound(s.height()))));
  d->asked[request] = QString::fromUtf8(name);
  return request;
}

void eui_pdf_release(const char *name) { dropPicture(QString::fromUtf8(name)); }

char *eui_pdf_words(uint64_t doc, int32_t page) {
  Doc *d = docs.value(doc);
  if (!d || page < 0 || page >= d->pdf->pageCount()) return strdup("");
  const QString text = d->pdf->getAllText(page).text();
  QString out;
  int i = 0;
  const int n = int(text.size());
  while (i < n) {
    while (i < n && text.at(i).isSpace()) i++;
    const int start = i;
    while (i < n && !text.at(i).isSpace()) i++;
    if (i <= start) continue;
    QRectF box;
    for (const QPolygonF &p : d->pdf->getSelectionAtIndex(page, start, i - start).bounds()) box = box.united(p.boundingRect());
    if (box.isEmpty()) continue;
    out += text.mid(start, i - start) + '\t' + QString::number(box.left()) + '\t' + QString::number(box.top()) + '\t' +
           QString::number(box.width()) + '\t' + QString::number(box.height()) + '\n';
  }
  return strdup(out.toUtf8().constData());
}

void eui_pdf_close(uint64_t doc) {
  if (Doc *d = docs.take(doc)) {
    for (const QString &name : d->asked) dropPicture(name);
    letGo(d);
  }
}

}  // extern "C"
