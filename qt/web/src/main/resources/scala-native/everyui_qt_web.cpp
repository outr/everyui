// Web guests in embeds (EveryUI's Embed: an editor, a terminal) on Qt WebEngine: a QWebEngineView filling its embed's
// node, its site's files asked of the program through a scheme of the app's own (everyui-embed://<site>/<path>), the
// guest's words to the host by the console (javaScriptConsoleMessage), the host's by runJavaScript. Optional: only an
// app built with the qtWeb module has it (everyui.render.QtWebGuest finds it). It is a library of its own,
// libeveryui_qt_web.so, loaded as the first guest is made, so a window that never makes one maps no Qt WebEngine; and
// the web engine starts later still, with the first view, each made as its node is first shown, so an embed made for
// a screen not yet on view starts none of it.
//
// A view is drawn under what EveryUI draws over it (a dialog, a menu, a toast, a tip, the sheet a dialog dims the
// screen with), as anything of the app's own is. Qt draws a web view's picture apart from the window's other widgets
// and puts it in place as the window goes to the screen: under them, through a hole it leaves for it, or, where the
// view is seen through (its page's background clear), over all of them, which put every overlay under the guest. So
// the page is never seen through: its background is the colour the embed sits on (`backdrop`: the boxes' colours
// under it laid one over another, the window's white under all), kept as those change, and nothing of the view stacks
// on top (`under`).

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
#include <QTimer>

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

struct Follow;

// a guest: its view and page once its node has been shown (none until then), what it loads, and what waits for it
struct Guest {
  QWebEngineView *view = nullptr;
  Page *page = nullptr;
  Follow *follow = nullptr;
  QString url, name;
  bool loaded = false;
  bool focus = false;   // the focus, as last asked: given to the view as it is made
  QColor backdrop;      // the page's background, as last given
  QStringList waiting;
};
QHash<uint64_t, Guest *> guests;

void make(uint64_t id);
void under(Guest *g);

// `top` laid over `under` (source over), both opaque or not
QColor over(const QColor &top, const QColor &under) {
  const double a = top.alphaF(), b = under.alphaF() * (1 - a), out = a + b;
  if (out <= 0) return QColor(0, 0, 0, 0);
  auto mix = [&](double t, double u) { return (t * a + u * b) / out; };
  return QColor::fromRgbF(float(mix(top.redF(), under.redF())), float(mix(top.greenF(), under.greenF())),
                          float(mix(top.blueF(), under.blueF())), float(out));
}

// what a box lays down where it has no picture of its own: its background, a gradient's stops averaged
QColor ground(const Node &n) {
  if (n.gradient.kind && !n.gradient.stops.empty()) {
    double r = 0, g = 0, b = 0, a = 0;
    for (const auto &s : n.gradient.stops) {
      r += s.second.redF(); g += s.second.greenF(); b += s.second.blueF(); a += s.second.alphaF();
    }
    const double k = double(n.gradient.stops.size());
    return QColor::fromRgbF(float(r / k), float(g / k), float(b / k), float(a / k));
  }
  return n.background.isValid() ? n.background : QColor(0, 0, 0, 0);
}

// the colour embed `id` sits on: the window's white, and over it the ground of every box from the root down to the
// embed's own, opaque
QColor backdrop(uint64_t id) {
  std::vector<const Node *> chain;
  for (Node *n = node(id); n; n = n->parent ? node(n->parent) : nullptr) chain.push_back(n);
  QColor c = window ? window->palette().color(QPalette::Window) : QColor(Qt::white);
  c.setAlpha(255);
  for (auto it = chain.rbegin(); it != chain.rend(); ++it) c = over(ground(**it), c);
  c.setAlpha(255);
  return c;
}

// each guest's page given the colour its embed sits on now, where that changed
void restyle() {
  for (auto it = guests.begin(); it != guests.end(); ++it) {
    Guest *g = it.value();
    if (!g->page) continue;
    QColor c = backdrop(it.key());
    if (c != g->backdrop) {
      g->backdrop = c;
      g->page->setBackgroundColor(c);
      under(g);
    }
  }
}

// a backdrop changed somewhere (onBackdrop): the pages given their colours once, after what changed it is done
bool restyling = false;
void restyleLater() {
  if (restyling || guests.isEmpty()) return;
  restyling = true;
  QTimer::singleShot(0, [] {
    restyling = false;
    restyle();
  });
}

// the view made as its node is first shown; then the view following the node's size, and the focus coming into the
// view or leaving it said
struct Follow : QObject {
  uint64_t id;
  explicit Follow(uint64_t id) : id(id) {}
  bool eventFilter(QObject *o, QEvent *e) override {
    Guest *g = guests.value(id);
    if (!g) return false;
    if (!g->view) {
      if (e->type() == QEvent::Show) make(id);
      return false;
    }
    if (e->type() == QEvent::Resize && o == g->view->parentWidget()) g->view->setGeometry(g->view->parentWidget()->rect());
    if (e->type() == QEvent::ChildPolished && o == g->view) under(g);   // its picture's widget made, or made again
    if (e->type() == QEvent::FocusIn || e->type() == QEvent::FocusOut)
      emitEvent(id, EUI_WEB_FOCUS, e->type() == QEvent::FocusIn ? 1 : 0, 0);
    return false;
  }
};

// guest `g`'s view's own widgets, which Qt WebEngine makes as its page first loads (the picture's, the view's focus
// proxy): none stacked over the window's other widgets (Qt::WA_AlwaysStackOnTop, which Qt WebEngine sets where the
// page is seen through), so its picture goes under them, through the hole Qt leaves; and each followed, so the focus
// coming into the proxy (a click in the guest) is said as the view's (the proxy was not there as the view was made, and
// a guest's click never brought the app's focus to its embed)
void under(Guest *g) {
  if (!g->view) return;
  for (QWidget *w : g->view->findChildren<QWidget *>()) {
    if (w->testAttribute(Qt::WA_AlwaysStackOnTop)) w->setAttribute(Qt::WA_AlwaysStackOnTop, false);
    w->installEventFilter(g->follow);   // (once: a filter installed again is only moved to the front)
  }
}

const char *connect = R"((function () {
  everyuiEmbed.connect(function (text) { console.debug('\u0001everyui:' + text); });
  window.addEventListener('error', function (e) { console.error('uncaught: ' + e.message); });
})();)";

// the embeds' scheme, registered before the web engine starts (its first profile, the first view's); WebEngine asks
// for it before the application only where the engine starts with the application, which it does not here
void registerScheme() {
  QWebEngineUrlScheme s(Scheme);
  s.setSyntax(QWebEngineUrlScheme::Syntax::Host);
  QWebEngineUrlScheme::Flags flags = QWebEngineUrlScheme::SecureScheme | QWebEngineUrlScheme::LocalAccessAllowed |
                                     QWebEngineUrlScheme::CorsEnabled;
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 6, 0)
  flags |= QWebEngineUrlScheme::FetchApiAllowed;   // fetch() of the site's own files; XMLHttpRequest only before
#endif
  s.setFlags(flags);
  QWebEngineUrlScheme::registerScheme(s);
}

// guest `id`'s view, made in its node and its page loading: the web engine started with the first
void make(uint64_t id) {
  Guest *g = guests.value(id);
  Node *n = node(id);
  if (!g || g->view || !n) return;
  if (!files) {
    registerScheme();
    files = new Files;
    QWebEngineProfile::defaultProfile()->installUrlSchemeHandler(Scheme, files);
    onBackdrop(restyleLater);
    // the views (their pages with them) let go as the loop ends, before the application, whose end stops the engine
    onQuit([] {
      for (Guest *g : guests) {
        delete g->view;
        g->view = nullptr;
        g->page = nullptr;
        g->loaded = false;
      }
    });
  }
  g->view = new QWebEngineView(n->widget);
  g->page = new Page(id, QWebEngineProfile::defaultProfile(), g->view);
  g->backdrop = backdrop(id);
  g->page->setBackgroundColor(g->backdrop);
  g->view->setPage(g->page);
  g->view->setContextMenuPolicy(Qt::NoContextMenu);
  g->view->setProperty("euiEmbed", g->name);
  g->view->setGeometry(n->widget->rect());
  g->view->installEventFilter(g->follow);
  QObject::connect(g->page, &QWebEnginePage::loadFinished, g->view, [id](bool ok) {
    Guest *k = guests.value(id);
    if (!k) return;
    under(k);   // (the view's picture is made as its page first loads)
    if (!ok) return;
    k->page->runJavaScript(connect);
    k->loaded = true;
    for (const QString &js : k->waiting) k->page->runJavaScript(js);
    k->waiting.clear();
  });
  g->view->load(QUrl(g->url));
  g->view->show();
  if (g->focus) g->view->setFocus(Qt::OtherFocusReason);
  under(g);
}

}  // namespace
}  // namespace eui

using namespace eui;

extern "C" {

// a guest in node `id`, its page at `url` (everyui-embed://site/page?embed=id): its view made now if the node is
// shown, else as it is first shown
void eui_web_embed(uint64_t id, const char *url, const char *name) {
  Node *n = node(id);
  if (!n || guests.contains(id)) return;
  auto *g = new Guest;
  g->url = QString::fromUtf8(url);
  g->name = QString::fromUtf8(name);
  g->follow = new Follow(id);
  g->follow->setParent(n->widget);
  n->widget->installEventFilter(g->follow);
  guests[id] = g;
  if (n->widget->isVisible()) make(id);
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
    g->focus = on != 0;
    if (!g->view) return;
    if (on) g->view->setFocus(Qt::OtherFocusReason);
    else if (Win *w = winOf(id); w && node(w->root)) node(w->root)->widget->setFocus(Qt::OtherFocusReason);   // its window's
  }
}

void eui_web_release(uint64_t id) {
  if (Guest *g = guests.take(id)) {
    if (Node *n = node(id)) n->widget->removeEventFilter(g->follow);
    g->follow->deleteLater();
    if (g->view) {
      g->view->setPage(nullptr);
      if (g->page) g->page->deleteLater();
      g->view->deleteLater();
    }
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
