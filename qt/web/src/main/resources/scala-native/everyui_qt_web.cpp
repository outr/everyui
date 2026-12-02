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
//
// Under the quick renderer (DESIGN.md: "Embeds on Quick") a guest is no widget: it is Qt WebEngine Quick's
// WebEngineView, an item in the window's scene graph like any other (made from a QML component by a QML engine of
// the module's own, made with the first guest), its page drawn as a texture where the embed's item stands, under the
// embed's children and everything stacked above it. So EveryUI's overlays are drawn over it as over anything, and its
// page is seen through where it is clear (a guest's background is transparent: `MonacoEditor(transparent = true)`
// shows what is behind it), with no colour of the backdrop's and no widget kept from stacking on top, both raster's
// alone. Its input is its own: the layer's input hands it, through the window's own delivery, a person's pointer and
// wheel where its embed's node is what lies on top, and its keys while it has the focus, which the program hears first
// as on its embed (Platform.keyEmbed); a key the page leaves unhandled comes back to the item it hangs in (`host`) and
// is the app's.

#include "everyui_qt.h"

#include <QBuffer>
#include <QCryptographicHash>
#include <QCoreApplication>
#include <QDir>
#include <QEventLoop>
#include <QEvent>
#include <QHash>
#include <QWebEngineDownloadRequest>
#include <QWebEnginePage>
#include <QWebEngineProfile>
#include <QWebEngineScript>
#include <QWebEngineScriptCollection>
#include <QWebEngineSettings>
#include <QWebEngineUrlRequestJob>
#include <QWebEngineUrlScheme>
#include <QtWebEngineCore/qtwebenginecoreversion.h>
#include <QWebEngineUrlSchemeHandler>
#include <QWebEngineView>
#include <memory>
#include <QTimer>
#include <QQmlComponent>
#include <QQmlContext>
#include <QQmlEngine>
#include <QQmlPropertyMap>
#include <QQuickItem>
#include <QQuickWindow>
#include <QtWebEngineQuick/QQuickWebEngineProfile>
#include <QLibraryInfo>
#include <QPointer>
#include <QVersionNumber>
#include <functional>

#include "everyui_qt_view.h"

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

const QString &markOf(uint64_t id);

// what a guest's console said: words for the host (EUI_WEB_MESSAGE 0), else the page's own (1). A WebView's page
// (`eui_web_page`) speaks with its own mark, which its top document's script alone knows (a frame's console says
// nothing for the page): what its bridge was handed (0), the reply to an ask (2: "session\nid\nreply") and what a frame
// in it posted (3: "origin\nmessage")
void told(uint64_t id, const QString &message, int line, const QString &source) {
  const QString &mark = markOf(id);
  if (!mark.isEmpty()) {
    if (message.startsWith(mark) && message.size() > mark.size()) {
      const QChar kind = message.at(mark.size());
      const QString text = message.mid(mark.size() + 1);
      const double a = kind == 's' ? 0 : kind == 'r' ? 2 : kind == 'f' ? 3 : -1;
      if (a >= 0) emitEvent(id, EUI_WEB_MESSAGE, a, 0, &text);
    } else {
      QString said = QString("%1 (%2:%3)").arg(message, source).arg(line);
      emitEvent(id, EUI_WEB_MESSAGE, 1, 0, &said);
    }
    return;
  }
  if (message.startsWith(Said)) {
    QString text = message.mid(Said.size());
    emitEvent(id, EUI_WEB_MESSAGE, 0, 0, &text);
  } else {
    QString said = QString("%1 (%2:%3)").arg(message, source).arg(line);
    emitEvent(id, EUI_WEB_MESSAGE, 1, 0, &said);
  }
}

// a WebView's sandbox, as `eui_web_sandbox` gives it: sandboxed at all, then what it allows
enum Allow { Sandboxed = 1, Scripts = 2, SameOrigin = 4, Forms = 8, Popups = 16, Downloads = 32 };

bool formsRefused(uint64_t id);
bool popupsAllowed(uint64_t id);
bool pageAllowed(uint64_t id, const QUrl &url);

struct Page : QWebEnginePage {
  uint64_t id;
  Page(uint64_t id, QWebEngineProfile *p, QObject *parent) : QWebEnginePage(p, parent), id(id) {}
protected:
  void javaScriptConsoleMessage(JavaScriptConsoleMessageLevel, const QString &message, int line, const QString &source) override {
    told(id, message, line, source);
  }
  // a form a sandboxed page posts goes nowhere without "allow-forms", as in a sandboxed frame; and a sandboxed page goes
  // only where a page may (`pageAllowed`)
  bool acceptNavigationRequest(const QUrl &url, NavigationType type, bool main) override {
    if (type == NavigationTypeFormSubmitted && formsRefused(id)) return false;
    if (!pageAllowed(id, url)) return false;
    return QWebEnginePage::acceptNavigationRequest(url, type, main);
  }
  // a new window (`window.open`, a link to `_blank`) replaces the page where its sandbox allows popups, as Android's
  QWebEnginePage *createWindow(WebWindowType) override { return popupsAllowed(id) ? this : nullptr; }
};

struct Follow;

// a guest: its view and page once its node has been shown (none until then), what it loads, and what waits for it
struct Guest {
  uint64_t id = 0;
  QWebEngineView *view = nullptr;
  Page *page = nullptr;
  Follow *follow = nullptr;
  QString url, name;
  bool loaded = false;
  bool focus = false;   // the focus, as last asked: given to the view as it is made
  QColor backdrop;      // the page's background, as last given
  QStringList waiting;
  // under the quick renderer: its WebEngineView item, what it hangs in (in the embed's item), its context and what it
  // says (its console's words and its loading, by QML's handlers written into the map)
  QQuickItem *item = nullptr;
  QQuickItem *host = nullptr;
  QQmlContext *context = nullptr;
  QQmlPropertyMap *heard = nullptr;
  // a WebView's page (`eui_web_page`) rather than an embed's site: its console's mark, the script run at the start of
  // each of its documents, who it says is asking, its sandbox (Allow) and whether it is drawn clear
  bool isPage = false;
  QString mark, script, agent;
  int sandbox = 0;
  bool clear = false;
};
QHash<uint64_t, Guest *> guests;
const QString &markOf(uint64_t id) {
  static const QString none;
  Guest *g = guests.value(id);
  return g ? g->mark : none;
}
bool formsRefused(uint64_t id) {
  Guest *g = guests.value(id);
  return g && (g->sandbox & Sandboxed) && !(g->sandbox & Forms);
}
bool popupsAllowed(uint64_t id) {
  Guest *g = guests.value(id);
  return g && g->isPage && (!(g->sandbox & Sandboxed) || (g->sandbox & Popups));
}
// Where a sandboxed page may go, as on Android and iOS: to a page (`http:`, `https:`, `data:`, `blob:`, `about:`) or
// back to the address the app gave it, and nowhere that would hand the machine something else (`mailto:`, a scheme of
// another program's, a file it was not given), in its own document or a frame in it. Unsandboxed, it goes where a
// browser's tab goes.
bool pageAllowed(uint64_t id, const QUrl &url) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || !(g->sandbox & Sandboxed)) return true;
  static const QStringList pages = {"http", "https", "data", "blob", "about"};
  return pages.contains(url.scheme().toLower()) || url == QUrl(g->url);
}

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

// the QML engine the quick renderer's guests are made by, and their component: a WebEngineView whose page is seen
// through where it is clear, telling what its console says and how its loading goes by writing them into its
// context's `heard` (numbered, so the same words said twice are told twice); no context menu of its own, as
// raster's has none
QQmlEngine *engine = nullptr;
QQmlComponent *component = nullptr;
const char *guestQml = R"(import QtQml
import QtWebEngine
WebEngineView {
  id: root
  property int told: 0
  property bool formsRefused: false
  property bool popupsAllowed: false
  property bool sandboxedPage: false
  property string given: ""
  backgroundColor: "transparent"
  settings.pdfViewerEnabled: true
  settings.pluginsEnabled: true
  onJavaScriptConsoleMessage: (level, message, line, source) => { heard.said = [++told, level, message, line, source] }
  onLoadingChanged: (info) => { heard.loading = [++told, info.status] }
  onContextMenuRequested: (request) => { request.accepted = true }
  onNavigationRequested: (request) => {
    const form = formsRefused && request.navigationType === WebEngineNavigationRequest.FormSubmittedNavigation
    if (form || !pageAllowed(String(request.url))) {
      if (typeof request.reject === "function") request.reject(); else request.action = WebEngineNavigationRequest.IgnoreRequest
    }
  }
  // where a sandboxed page may go (everyui_qt_web.cpp's pageAllowed)
  function pageAllowed(to) {
    if (!sandboxedPage) return true
    const scheme = to.substring(0, Math.max(0, to.indexOf(":"))).toLowerCase()
    return ["http", "https", "data", "blob", "about"].indexOf(scheme) >= 0 || to === given
  }
  Connections {
    target: root.profile
    function onDownloadRequested(download) {
      if (download.view === undefined || download.view === root) heard.download = [++root.told, download]
    }
  }
  onNewWindowRequested: (request) => { if (popupsAllowed) url = request.requestedUrl }
  function setScript(source) {
    userScripts.clear()
    if (source.length === 0) return
    var s = WebEngine.script()
    s.name = "everyui"
    s.sourceCode = source
    s.injectionPoint = WebEngineScript.DocumentCreation
    s.worldId = WebEngineScript.MainWorld
    s.runOnSubframes = false
    userScripts.insert(s)
  }
})";

void loaded(uint64_t id, bool ok);
QColor backdrop(uint64_t id);

// A security key's request on a page (Qt WebEngine's WebAuthn UX: QWebEngineWebAuthUxRequest, Qt 6.7 and later), the
// page's own, kept while it lasts and told to the program as it changes (EUI_WEB_AUTH: a its state as Qt numbers it,
// text the site, then what that state needs, a line each), which answers it (eui_web_auth): an account chosen, a PIN,
// cancelled, tried again. One at a time a guest: another ends the one before. Reached through Qt's meta-objects (the
// page's signal by its name, the request's properties and slots), not its headers: the layer is built against Qt 6.4's
// as well (the JVM edition's floor), and runs with a Qt that has them (the bundle's), where it is heard; under a Qt
// before 6.7 there are none, and a page's request is Qt WebEngine's alone.
QHash<uint64_t, QPointer<QObject>> auths;

void tellAuth(uint64_t id, QObject *r) {
  // NotStarted 0, SelectAccount 1, CollectPin 2, FinishTokenCollection 3, RequestFailed 4, Cancelled 5, Completed 6
  const int state = r->property("state").toInt();
  QStringList lines{r->property("relyingPartyId").toString()};
  if (state == 1) lines << r->property("userNames").toStringList();
  else if (state == 2) {
    const QVariant pin = r->property("pinRequest");
    const QMetaObject *gadget = pin.metaType().metaObject();
    for (const char *name : {"reason", "error", "minPinLength", "remainingAttempts"}) {
      const int at = gadget ? gadget->indexOfProperty(name) : -1;
      lines << QString::number(at < 0 ? 0 : gadget->property(at).readOnGadget(pin.constData()).toInt());
    }
  } else if (state == 4) lines << QString::number(r->property("requestFailureReason").toInt());
  if ((state == 5 || state == 6) && auths.value(id) == r) auths.remove(id);
  QString text = lines.join(QChar('\n'));
  emitEvent(id, EUI_WEB_AUTH, double(state), 0, &text);
}

// what hears a signal by its index, with no moc (as QSignalSpy does): a QObject whose one method past QObject's is
// `heard`, given the signal's first argument
struct AuthHeard : QObject {
  std::function<void(void *)> heard;
  AuthHeard(QObject *sender, int signal, std::function<void(void *)> f) : QObject(sender), heard(std::move(f)) {
    QMetaObject::connect(sender, signal, this, QObject::staticMetaObject.methodCount(), Qt::DirectConnection, nullptr);
  }
  int qt_metacall(QMetaObject::Call call, int at, void **args) override {
    at = QObject::qt_metacall(call, at, args);
    if (at < 0) return at;
    if (call == QMetaObject::InvokeMetaMethod) {
      if (at == 0) heard(args[1]);
      --at;
    }
    return at;
  }
};

void webAuth(uint64_t id, QObject *r) {
  if (!r) return;
  if (QObject *before = auths.value(id); before && before != r) QMetaObject::invokeMethod(before, "cancel");
  auths[id] = r;
  const int changed = r->metaObject()->indexOfSignal("stateChanged(QWebEngineWebAuthUxRequest::WebAuthUxState)");
  if (changed >= 0) new AuthHeard(r, changed, [id, r](void *) { tellAuth(id, r); });
  tellAuth(id, r);
}

// a raster page's security key requests heard, where the Qt it runs with has them
void hearAuth(uint64_t id, QWebEnginePage *page) {
  const int asked = page->metaObject()->indexOfSignal("webAuthUxRequested(QWebEngineWebAuthUxRequest*)");
  if (asked >= 0) new AuthHeard(page, asked, [id](void *arg) { webAuth(id, *reinterpret_cast<QObject **>(arg)); });
}

// the quick renderer's guest, with its security key requests heard where the Qt it runs with has them (6.7 and later)
QByteArray guestSource() {
  QByteArray source(guestQml);
  if (QLibraryInfo::version() >= QVersionNumber(6, 7))
    source.replace("  function setScript(", "  onWebAuthUxRequested: (request) => { heard.webauth = [++told, request] }\n  function setScript(");
  return source;
}

// The profile a WebView's page loads in: one of the app's own, kept on disk where Qt WebEngine keeps a named profile
// (QtWebEngine/pages under the app's data, `QStandardPaths::AppDataLocation`), so a sign-in made in a page lasts from
// one run to the next, as a browser's does, and none of it is shared with the embeds (an editor, a terminal), which
// run in Qt WebEngine's default. A page asking as an `agent` of its own has a profile of that agent's (Qt WebEngine
// says who is asking for a profile, not a page), kept on disk beside it (pages-<the agent's hash>) and for every page
// of that agent. What is downloaded in each is heard (`download`).
void download(QWebEngineDownloadRequest *d);
void download(Guest *g, QWebEngineDownloadRequest *d);
QString storageFor(const QString &agent) {
  if (agent.isEmpty()) return "pages";
  const QByteArray hash = QCryptographicHash::hash(agent.toUtf8(), QCryptographicHash::Sha1).toHex().left(16);
  return "pages-" + QString::fromLatin1(hash);
}
QWebEngineProfile *profileFor(const QString &agent) {
  static QHash<QString, QWebEngineProfile *> made;
  QWebEngineProfile *p = made.value(agent);
  if (!p) {
    p = new QWebEngineProfile(storageFor(agent), qApp);
    if (!agent.isEmpty()) p->setHttpUserAgent(agent);
    made[agent] = p;
    QObject::connect(p, &QWebEngineProfile::downloadRequested, p, [](QWebEngineDownloadRequest *d) { download(d); });
  }
  return p;
}
QQuickWebEngineProfile *quickProfileFor(const QString &agent) {
  static QHash<QString, QQuickWebEngineProfile *> made;
  QQuickWebEngineProfile *p = made.value(agent);
  if (!p) {
    p = new QQuickWebEngineProfile(qApp);
    p->setStorageName(storageFor(agent));
    p->setOffTheRecord(false);
    if (!agent.isEmpty()) p->setHttpUserAgent(agent);
    made[agent] = p;
  }
  return p;
}

// a download a page asked for: the guest whose page it is, a WebView's whose sandbox allows it, saved into a folder of
// the program's own and told as it starts (EUI_WEB_DOWNLOAD: a its number, b 0, "url\nname\nmime\nsize", the size -1
// where the answer did not say) and as it ends (b 1 with the file's path, 2 failed); anything else is refused. Raster's
// are heard of the profile and found by their page; the quick renderer's by the view, in QML (its download request's
// class is not public before Qt 6.5)
void download(QWebEngineDownloadRequest *d) {
  Guest *g = nullptr;
  for (Guest *k : guests)
    if (k->page && d->page() == k->page) g = k;
  download(g, d);
}
void download(Guest *g, QWebEngineDownloadRequest *d) {
  static double made = 0;
  if (!d) return;
  if (!g || !g->isPage || ((g->sandbox & Sandboxed) && !(g->sandbox & Downloads)) || d->isSavePageDownload()) {
    d->cancel();
    return;
  }
  const uint64_t id = g->id;
  const double number = ++made;
  const QString dir = QDir::temp().filePath(QString("everyui-downloads-%1/%2").arg(QCoreApplication::applicationPid()).arg(qint64(number)));
  QDir().mkpath(dir);
  d->setDownloadDirectory(dir);
  QString name = d->downloadFileName().isEmpty() ? d->suggestedFileName() : d->downloadFileName();
  if (name.isEmpty()) name = "download";
  d->setDownloadFileName(name);
  QString about = d->url().toString() + "\n" + d->suggestedFileName() + "\n" + d->mimeType() + "\n" +
                  QString::number(d->totalBytes() > 0 ? d->totalBytes() : -1);
  emitEvent(id, EUI_WEB_DOWNLOAD, number, 0, &about);
  QObject::connect(d, &QWebEngineDownloadRequest::isFinishedChanged, d, [d, id, number, dir, name] {
    if (!d->isFinished()) return;
    QString path = QDir(dir).filePath(name);
    emitEvent(id, EUI_WEB_DOWNLOAD, number, d->state() == QWebEngineDownloadRequest::DownloadCompleted ? 1 : 2, &path);
  });
  d->accept();
}

// a WebView's page as its settings say: script, storage, new windows and files by its sandbox; the PDF viewer and the
// plugins it is one of on for every guest (a page shows a PDF as a browser does); its document's script; drawn clear
// (raster: in the colour it sits on, as an embed's page) or on black
void settle(Guest *g) {
  const bool sandboxed = g->sandbox & Sandboxed;
  auto allows = [&](int flag) { return !sandboxed || (g->sandbox & flag); };
  if (g->page) {
    QWebEngineSettings *s = g->page->settings();
    s->setAttribute(QWebEngineSettings::PluginsEnabled, true);
    s->setAttribute(QWebEngineSettings::PdfViewerEnabled, true);
    if (!g->isPage) return;
    s->setAttribute(QWebEngineSettings::JavascriptEnabled, allows(Scripts));
    s->setAttribute(QWebEngineSettings::LocalStorageEnabled, allows(SameOrigin));
    s->setAttribute(QWebEngineSettings::JavascriptCanOpenWindows, sandboxed && allows(Popups));
    s->setAttribute(QWebEngineSettings::LocalContentCanAccessFileUrls, !sandboxed);
    g->page->scripts().clear();
    if (!g->script.isEmpty()) {
      QWebEngineScript script;
      script.setName("everyui");
      script.setSourceCode(g->script);
      script.setInjectionPoint(QWebEngineScript::DocumentCreation);
      script.setWorldId(QWebEngineScript::MainWorld);
      script.setRunsOnSubFrames(false);
      g->page->scripts().insert(script);
    }
    g->backdrop = g->clear ? backdrop(g->id) : QColor(Qt::black);
    g->page->setBackgroundColor(g->backdrop);
  } else if (g->item && g->isPage) {
    if (QObject *s = g->item->property("settings").value<QObject *>()) {
      s->setProperty("javascriptEnabled", allows(Scripts));
      s->setProperty("localStorageEnabled", allows(SameOrigin));
      s->setProperty("javascriptCanOpenWindows", sandboxed && allows(Popups));
      s->setProperty("localContentCanAccessFileUrls", !sandboxed);
    }
    g->item->setProperty("formsRefused", sandboxed && !(g->sandbox & Forms));
    g->item->setProperty("popupsAllowed", !sandboxed || (g->sandbox & Popups));
    g->item->setProperty("sandboxedPage", sandboxed);
    g->item->setProperty("given", QUrl(g->url).toString());
    g->item->setProperty("backgroundColor", g->clear ? QColor(Qt::transparent) : QColor(Qt::black));
    QMetaObject::invokeMethod(g->item, "setScript", Q_ARG(QVariant, QVariant(g->script)));
  }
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
    if (!g->page) continue;   // (a quick guest is seen through: it takes no colour)
    if (g->isPage && !g->clear) continue;   // (a WebView's page not drawn clear is on black)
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
    if (g->item) {   // the quick renderer's: the focus leaving its embed's node leaves the guest
      if (e->type() == QEvent::FocusOut && g->item->hasActiveFocus() && g->item->window())
        g->item->window()->contentItem()->forceActiveFocus();
      return false;
    }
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
  static bool done = false;
  if (done) return;
  done = true;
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


// What the engine plays, by its own answer: a page of the module's own (in a profile of its own, kept in memory, never
// shown) asked `canPlayType` of an audio or a video element, once for each type, waited for in a loop of its own (the
// engine started for it, which the first page would start), at most fifteen seconds. Qt WebEngine as Qt's own binaries
// and the bundle ship it is built without the codecs a licence is owed for (no H.264, no AAC, no MP4 at all), and a
// Linux distribution's often with them, so it is asked rather than told.
QWebEnginePage *prober = nullptr;
bool probeLoaded = false;
void probeGone() {
  if (!prober) return;
  QWebEngineProfile *profile = prober->profile();
  delete prober;
  delete profile;
  prober = nullptr;
  probeLoaded = false;
}
struct Asked {
  QString answer;
  bool done = false;
  QEventLoop *loop = nullptr;   // while it is waited for (an answer after the wait gave up finds none)
};
// what `wait` is for, waited for: a page's loading, a script's answer
bool probeWait(const std::shared_ptr<Asked> &asked) {
  if (asked->done) return true;
  QEventLoop loop;
  QTimer limit;
  limit.setSingleShot(true);
  QObject::connect(&limit, &QTimer::timeout, &loop, &QEventLoop::quit);
  limit.start(15000);
  asked->loop = &loop;
  loop.exec(QEventLoop::ExcludeUserInputEvents);
  asked->loop = nullptr;
  return asked->done;
}
void probeDone(const std::shared_ptr<Asked> &asked, const QString &answer) {
  asked->answer = answer;
  asked->done = true;
  if (asked->loop) asked->loop->quit();
}
// the page made, and loaded, once
bool probeReady() {
  if (probeLoaded) return true;
  if (prober) return false;   // (it came to nothing before)
  registerScheme();
  auto *profile = new QWebEngineProfile(qApp);
  prober = new QWebEnginePage(profile, profile);
  onQuit(probeGone);
  auto asked = std::make_shared<Asked>();
  QObject::connect(prober, &QWebEnginePage::loadFinished, prober, [asked](bool ok) { probeDone(asked, ok ? "1" : "0"); });
  prober->setHtml("<!doctype html><title>everyui</title>", QUrl("about:blank"));
  probeLoaded = probeWait(asked) && asked->answer == "1";
  return probeLoaded;
}
QString probeAsk(const QString &script) {
  if (!probeReady()) return QString();
  auto asked = std::make_shared<Asked>();
  prober->runJavaScript(script, [asked](const QVariant &v) { probeDone(asked, v.toString()); });
  return probeWait(asked) ? asked->answer : QString();
}

// a guest's page loaded (or not): the host's channel connected, and what waited for it run
void loaded(uint64_t id, bool ok) {
  Guest *k = guests.value(id);
  if (!k) return;
  if (k->view) under(k);   // (the view's picture is made as its page first loads)
  if (!ok) {
    if (k->isPage) {
      const QString said = "0";
      emitEvent(id, EUI_WEB_MESSAGE, 4, 0, &said);
    }
    return;
  }
  auto run = [k](const QString &js) {
    if (k->page) k->page->runJavaScript(js);
    else if (k->item) QMetaObject::invokeMethod(k->item, "runJavaScript", Q_ARG(QString, js));
  };
  if (k->isPage) {   // a WebView's page: its loading told (EUI_WEB_MESSAGE 4), and no channel of an embed's
    const QString said = ok ? "1" : "0";
    emitEvent(id, EUI_WEB_MESSAGE, 4, 0, &said);
  } else run(QString::fromUtf8(connect));
  k->loaded = true;
  for (const QString &js : k->waiting) run(js);
  k->waiting.clear();
}

// the views (their pages with them) let go as the loop ends, before the application, whose end stops the engine
void letGoAll() {
  for (Guest *g : guests) {
    delete g->view;
    g->view = nullptr;
    g->page = nullptr;
    if (g->item) {
      if (View *v = viewOf(g->id)) v->embed(g->id, nullptr);
      delete g->item;
      delete g->host;
      g->item = nullptr;
      g->host = nullptr;
    }
    delete g->context;
    g->context = nullptr;
    g->heard = nullptr;
    g->loaded = false;
  }
  delete component;
  component = nullptr;
  delete engine;
  engine = nullptr;
}

// the web engine started with the first guest: the embeds' scheme, and its files asked of the program
void start(bool quick) {
  if (files) return;
  registerScheme();
  files = new Files;
  if (quick) QQuickWebEngineProfile::defaultProfile()->installUrlSchemeHandler(Scheme, files);
  else QWebEngineProfile::defaultProfile()->installUrlSchemeHandler(Scheme, files);
  onBackdrop(restyleLater);
  onQuit(letGoAll);
}

// guest `id`'s WebEngineView, made in its node's item where the quick renderer draws its window: what it says heard,
// its focus said, its page loading
bool makeQuick(uint64_t id, Guest *g, View *v) {
  if (!engine) {
    engine = new QQmlEngine;
    component = new QQmlComponent(engine);
    component->setData(guestSource(), QUrl());
    if (component->isError()) {
      qWarning("EveryUI: a web guest cannot be made under the quick renderer (Qt WebEngine's QML module installed?): %s",
               qPrintable(component->errorString()));
      return false;
    }
  }
  if (component->isError()) return false;
  start(true);
  g->context = new QQmlContext(engine);
#if QT_VERSION >= QT_VERSION_CHECK(6, 11, 0)
  g->heard = QQmlPropertyMap::create(g->context);
#else
  g->heard = new QQmlPropertyMap(g->context);
#endif
  g->context->setContextProperty("heard", g->heard);
  QObject::connect(g->heard, &QQmlPropertyMap::valueChanged, g->context, [id](const QString &key, const QVariant &value) {
    const QVariantList v = value.toList();
    if (key == "said" && v.size() >= 5) told(id, v[2].toString(), v[3].toInt(), v[4].toString());
    // (LoadStartedStatus 0, LoadStoppedStatus 1, LoadSucceededStatus 2, LoadFailedStatus 3)
    if (key == "loading" && v.size() >= 2 && v[1].toInt() >= 1) loaded(id, v[1].toInt() == 2);
    if (key == "download" && v.size() >= 2)
      download(guests.value(id), qobject_cast<QWebEngineDownloadRequest *>(v[1].value<QObject *>()));
    if (key == "webauth" && v.size() >= 2) webAuth(id, v[1].value<QObject *>());
  });
  g->item = qobject_cast<QQuickItem *>(component->create(g->context));
  if (!g->item) {
    qWarning("EveryUI: a web guest's item was not made: %s", qPrintable(component->errorString()));
    delete g->context;
    g->context = nullptr;
    g->heard = nullptr;
    return false;
  }
  // what it hangs in, in the embed's item: a key its page leaves unhandled comes back to it, and is the app's
  g->host = new QQuickItem;
  g->host->setProperty("euiEmbedHost", QVariant::fromValue<qulonglong>(id));
  g->item->setParentItem(g->host);
  g->item->setProperty("euiEmbed", g->name);
  g->item->setProperty("euiEmbedNode", QVariant::fromValue<qulonglong>(id));
  QObject::connect(g->host, &QQuickItem::widthChanged, g->item, [g] { g->item->setWidth(g->host->width()); });
  QObject::connect(g->host, &QQuickItem::heightChanged, g->item, [g] { g->item->setHeight(g->host->height()); });
  // the focus coming into the guest (a click in it) or leaving it said, and the keys then its embed's node's (the
  // layer hands them on to the guest)
  QObject::connect(g->item, &QQuickItem::activeFocusChanged, g->item, [id](bool on) {
    if (Node *n = node(id); n && on && !n->widget->hasFocus()) n->widget->setFocus(Qt::OtherFocusReason);
    emitEvent(id, EUI_WEB_FOCUS, on ? 1 : 0, 0);
  });
  // the pointer, the wheel and the keys at its embed's node, which the layer hands on to the guest; its moves as well
  if (Node *n = node(id)) {
    n->widget->setProperty("euiGuest", true);
    n->widget->setMouseTracking(true);
  }
  v->embed(id, g->host);
  if (g->isPage) g->item->setProperty("profile", QVariant::fromValue(quickProfileFor(g->agent)));
  settle(g);
  if (!g->url.isEmpty()) g->item->setProperty("url", QUrl(g->url));
  if (g->focus) g->item->forceActiveFocus(Qt::OtherFocusReason);
  return true;
}

// guest `id`'s view, made in its node and its page loading: the web engine started with the first
void make(uint64_t id) {
  Guest *g = guests.value(id);
  Node *n = node(id);
  if (!g || g->view || g->item || !n) return;
  if (View *v = viewOf(id); v && makeQuick(id, g, v)) return;
  start(false);
  g->view = new QWebEngineView(n->widget);
  g->page = new Page(id, g->isPage ? profileFor(g->agent) : QWebEngineProfile::defaultProfile(), g->view);
  g->backdrop = backdrop(id);
  g->page->setBackgroundColor(g->backdrop);
  settle(g);
  g->view->setPage(g->page);
  g->view->setContextMenuPolicy(Qt::NoContextMenu);
  g->view->setProperty("euiEmbed", g->name);
  g->view->setGeometry(n->widget->rect());
  g->view->installEventFilter(g->follow);
  hearAuth(id, g->page);
  QObject::connect(g->page, &QWebEnginePage::loadFinished, g->view, [id](bool ok) { loaded(id, ok); });
  if (!g->url.isEmpty()) g->view->load(QUrl(g->url));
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
  g->id = id;
  g->url = QString::fromUtf8(url);
  g->name = QString::fromUtf8(name);
  g->follow = new Follow(id);
  g->follow->setParent(n->widget);
  n->widget->installEventFilter(g->follow);
  guests[id] = g;
  if (n->widget->isVisible()) make(id);
}

// a WebView's page in node `id` (everyui.component.WebView), showing nothing until `eui_web_go`: its console's words
// for the app those starting with `mark`, which its document's script (`eui_web_sandbox`) alone is given; its view
// made now if the node is shown, else as it is first shown
void eui_web_page(uint64_t id, const char *mark) {
  Node *n = node(id);
  if (!n || guests.contains(id)) return;
  auto *g = new Guest;
  g->id = id;
  g->isPage = true;
  g->mark = QString::fromUtf8(mark);
  g->name = "page";
  g->follow = new Follow(id);
  g->follow->setParent(n->widget);
  n->widget->installEventFilter(g->follow);
  guests[id] = g;
  if (n->widget->isVisible()) make(id);
}

// a WebView's page loading `url` (again, if it is the same), what was waiting for the last one let go
void eui_web_go(uint64_t id, const char *url) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage) return;
  g->url = QString::fromUtf8(url);
  g->loaded = false;
  g->waiting.clear();
  if (g->url.isEmpty()) return;
  if (g->view) g->view->load(QUrl(g->url));
  else if (g->item) {
    g->item->setProperty("given", QUrl(g->url).toString());
    g->item->setProperty("url", QUrl(g->url));
  }
}

// who a WebView's page says is asking (empty: the engine's own), for the loads after it: a profile of that agent's
void eui_web_agent(uint64_t id, const char *agent) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || g->agent == QString::fromUtf8(agent)) return;
  g->agent = QString::fromUtf8(agent);
  if (g->view) {   // (a page's profile is its own from its making: a new page in the view, its settings as they were)
    Page *old = g->page;
    g->page = new Page(id, profileFor(g->agent), g->view);
    QObject::connect(g->page, &QWebEnginePage::loadFinished, g->view, [id](bool ok) { loaded(id, ok); });
    g->view->setPage(g->page);
    hearAuth(id, g->page);
    settle(g);
    delete old;
    g->loaded = false;
    if (!g->url.isEmpty()) g->view->load(QUrl(g->url));
  } else if (g->item) {
    g->item->setProperty("profile", QVariant::fromValue(quickProfileFor(g->agent)));
  }
}

// a WebView's sandbox (Allow's flags; 0 none) and the script run at the start of each of its top documents, for the
// loads after them (the app loads the page again)
void eui_web_sandbox(uint64_t id, int32_t flags, const char *script) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage) return;
  g->sandbox = flags;
  g->script = QString::fromUtf8(script);
  settle(g);
}

// a WebView's page drawn clear (1: what is behind it shows where the page is clear; raster's the colour it sits on)
// or on black (0)
void eui_web_clear(uint64_t id, int32_t on) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage) return;
  g->clear = on != 0;
  settle(g);
}

// words to the guest's channel (everyuiEmbed.receive), held until its page has loaded
void eui_web_run(uint64_t id, const char *script) {
  Guest *g = guests.value(id);
  if (!g) return;
  QString js = QString::fromUtf8(script);
  if (!g->loaded) g->waiting << js;
  else if (g->page) g->page->runJavaScript(js);
  else if (g->item) QMetaObject::invokeMethod(g->item, "runJavaScript", Q_ARG(QString, js));
}

void eui_web_focus(uint64_t id, int32_t on) {
  if (Guest *g = guests.value(id)) {
    g->focus = on != 0;
    if (g->item) {   // the quick renderer's: its item's focus, else its window's root's, as raster gives it
      if (on) {
        g->item->forceActiveFocus(Qt::OtherFocusReason);
        if (Node *n = node(id)) n->widget->setFocus(Qt::OtherFocusReason);
      }
      else if (g->item->hasActiveFocus() && g->item->window()) g->item->window()->contentItem()->forceActiveFocus();
      if (!on)
        if (Win *w = winOf(id); w && node(w->root)) node(w->root)->widget->setFocus(Qt::OtherFocusReason);
      return;
    }
    if (!g->view) return;
    if (on) g->view->setFocus(Qt::OtherFocusReason);
    else if (Win *w = winOf(id); w && node(w->root)) node(w->root)->widget->setFocus(Qt::OtherFocusReason);   // its window's
  }
}

void eui_web_release(uint64_t id) {
  if (Guest *g = guests.take(id)) {
    if (QObject *r = auths.take(id)) QMetaObject::invokeMethod(r, "cancel");
    if (Node *n = node(id)) n->widget->removeEventFilter(g->follow);
    g->follow->deleteLater();
    if (g->item) {
      if (View *v = viewOf(id)) v->embed(id, nullptr);
      if (Node *n = node(id)) n->widget->setProperty("euiGuest", QVariant());
      g->item->setParentItem(nullptr);
      g->item->deleteLater();
      g->host->deleteLater();
      g->context->deleteLater();   // (its `heard` with it)
    }
    if (g->view) {
      g->view->setPage(nullptr);
      if (g->page) g->page->deleteLater();
      g->view->deleteLater();
    }
    delete g;
  }
}

// the answer to the security key's request on guest `id`'s page: 0 cancelled, 1 tried again, 2 the account `value` chosen,
// 3 the PIN `value` given (by its slots' names: nothing before Qt 6.7, which tells of none)
void eui_web_auth(uint64_t id, int32_t action, const char *value) {
  QObject *r = auths.value(id);
  if (!r) return;
  const QString v = QString::fromUtf8(value);
  if (action == 0) QMetaObject::invokeMethod(r, "cancel");
  else if (action == 1) QMetaObject::invokeMethod(r, "retry");
  else if (action == 2) QMetaObject::invokeMethod(r, "setSelectedAccount", Q_ARG(QString, v));
  else if (action == 3) QMetaObject::invokeMethod(r, "setPin", Q_ARG(QString, v));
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

extern "C" {

// whether the web engine plays a sound or a video of `type` (with its parameters, `codecs`, as the engine reads them):
// 1 where its own answer is "probably" or "maybe", else 0 (`probeAsk`; known once asked)
int32_t eui_web_plays(const char *type) {
  static QHash<QString, int32_t> known;
  const QString t = QString::fromUtf8(type).trimmed();
  if (auto it = known.constFind(t); it != known.constEnd()) return *it;
  const QString element = t.startsWith("audio/", Qt::CaseInsensitive) ? "audio" : "video";
  QString literal = t;
  literal.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ");
  const QString answer = probeAsk("document.createElement('" + element + "').canPlayType('" + literal + "')");
  const int32_t plays = answer == "probably" || answer == "maybe" ? 1 : 0;
  if (probeLoaded) known.insert(t, plays);
  return plays;
}

}  // extern "C"
