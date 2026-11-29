// Web guests in embeds (EveryUI's Embed: an editor, a terminal) on Qt WebEngine: a QWebEngineView filling its embed's
// node, its site's files asked of the program through a scheme of the app's own (everyui-embed://<site>/<path>), the
// guest's words to the host by the console (javaScriptConsoleMessage), the host's by runJavaScript. Optional: only an
// app built with the qtWeb module links Qt WebEngine (everyui.render.QtWebGuest finds it).

#include "everyui_qt.h"

#include <QBuffer>
#include <QCoreApplication>
#include <QEvent>
#include <QHash>
#include <QWebEnginePage>
#include <QWebEngineProfile>
#include <QWebEngineUrlRequestJob>
#include <QWebEngineUrlScheme>
#include <QtWebEngineCore/qtwebenginecoreversion.h>
#include <QWebEngineUrlSchemeHandler>
#include <QWebEngineView>

namespace eui {
namespace {

const QByteArray Scheme = "everyui-embed";
const QString Said = QString(QChar(1)) + "everyui:";

// the site's files, asked of the program as each is wanted: EUI_WEB_REQUEST with the job's number and its address,
// answered by eui_web_reply before the event returns, or with nothing (404)
struct Files : QWebEngineUrlSchemeHandler {
  QHash<quint64, QWebEngineUrlRequestJob *> jobs;
  quint64 made = 0;
  void requestStarted(QWebEngineUrlRequestJob *job) override {
    quint64 id = ++made;
    jobs[id] = job;
    QString url = job->requestUrl().toString();
    emitEvent(0, EUI_WEB_REQUEST, double(id), 0, &url);
    if (jobs.remove(id)) job->fail(QWebEngineUrlRequestJob::UrlNotFound);
  }
};
Files *files = nullptr;

struct Page : QWebEnginePage {
  uint64_t id;
  Page(uint64_t id, QWebEngineProfile *p, QObject *parent) : QWebEnginePage(p, parent), id(id) {}
protected:
  void javaScriptConsoleMessage(JavaScriptConsoleMessageLevel level, const QString &message, int line, const QString &source) override {
    if (message.startsWith(Said)) {
      QString text = message.mid(Said.size());
      emitEvent(id, EUI_WEB_MESSAGE, 0, 0, &text);
    } else {
      QString said = QString("%1 (%2:%3)").arg(message, source).arg(line);
      emitEvent(id, EUI_WEB_MESSAGE, 1, 0, &said);
    }
  }
};

struct Guest {
  QWebEngineView *view;
  Page *page;
  bool loaded = false;
  QStringList waiting;
};
QHash<uint64_t, Guest *> guests;

// the view follows its node's size, and says when the focus comes into it or leaves it
struct Follow : QObject {
  uint64_t id;
  explicit Follow(uint64_t id) : id(id) {}
  bool eventFilter(QObject *o, QEvent *e) override {
    Guest *g = guests.value(id);
    if (!g) return false;
    if (e->type() == QEvent::Resize && o == g->view->parentWidget()) g->view->setGeometry(g->view->parentWidget()->rect());
    if (e->type() == QEvent::FocusIn || e->type() == QEvent::FocusOut)
      emitEvent(id, EUI_WEB_FOCUS, e->type() == QEvent::FocusIn ? 1 : 0, 0);
    return false;
  }
};

const char *connect = R"((function () {
  everyuiEmbed.connect(function (text) { console.debug('\u0001everyui:' + text); });
  window.addEventListener('error', function (e) { console.error('uncaught: ' + e.message); });
})();)";

}  // namespace
}  // namespace eui

using namespace eui;

extern "C" {

// before the application is made: the embeds' scheme registered, and contexts shared as WebEngine wants
void eui_web_prepare() {
  QWebEngineUrlScheme s(Scheme);
  s.setSyntax(QWebEngineUrlScheme::Syntax::Host);
  QWebEngineUrlScheme::Flags flags = QWebEngineUrlScheme::SecureScheme | QWebEngineUrlScheme::LocalAccessAllowed |
                                     QWebEngineUrlScheme::CorsEnabled;
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 6, 0)
  flags |= QWebEngineUrlScheme::FetchApiAllowed;   // fetch() of the site's own files; XMLHttpRequest only before
#endif
  s.setFlags(flags);
  QWebEngineUrlScheme::registerScheme(s);
  QCoreApplication::setAttribute(Qt::AA_ShareOpenGLContexts);
}

// a guest in node `id`, its page at `url` (everyui-embed://site/page?embed=id)
void eui_web_embed(uint64_t id, const char *url, const char *name) {
  Node *n = node(id);
  if (!n || guests.contains(id)) return;
  if (!files) {
    files = new Files;
    QWebEngineProfile::defaultProfile()->installUrlSchemeHandler(Scheme, files);
  }
  auto *g = new Guest;
  g->view = new QWebEngineView(n->widget);
  g->page = new Page(id, QWebEngineProfile::defaultProfile(), g->view);
  g->page->setBackgroundColor(Qt::transparent);
  g->view->setPage(g->page);
  g->view->setContextMenuPolicy(Qt::NoContextMenu);
  g->view->setProperty("euiEmbed", QString::fromUtf8(name));
  g->view->setGeometry(n->widget->rect());
  auto *follow = new Follow(id);
  follow->setParent(g->view);
  n->widget->installEventFilter(follow);
  g->view->installEventFilter(follow);
  if (g->view->focusProxy()) g->view->focusProxy()->installEventFilter(follow);
  QObject::connect(g->page, &QWebEnginePage::loadFinished, g->view, [id](bool ok) {
    Guest *k = guests.value(id);
    if (!k || !ok) return;
    k->page->runJavaScript(connect);
    k->loaded = true;
    for (const QString &js : k->waiting) k->page->runJavaScript(js);
    k->waiting.clear();
  });
  guests[id] = g;
  g->view->load(QUrl(QString::fromUtf8(url)));
  g->view->show();
}

// words to the guest's channel (everyuiEmbed.receive), held until its page has loaded
void eui_web_run(uint64_t id, const char *script) {
  Guest *g = guests.value(id);
  if (!g) return;
  QString js = QString::fromUtf8(script);
  if (g->loaded) g->page->runJavaScript(js);
  else g->waiting << js;
}

void eui_web_focus(uint64_t id, int32_t on) {
  if (Guest *g = guests.value(id)) {
    if (on) g->view->setFocus(Qt::OtherFocusReason);
    else if (Node *r = node(root)) r->widget->setFocus(Qt::OtherFocusReason);
  }
}

void eui_web_release(uint64_t id) {
  if (Guest *g = guests.take(id)) {
    g->view->setPage(nullptr);
    g->page->deleteLater();
    g->view->deleteLater();
    delete g;
  }
}

// the answer to request `job`: its bytes and their type
void eui_web_reply(uint64_t job, const uint8_t *bytes, size_t length, const char *mime) {
  if (!files) return;
  QWebEngineUrlRequestJob *j = files->jobs.take(job);
  if (!j) return;
  auto *buffer = new QBuffer(j);
  buffer->setData(reinterpret_cast<const char *>(bytes), qsizetype(length));
  buffer->open(QIODevice::ReadOnly);
  j->reply(QByteArray(mime), buffer);
}

}  // extern "C"
