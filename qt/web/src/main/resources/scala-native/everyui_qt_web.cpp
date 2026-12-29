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
// the page is seen through only where it asks to be (a clear WebView, an embed on a translucent ground: a terminal over
// the app's backdrop) and nothing of the app's is drawn over it (`seeThrough`); else its background is the colour the
// embed sits on (`backdrop`: the boxes' colours under it laid one over another, the window's white under all), kept as
// those change, and nothing of the view stacks on top (`under`).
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
#include <QEvent>
#include <QFile>
#include <QHash>
#include <QElapsedTimer>
#include <QWebEngineDownloadRequest>
#include <QWebEngineHistory>
#include <QWebEngineNewWindowRequest>
#include <QWebEnginePage>
#include <QWebEngineProfile>
#include <QWebEngineScript>
#include <QWebEngineScriptCollection>
#include <QWebEngineSettings>
#include <QWebEngineUrlRequestJob>
#include <QRandomGenerator>
#include <QWebEngineUrlScheme>
#include <QtWebEngineCore/qtwebenginecoreversion.h>
#include <QWebEngineUrlSchemeHandler>
#include <QWebEngineView>
#include <algorithm>
#include <csignal>
#include <cmath>
#include <memory>
#include <QRunnable>
#include <QSGRectangleNode>
#include <QThread>
#include <QTime>
#include <QTimer>
#include <QSet>
#include <QUuid>
#include <QQmlComponent>
#include <QQmlContext>
#include <QQmlEngine>
#include <QQmlPropertyMap>
#include <QQuickItem>
#include <QQuickWidget>
#include <QQuickWindow>
#include <QtWebEngineQuick/QQuickWebEngineProfile>
#include <QLibraryInfo>
#include <QPointer>
#include <QVersionNumber>
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 7, 0)
#include <QWebEngineDesktopMediaRequest>
#endif
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 8, 0)
#include <QWebEnginePermission>
#endif
#include <functional>

#include <QMutex>
#include <QOpenGLContext>
#include <QOpenGLFunctions>
#include <QSGImageNode>
#include <QSGNode>
#include <QSGRendererInterface>
#include <QSGTexture>
#include <atomic>
#include <cstdio>
#include <iterator>
#include <utility>
#ifdef __linux__
#include <dlfcn.h>
#endif

#include "everyui_qt_view.h"

namespace eui {
namespace {

const QByteArray Scheme = "everyui-embed";
const QString Said = QString(QChar(1)) + "everyui:";

// the site's files, asked of the program as each is wanted: EUI_WEB_REQUEST with the job's number and its address,
// answered by eui_web_reply, from any thread: at once (what was read ahead), or once a thread of the program's own has
// read it, so no file is read on the thread that draws. A job is answered on this thread (QWebEngineUrlRequestJob is
// this thread's), a reply from another posted to it; one the engine let go of meanwhile (its page gone) is passed over
struct Files : QWebEngineUrlSchemeHandler {
  QHash<quint64, QPointer<QWebEngineUrlRequestJob>> jobs;
  quint64 made = 0;
  void requestStarted(QWebEngineUrlRequestJob *job) override {
    quint64 id = ++made;
    jobs[id] = job;
    QString url = job->requestUrl().toString();
    emitEvent(0, EUI_WEB_REQUEST, double(id), 0, &url);
  }
  // the job's file (no type: none, a 404)
  void answer(quint64 id, const QByteArray &bytes, const QByteArray &mime) {
    QPointer<QWebEngineUrlRequestJob> j = jobs.take(id);
    if (!j) return;
    if (mime.isEmpty()) {
      j->fail(QWebEngineUrlRequestJob::UrlNotFound);
      return;
    }
    auto *buffer = new QBuffer(j);
    buffer->setData(bytes);
    buffer->open(QIODevice::ReadOnly);
    j->reply(mime, buffer);
  }
};
Files *files = nullptr;
// whether a reply from another thread is still posted to the drawing thread: no more once the guests are let go as the
// application ends (`letGoAll`), where the threads that read the files (the program's, which go on to the process's end)
// posted into a loop and an application being let go, and on into C's teardown of Qt's statics
std::mutex replying;
bool repliesTaken = true;

const QString &markOf(uint64_t id);
bool wheelSaid(uint64_t id, const QString &message);

// what a guest's console said: words for the host (EUI_WEB_MESSAGE 0), else the page's own (1). A WebView's page
// (`eui_web_page`) speaks with its own mark, which its top document's script alone knows (a frame's console says
// nothing for the page): what its bridge was handed (0), the reply to an ask (2: "session\nid\nreply") and what a frame
// in it posted (3: "origin\nmessage")
void told(uint64_t id, const QString &message, int line, const QString &source) {
  if (wheelSaid(id, message)) return;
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

// a WebView's sandbox, as `eui_web_sandbox` gives it: sandboxed at all, then each of an iframe's flags it allows
enum Allow {
  Sandboxed = 1, Scripts = 2, SameOrigin = 4, Forms = 8, Popups = 16, Downloads = 32, Modals = 64,
  OrientationLock = 128, PointerLock = 256, PopupsEscape = 512, Presentation = 1024, StorageAccess = 2048,
  TopNavigation = 4096, TopNavigationByUser = 8192, TopNavigationToProtocols = 16384
};
const std::pair<int, const char *> flagNames[] = {
  {Scripts, "allow-scripts"}, {SameOrigin, "allow-same-origin"}, {Forms, "allow-forms"}, {Popups, "allow-popups"},
  {Downloads, "allow-downloads"}, {Modals, "allow-modals"}, {OrientationLock, "allow-orientation-lock"},
  {PointerLock, "allow-pointer-lock"}, {PopupsEscape, "allow-popups-to-escape-sandbox"},
  {Presentation, "allow-presentation"}, {StorageAccess, "allow-storage-access-by-user-activation"},
  {TopNavigation, "allow-top-navigation"}, {TopNavigationByUser, "allow-top-navigation-by-user-activation"},
  {TopNavigationToProtocols, "allow-top-navigation-to-custom-protocols"}};

// A sandboxed WebView's page is framed, as the web frames one: its view shows a document of the program's own (its
// host, from a scheme of the pages' own), and in it the page, in an iframe whose `sandbox` is the app's flags, so
// Chromium keeps it apart exactly as a browser does: an origin of its own (`null`) without "allow-same-origin", so no
// cookies, no storage, no reach into anything of the app's and no file but its own; no script without
// "allow-scripts"; forms, popups, modals, downloads and top navigation only as their flags allow. The host is the
// secure scheme's, as an app's own origin on the web is, but for a page at an `http:` address, which a secure document
// may not frame (Chromium refuses it as mixed content): that one's host is the scheme that is not secure. Both may
// frame a file (a path of the app's own, `Files.source`'s), as their scheme may reach local content.
const QByteArray PageScheme = "everyui-page";
const QByteArray PageSchemeOpen = "everyui-page-open";

bool formsRefused(uint64_t id);
bool popupsAllowed(uint64_t id);
bool sandboxed(uint64_t id);
bool pageAllowed(uint64_t id, const QUrl &url, bool main);
void framed(uint64_t id, const QString &url);
bool asks(uint64_t id);
bool taken(uint64_t id, const QUrl &url, int type);
bool unpressed(uint64_t id, const QUrl &url);
void replaced(uint64_t id, const QUrl &url);

// what a sandboxed page opens in a new window, caught before it goes anywhere: its address, shown in the page's own
// frame, sandboxed as the page is
struct Opened : QWebEnginePage {
  uint64_t id;
  Opened(uint64_t id, QWebEngineProfile *p, QObject *parent) : QWebEnginePage(p, parent), id(id) {}
protected:
  bool acceptNavigationRequest(const QUrl &url, NavigationType, bool) override {
    if (!url.isEmpty() && url.scheme() != "about") framed(id, url.toString());
    deleteLater();
    return false;
  }
};

// what a page whose app is asked of its navigations (`eui_web_asks`) opens in a new window, caught before anything is sent
// to it: the app asked, and what it does not take loaded in the page's place on a turn after, as a new window of a page
// is (a form posted to it is loaded with GET there). A window opened on nothing waits for where its opener sends it
struct Popped : QWebEnginePage {
  uint64_t id;
  Popped(uint64_t id, QWebEngineProfile *p, QObject *parent) : QWebEnginePage(p, parent), id(id) {}
protected:
  bool acceptNavigationRequest(const QUrl &url, NavigationType, bool main) override {
    if (!main || url.isEmpty() || url.scheme() == "about") return true;
    const uint64_t of = id;
    deleteLater();
    if (!taken(of, url, NavigationTypeOther)) QTimer::singleShot(0, [of, url] { replaced(of, url); });
    return false;
  }
};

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
    if (!pageAllowed(id, url, main)) return false;
    // (nothing of this page touched after it is taken: the app may have let the page go as it answered)
    if (main && taken(id, url, type)) return false;
    if (unpressed(id, url)) return false;
    return QWebEnginePage::acceptNavigationRequest(url, type, main);
  }
  // a new window (`window.open`, a link to `_blank`) where its sandbox allows popups: unsandboxed it replaces the page,
  // as Android's does; sandboxed, it is shown in the page's frame, sandboxed as the page is
  QWebEnginePage *createWindow(WebWindowType) override {
    if (!popupsAllowed(id)) return nullptr;
    if (sandboxed(id)) return new Opened(id, profile(), this);
    if (asks(id)) return new Popped(id, profile(), this);
    return this;
  }
};

struct Follow;
struct Kept;

// a guest: its view and page once its node has been shown (none until then), what it loads, and what waits for it
// how long a page may take to load before it is said (ms)
constexpr int slowLoad = 5000;
QByteArray timeOfDay();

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
  // its ground, what it is drawn on where it is not clear (`eui_web_ground`: the theme's background until its page has
  // loaded, then black), and whether the load asked for last has begun (its end alone is told: `loaded`)
  QColor ground = QColor(Qt::black);
  bool started = false;
  // under the quick renderer: what is known of its page's picture (`Kept`), its ground before its page had loaded (the
  // theme's), whether a frame is being asked of its page (`mend`), and a spec's hold on the asking (eui_web_lose)
  std::shared_ptr<Kept> kept;
  QColor first = QColor(Qt::transparent);
  bool mending = false, unmended = false;
  // a box a call draws a picture in (`eui_web_tile`): its page one the call's page opened, given to it as it opens
  bool isTile = false;
  bool shown = false;   // (a tile: its node said shown, EUI_WEB_CALL 5, once)
  int hosted = 0;   // the host documents a sandboxed page was framed in, each at an address of its own
  QByteArray key;   // what stands for this guest in those addresses: 128 bits of the system's randomness (`hostOf`)
  // under raster, seen through (`seeThrough`): its page clear and its picture laid over the window's own pixels, as
  // nothing of the app's is drawn over it; and, just put back under them, its picture kept over them a moment more
  // (`lifting`), until it has been drawn again on the colour it sits on
  bool onTop = false;
  bool lifting = false;
  // whether the app is asked of where its page goes (`eui_web_asks`), and the address of its page last told (`tellAddress`)
  bool asks = false;
  QString at;
  // a page in a profile of its own (`eui_web_fresh`), of the renderer that draws it, made with its page
  bool fresh = false;
  QWebEngineProfile *profile = nullptr;
  QQuickWebEngineProfile *quickProfile = nullptr;
  // since its page was asked for, which of its loads that was, and whether it was said to be long (`showPage`)
  QElapsedTimer asked;
  int shows = 0;
  bool slow = false;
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
bool sandboxed(uint64_t id) {
  Guest *g = guests.value(id);
  return g && g->isPage && (g->sandbox & Sandboxed);
}

bool asks(uint64_t id) {
  Guest *g = guests.value(id);
  return g && g->isPage && g->asks && !(g->sandbox & Sandboxed);
}

// how deep in the app's answers of a page's navigations it is: the engine waits on each, inside the page asked of, so a
// guest let go meanwhile has its page let go on a turn after (`eui_web_release`)
int asking = 0;

// Whether the app takes the navigation of guest `id`'s top document to `url` (`WebView.stopAt`; EUI_WEB_ASK, answered by
// what the program's callback returns, as a key is), asked before anything is sent there: under raster of the page
// (`acceptNavigationRequest`), under quick of the item's `navigationRequested`, both of which Qt WebEngine asks for each
// request a navigation makes, a redirect's hops with it, whatever its method, and waits on. Not asked of what the
// program loads itself (a load of ours is `Typed`, and nothing else is; its source loaded again by the page is the same).
// Nothing of the guest may be touched after: the app may let it go inside.
bool taken(uint64_t id, const QUrl &url, int type) {
  Guest *g = asks(id) ? guests.value(id) : nullptr;
  if (!g || type == QWebEnginePage::NavigationTypeTyped) return false;
  if (type == QWebEnginePage::NavigationTypeReload && url == QUrl(g->url)) return false;
  const QString to = url.toString(QUrl::FullyEncoded);
  ++asking;
  const bool stop = emitAnswer(id, EUI_WEB_ASK, 0, 0, &to) != 0;
  --asking;
  return stop;
}

// when a button, a key or a touch last went down or up in the program (PressAway)
QElapsedTimer pressed;

// Whether `url`, which guest `id`'s page would go to and the app did not take, is for another program (`mailto:`, an
// app's own scheme) and nothing was pressed in the last five seconds, a browser's measure of a page acting for the person:
// refused, so no page opens another program by itself. Qt WebEngine refuses such by itself, without asking; but it then
// asks the app of none either, and a sign-in may end at the app's scheme with nothing just pressed, so a guest whose app is
// asked has that policy off (`outside`), and it is kept here.
bool unpressed(uint64_t id, const QUrl &url) {
  if (!asks(id)) return false;
  static const QStringList shown{"http", "https", "file", "data", "blob", "about", "javascript", "qrc", "chrome",
    "devtools", "view-source", "filesystem", "ws", "wss"};
  const QString scheme = url.scheme();
  if (scheme.isEmpty() || shown.contains(scheme)) return false;
  if (QWebEngineUrlScheme::schemeByName(scheme.toLatin1()) != QWebEngineUrlScheme()) return false;
  return !pressed.isValid() || pressed.elapsed() > 5000;
}

// guest `g`'s page let ask of addresses for other programs with nothing pressed, where its app is asked (`unpressed`)
void outside(Guest *g) {
  const auto policy = asks(g->id) ? QWebEngineSettings::AllowAllUnknownUrlSchemes
                                  : QWebEngineSettings::AllowUnknownUrlSchemesFromUserInteraction;
  if (g->page) g->page->settings()->setUnknownUrlSchemePolicy(policy);
  else if (g->item)
    if (QObject *s = g->item->property("settings").value<QObject *>()) s->setProperty("unknownUrlSchemePolicy", int(policy));
}

// the document a sandboxed page is framed in: its address, the page's scheme (`PageSchemeOpen` for an `http:` page),
// the guest by its key, which nothing in a page can know or guess (never its number, which a page could count to), and
// the time it was asked, so each showing is a document of its own
QUrl hostOf(Guest *g) {
  if (g->key.isEmpty()) {
    quint32 random[4];
    QRandomGenerator::system()->fillRange(random);
    g->key = QByteArray(reinterpret_cast<const char *>(random), sizeof random).toHex();
  }
  const QString scheme = QString::fromLatin1(g->url.startsWith("http:", Qt::CaseInsensitive) ? PageSchemeOpen : PageScheme);
  return QUrl(QString("%1://frame/%2/%3").arg(scheme, QString::fromLatin1(g->key)).arg(++g->hosted));
}
// the sandboxed guest whose host document is at `url`, or null
Guest *hostedAt(const QUrl &url) {
  const QStringList parts = url.path().split('/', Qt::SkipEmptyParts);
  if (url.host() != "frame" || parts.size() != 2) return nullptr;
  const QByteArray key = parts[0].toLatin1();
  if (key.isEmpty()) return nullptr;
  for (Guest *g : std::as_const(guests))
    if (g->key == key) return g->sandbox & Sandboxed ? g : nullptr;
  return nullptr;
}
bool isHost(const QUrl &url) { return url.scheme() == PageScheme || url.scheme() == PageSchemeOpen; }
// what the view loads for a page: the page itself, or for a sandboxed one the document it is framed in
QUrl shownOf(Guest *g) { return g->isPage && (g->sandbox & Sandboxed) ? hostOf(g) : QUrl(g->url); }

// Where a sandboxed page may go, as on Android and iOS: its frame to a page (`http:`, `https:`, `data:`, `blob:`,
// `about:`) or back to the address the app gave it, and nowhere that would hand the machine something else (`mailto:`,
// a scheme of another program's, a file it was not given), in its own document or a frame in it; its view to nothing
// but its host, so the page navigating the top (where "allow-top-navigation" lets it) is shown in its frame instead,
// sandboxed still. Unsandboxed, it goes where a browser's tab goes.
bool pageAllowed(uint64_t id, const QUrl &url, bool main) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || !(g->sandbox & Sandboxed)) return true;
  if (main) {
    if (isHost(url)) return true;
    const QString to = url.toString();
    QTimer::singleShot(0, [id, to] { framed(id, to); });
    return false;
  }
  if (isHost(url)) return false;
  static const QStringList pages = {"http", "https", "data", "blob", "about"};
  return pages.contains(url.scheme().toLower()) || url == QUrl(g->url);
}

void showPage(Guest *g);
// an unsandboxed page's new window's address shown in the page's place, the app having let it (`Popped`)
void replaced(uint64_t id, const QUrl &url) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || (g->sandbox & Sandboxed)) return;
  if (g->view) g->view->load(url);
  else if (g->item) g->item->setProperty("url", url);
}

// Where guest `id`'s page has gone, told as it changes (`WebView.address`; EUI_WEB_ADDRESS): its top document's address
// once its navigation has committed. Qt WebEngine's `url` is the address being gone to while a load of the program's is
// on its way, so it is told only where the history's entry, which is what has committed, says the same (a `data:`
// address by its scheme: the two may be cut differently). Heard of as the address changes and as the loading goes on, a
// commit having no signal of its own. A page of the program's own (a `data:` address, which only it can show at the top,
// and a file it was given) is told as the source it gave (a 1), a sandboxed one's not at all: its top is its host.
void tellAddress(uint64_t id) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || (g->sandbox & Sandboxed) || g->url.isEmpty()) return;
  QWebEngineHistory *history = g->page ? g->page->history()
    : g->item ? qobject_cast<QWebEngineHistory *>(g->item->property("history").value<QObject *>()) : nullptr;
  if (!history) return;
  const QUrl shown = g->page ? g->page->url() : g->item->property("url").toUrl();
  const QUrl at = history->currentItem().url();
  if (at.isEmpty() || isHost(at)) return;
  const bool data = at.scheme() == "data" && shown.scheme() == "data";
  if (!data && at != shown) return;
  const QUrl source(g->url);
  if (at.scheme() == "about" && at != source) return;   // (the nothing a view shows before its first page)
  const bool own = data || (at.isLocalFile() && at.matches(source, QUrl::RemoveFragment));
  const QString said = own ? QString() : at.toString(QUrl::FullyEncoded);
  const QString now = own ? QString("own") : said;
  if (now == g->at) return;
  g->at = now;
  emitEvent(id, EUI_WEB_ADDRESS, own ? 1 : 0, 0, &said);
}

// a sandboxed page's frame sent to `url` (a new window, the top navigated), sandboxed as it was: where a page may go
void framed(uint64_t id, const QString &url) {
  Guest *g = guests.value(id);
  if (!g || !(g->sandbox & Sandboxed) || url.isEmpty() || !pageAllowed(id, QUrl(url), false)) return;
  g->url = url;
  showPage(g);
}

// The colour scheme the host documents are in (`eui_web_scheme`): the theme's, as the web's app document declares it
// (everyui.theme.Theme.colorScheme). Chromium draws an opaque canvas of its own (#121212 dark, white light) behind a
// frame whose scheme is not its embedder's, whatever the page's background, so a clear page saying `color-scheme: dark`
// in a host that said nothing (light) was drawn on black where the web shows it clear (Voidcraft's report of
// 2026-12-07). Each host is made in it and follows it as it changes (`declareScheme`).
//
// The scheme is the iframe element's, never the host's root's: Qt WebEngine paints a top-level document whose root says
// `dark` on Chromium's dark base (#121212) whatever the page's background colour, so a host saying dark hid what is
// behind the view under any page, of either scheme. The frame's canvas is chosen against the iframe element's scheme,
// as CSS Color Adjustment has it, so the element saying it is all a clear page needs.
QString colorScheme = "light";

// what puts the scheme on a host document already shown: its iframe's `color-scheme`
QString schemeScript() {
  return QString("(function (s) { var f = document.querySelector('iframe'); if (f) f.style.colorScheme = s; })('%1')")
      .arg(colorScheme);
}

// the scheme put on guest `g`'s host document, where it shows one (a sandboxed page's); run in a world of the app's own,
// the page's script (none of the host's but where it is heard) never seeing it
void declareScheme(Guest *g) {
  if (!g || !g->isPage || !(g->sandbox & Sandboxed)) return;
  if (g->page) g->page->runJavaScript(schemeScript(), QWebEngineScript::ApplicationWorld);
  else if (g->item)
    QMetaObject::invokeMethod(g->item, "runJavaScript", Q_ARG(QString, schemeScript()),
                              Q_ARG(quint32, quint32(QWebEngineScript::ApplicationWorld)));
}

// the document a sandboxed page is framed in: the iframe filling it, with the app's flags, and nothing of its own to
// see (its ground clear, so the page's own shows, or what is behind the view where it is drawn clear), in the theme's
// colour scheme (`colorScheme`)
QByteArray hostDocument(Guest *g) {
  QStringList flags;
  for (const auto &f : flagNames)
    if (g->sandbox & f.first) flags << QString::fromLatin1(f.second);
  return QString("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"referrer\" content=\"no-referrer\">"
                 "<style>html,body{margin:0;width:100%;height:100%;overflow:hidden;background:transparent}"
                 "iframe{display:block;border:0;width:100%;height:100%;background:transparent;color-scheme:%3}"
                 "</style></head><body><iframe sandbox=\"%1\" allow=\"autoplay; encrypted-media; fullscreen\" "
                 "src=\"%2\"></iframe></body></html>")
      .arg(flags.join(' ').toHtmlEscaped(), g->url.toHtmlEscaped(), colorScheme)
      .toUtf8();
}

// the pages' schemes: each sandboxed page's host document, by its address (frame/<key>/<n>). It holds the page's own
// address whole, or its words where it is a `data:` one, so it is answered to the layer's own load of it alone, which
// Chromium says no one began (an address the program loads, and that loaded again): never to what a page asks for, by
// script, in a frame or by going there, which carries the page's origin ("null" for one with none). Every profile has
// these schemes, so without that any site's script could read what every other WebView shows.
struct Hosts : QWebEngineUrlSchemeHandler {
  void requestStarted(QWebEngineUrlRequestJob *job) override {
    Guest *g = job->initiator().isEmpty() && job->requestMethod() == "GET" ? hostedAt(job->requestUrl()) : nullptr;
    if (!g) {
      job->fail(QWebEngineUrlRequestJob::UrlNotFound);
      return;
    }
    auto *buffer = new QBuffer(job);
    buffer->setData(hostDocument(g));
    buffer->open(QIODevice::ReadOnly);
    job->reply("text/html", buffer);
  }
};
Hosts *hosts = nullptr;
Hosts *hostsMade() {
  if (!hosts) hosts = new Hosts;
  return hosts;
}


void make(uint64_t id);
void under(Guest *g);
void seeThrough(Guest *g);
QWebEngineScript pressScript();
void tileShown(Guest *g);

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
  property bool asks: false
  property bool stopped: false
  property string given: ""
  backgroundColor: "transparent"
  settings.pdfViewerEnabled: true
  settings.pluginsEnabled: true
  onJavaScriptConsoleMessage: (level, message, line, source) => { heard.said = [++told, level, message, line, source] }
  onLoadingChanged: (info) => { heard.loading = [++told, info.status] }
  onUrlChanged: heard.at = ++told
  onLoadProgressChanged: heard.at = ++told
  onContextMenuRequested: (request) => { request.accepted = true }
  onNavigationRequested: (request) => {
    const form = formsRefused && request.navigationType === WebEngineNavigationRequest.FormSubmittedNavigation
    const to = String(request.url)
    const host = isHost(to)
    // a sandboxed page's view goes only to its host; the page taking the top is shown in its frame (`framed`)
    const main = request.isMainFrame !== false
    if (sandboxedPage && main && !host && !form) heard.framed = [++told, to]
    if (form || (sandboxedPage && (main ? !host : (host || !pageAllowed(to))))) {
      refuse(request)
      return
    }
    // the app asked of where the page goes (`taken`), and its answer here as the words are written
    // (a frame's only as to other programs: `unpressed`)
    if (asks && !sandboxedPage) {
      stopped = false
      heard.asked = [++told, request.url, request.navigationType, main]
      if (stopped) refuse(request)
    }
  }
  function refuse(request) {
    if (typeof request.reject === "function") request.reject(); else request.action = WebEngineNavigationRequest.IgnoreRequest
  }
  function isHost(to) { return to.indexOf("everyui-page:") === 0 || to.indexOf("everyui-page-open:") === 0 }
  // where a sandboxed page's frame may go (everyui_qt_web.cpp's pageAllowed)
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
  // a new window where popups are allowed: in the page's place, or a sandboxed page's frame (`framed`)
  onNewWindowRequested: (request) => {
    if (!popupsAllowed) return
    if (sandboxedPage) heard.framed = [++told, String(request.requestedUrl)]
    else if (asks) heard.popped = [++told, request.requestedUrl]
    else url = request.requestedUrl
  }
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
void scripted(Guest *g);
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
// (and a page to be `fresh` has a profile of its own, `profileOf`)
void dress(QWebEngineProfile *p, const QString &agent) {
  p->scripts()->insert(pressScript());   // (a profile's scripts run in every frame, a page's only in its top document's process)
  if (!agent.isEmpty()) p->setHttpUserAgent(agent);
  for (const QByteArray &scheme : {PageScheme, PageSchemeOpen}) p->installUrlSchemeHandler(scheme, hostsMade());
  QObject::connect(p, &QWebEngineProfile::downloadRequested, p, [](QWebEngineDownloadRequest *d) { download(d); });
}
void dress(QQuickWebEngineProfile *p, const QString &agent) {
  if (QObject *scripts = p->property("userScripts").value<QObject *>())
    QMetaObject::invokeMethod(scripts, "insert", Q_ARG(QWebEngineScript, pressScript()));
  if (!agent.isEmpty()) p->setHttpUserAgent(agent);
  for (const QByteArray &scheme : {PageScheme, PageSchemeOpen}) p->installUrlSchemeHandler(scheme, hostsMade());
}
QWebEngineProfile *profileFor(const QString &agent) {
  static QHash<QString, QWebEngineProfile *> made;
  QWebEngineProfile *p = made.value(agent);
  if (!p) {
    p = new QWebEngineProfile(storageFor(agent), qApp);
    dress(p, agent);
    made[agent] = p;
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
    dress(p, agent);
    made[agent] = p;
  }
  return p;
}

// The profile guest `g`'s page loads in: its agent's, shared, or where it is to be fresh (`eui_web_fresh`) one of its
// own, off the record (its cookies, storage and cache in memory alone), begun empty and gone after its page.
QWebEngineProfile *profileOf(Guest *g) {
  if (!g->fresh) return profileFor(g->agent);
  if (!g->profile) {
    g->profile = new QWebEngineProfile(qApp);
    dress(g->profile, g->agent);
  }
  return g->profile;
}
QQuickWebEngineProfile *quickProfileOf(Guest *g) {
  if (!g->fresh) return quickProfileFor(g->agent);
  if (!g->quickProfile) {
    g->quickProfile = new QQuickWebEngineProfile(qApp);
    g->quickProfile->setOffTheRecord(true);
    dress(g->quickProfile, g->agent);
  }
  return g->quickProfile;
}

// a fresh page's profile let go once what shows its page (`shows`: the page, or quick's item) has gone, never before, as
// Qt WebEngine asks; those still waiting on it are let go in that order as the loop ends (`letGoAll`)
QList<std::pair<QPointer<QObject>, QPointer<QObject>>> leaving;
void letGoProfile(QObject *profile, QObject *shows) {
  if (!profile) return;
  if (!shows) {
    profile->deleteLater();
    return;
  }
  QObject::connect(shows, &QObject::destroyed, profile, &QObject::deleteLater);
  leaving.removeIf([](const auto &each) { return !each.second; });
  leaving.emplaceBack(shows, profile);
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

// a WebView's page drawn as `clear` and its ground say: clear, quick's seen through, and raster's too while nothing of
// the app's is drawn over it (`seeThrough`), else in the colour its embed sits on (as an embed's page, kept by
// `restyle`); not clear, on its ground (`eui_web_ground`), raster's view filled with it too, as the view's own widgets,
// which draw its page, are made only as the page begins to load (a page slow to come showed the view's own nothing until
// then)
void grounded(Guest *g) {
  if (g->page) {
    if (g->view) seeThrough(g);
    if (!g->onTop) {
      g->backdrop = g->clear ? backdrop(g->id) : g->ground;
      g->page->setBackgroundColor(g->backdrop);
    }
    if (g->view) {
      if (!g->clear) {
        QPalette p = g->view->palette();
        p.setColor(QPalette::Window, g->ground);
        g->view->setPalette(p);
      }
      g->view->setAutoFillBackground(!g->clear);
    }
  } else if (g->item) {
    g->item->setProperty("backgroundColor", g->clear ? QColor(Qt::transparent) : g->ground);
  }
}

// the script a WebView's documents start with, given to its page
void scripted(Guest *g) {
  if (g->page) {
    g->page->scripts().clear();
    if (g->script.isEmpty()) return;
    QWebEngineScript script;
    script.setName("everyui");
    script.setSourceCode(g->script);
    script.setInjectionPoint(QWebEngineScript::DocumentCreation);
    script.setWorldId(QWebEngineScript::MainWorld);
    script.setRunsOnSubFrames(false);
    g->page->scripts().insert(script);
  } else if (g->item) QMetaObject::invokeMethod(g->item, "setScript", Q_ARG(QVariant, QVariant(g->script)));
}

// a WebView's page as its settings say: new windows and files by its sandbox (script and storage by its frame's, framed); the PDF viewer and the
// plugins it is one of on for every guest (a page shows a PDF as a browser does); its document's script; drawn clear
// (raster: in the colour it sits on, as an embed's page) or on its ground (`grounded`)
void settle(Guest *g) {
  const bool sandboxed = g->sandbox & Sandboxed;
  auto allows = [&](int flag) { return !sandboxed || (g->sandbox & flag); };
  if (g->isPage) outside(g);
  if (g->page) {
    QWebEngineSettings *s = g->page->settings();
    s->setAttribute(QWebEngineSettings::PluginsEnabled, true);
    s->setAttribute(QWebEngineSettings::PdfViewerEnabled, true);
    if (!g->isPage) return;
    // (a sandboxed page's script and storage are its frame's sandbox's to allow, as a browser's: its host has script of
    // its own where the page is heard)
    s->setAttribute(QWebEngineSettings::JavascriptEnabled, true);
    s->setAttribute(QWebEngineSettings::LocalStorageEnabled, true);
    s->setAttribute(QWebEngineSettings::JavascriptCanOpenWindows, sandboxed && allows(Popups));
    s->setAttribute(QWebEngineSettings::LocalContentCanAccessFileUrls, !sandboxed);
    scripted(g);
    grounded(g);
  } else if (g->item && g->isPage) {
    if (QObject *s = g->item->property("settings").value<QObject *>()) {
      s->setProperty("javascriptEnabled", true);
      s->setProperty("localStorageEnabled", true);
      s->setProperty("javascriptCanOpenWindows", sandboxed && allows(Popups));
      s->setProperty("localContentCanAccessFileUrls", !sandboxed);
    }
    g->item->setProperty("formsRefused", sandboxed && !(g->sandbox & Forms));
    g->item->setProperty("popupsAllowed", !sandboxed || (g->sandbox & Popups));
    g->item->setProperty("sandboxedPage", sandboxed);
    g->item->setProperty("asks", g->asks);
    g->item->setProperty("given", QUrl(g->url).toString());
    grounded(g);
    scripted(g);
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
    if (g->view) seeThrough(g);   // (its ground's alpha may have changed with what changed)
    if (g->onTop) continue;   // (one seen through takes no colour either)
    if (g->isPage && !g->clear) continue;   // (a WebView's page not drawn clear is on its ground)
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

// ---- seen through under raster (DESIGN.md: "A guest seen through under raster") ------------------------------------
// Qt composes a web view's picture under the window's raster pixels, through the hole its widget punches in them, where
// its page is opaque, and over all of them, blended, where its page is not (Qt::WA_AlwaysStackOnTop, which Qt WebEngine
// sets on its picture's widget as a page's background goes clear): the window's own pixels under the view, a picture
// or a video behind a terminal among them, then show through the page wherever it is clear, as on every other
// platform, but everything the app draws over the guest (a dialog and its sheet, a menu, a toast, a tip) goes under it.
// So a guest that asks to be seen through (`wantsThrough`) is, while nothing of the app's is drawn over it and no box it
// is in is drawn through its effect (offscreen, where the view's picture cannot be laid over what the box holds), and
// drawn as before, opaque, on the colour it sits on and under what is over it, while something is (`covered`). Which
// it is is settled before each repaint of its window (`Lift`), so an overlay put up over a guest goes over it from its
// first frame.

// whether guest `g`'s page asks to be seen through under raster: a WebView's drawn clear; an embed's where its own
// box's ground is set and is not opaque (a terminal's translucent theme), or where its guest paints that ground itself
// and the box draws none (EUI_GUEST_GROUND: a terminal's painted ground); never a call's tile
bool wantsThrough(Guest *g) {
  if (!g->view || !g->page || g->isTile) return false;
  if (g->isPage) return g->clear;
  const Node *n = node(g->id);
  return n && (n->guestGround || ((n->background.isValid() || n->gradient.kind) && ground(*n).alpha() < 255));
}

// whether node `n` draws anything of its own, rather than only holding what does: a box with no ground, border or
// shadow (a row, a layer an overlay hangs in) draws nothing
bool drawsItself(const Node &n) {
  return n.kind != EUI_BOX || (n.background.isValid() && n.background.alpha() > 0) || n.gradient.kind ||
         (n.borderWidth > 0 && n.borderColor.isValid()) || n.shadow.on || n.ring.isValid() ||
         (n.outlineWidth > 0 && n.outline.isValid()) || !n.figures.isEmpty() || !n.pixmap.isNull();
}

// whether `w`, shown, or anything it holds draws at `r` (its top level's pixels); a widget that is no node's (an editor,
// a player of Qt's own) is taken to draw all of itself
bool drawsAt(QWidget *w, const QRect &r, QWidget *top) {
  if (w->isWindow() || !w->isVisible()) return false;
  const QPoint at = w->mapTo(top, QPoint(0, 0));
  if (!QRect(at, w->size()).intersects(r)) return false;
  const Node *n = node(w->property("eui").toULongLong());
  if (!n) return true;
  // (its own box, inside a widget grown to hold what spills from it, and what it casts past it: its shadow, its ring)
  if (drawsItself(*n)) {
    double reach = n->outlineWidth;
    if (n->shadow.on) reach = std::max(reach, n->shadow.blur * 2 + std::max(std::abs(n->shadow.x), std::abs(n->shadow.y)));
    if (n->ring.isValid()) reach = std::max(reach, std::max(0.0, n->ringOffset) + std::max(2.0, n->ringWidth));
    if (n->ownF.translated(at).adjusted(-reach, -reach, reach, reach).intersects(QRectF(r))) return true;
  }
  for (QObject *o : w->children())
    if (o->isWidgetType() && drawsAt(static_cast<QWidget *>(o), r, top)) return true;
  return false;
}

// whether guest `g` cannot be seen through now: a box it is in drawn through its effect, or something of the app's
// drawn over its view (what its embed holds after the view, and what comes after each box it is in, up to its window)
bool covered(Guest *g) {
  QWidget *top = g->view->window();
  for (QWidget *w = g->view->parentWidget(); w; w = w->isWindow() ? nullptr : w->parentWidget())
    if (w->graphicsEffect()) return true;
  const QRect r(g->view->mapTo(top, QPoint(0, 0)), g->view->size());
  QWidget *below = g->view;
  for (QWidget *p = g->view->parentWidget(); p; below = p, p = p->isWindow() ? nullptr : p->parentWidget()) {
    const QObjectList &held = p->children();
    for (qsizetype i = held.indexOf(static_cast<QObject *>(below)) + 1; i < held.size(); ++i)
      if (held[i]->isWidgetType() && drawsAt(static_cast<QWidget *>(held[i]), r, top)) return true;
  }
  return false;
}

// the window's pixels where guest `g`'s view stands drawn again: the hole its picture's widget punches in them punched,
// or filled again with what is under it
void redrawUnder(Guest *g) {
  QWidget *top = g->view->window();
  top->update(QRect(g->view->mapTo(top, QPoint(0, 0)), g->view->size()));
}

// what settles each seen-through guest's state before a repaint of the window it is in
struct Lift : QObject {
  bool eventFilter(QObject *o, QEvent *e) override {
    if (e->type() == QEvent::UpdateRequest)
      for (Guest *g : guests)
        if (g->view && (g->onTop || wantsThrough(g)) && g->view->window() == o) seeThrough(g);
    return false;
  }
};
void watch(QWidget *top) {
  static Lift *lift = new Lift;
  static QSet<QWidget *> watched;
  if (watched.contains(top)) return;
  watched.insert(top);
  top->installEventFilter(lift);
  QObject::connect(top, &QObject::destroyed, [top] { watched.remove(top); });
}

// guest `g` under raster seen through or not, as it asks and as what is over it allows. Seen through, its page's
// background is clear (Qt WebEngine then lays its picture over the window's pixels, blended); not, the colour it sits on
// (an embed's, a clear WebView's) or its ground (a WebView's not drawn clear), as before. Put back under the window's
// pixels, its picture's widget is kept over them until its picture has been drawn again on that colour (`lifting`, 50
// ms: Qt Quick draws it again a few ms on): punched through at once, the hole would show the window's black under a
// picture still clear for a frame
void seeThrough(Guest *g) {
  if (!g->view || !g->page) return;
  const bool wants = wantsThrough(g);
  if (wants) watch(g->view->window());
  const bool on = wants && !covered(g);
  if (on == g->onTop) return;
  g->onTop = on;
  if (on) {
    g->lifting = false;
    g->backdrop = QColor(Qt::transparent);
    g->page->setBackgroundColor(g->backdrop);
    under(g);
    redrawUnder(g);
    return;
  }
  g->backdrop = g->isPage && !g->clear ? g->ground : backdrop(g->id);
  g->page->setBackgroundColor(g->backdrop);
  g->lifting = true;
  under(g);
  const uint64_t id = g->id;
  QTimer::singleShot(50, g->view, [id] {
    Guest *k = guests.value(id);
    if (!k || !k->view || k->onTop || !k->lifting) return;
    k->lifting = false;
    under(k);
    redrawUnder(k);
  });
}

// Guest `id`'s picture's widget `q` cleared to the colour given to its page (`backdrop`), where it asks to be seen
// through. As a page's first frame comes, Chromium takes the page's own ground (its root's background, `html { background:
// rgba(…, 0.7) }`) for the view's background, before the one the app gave, and Qt WebEngine clears its picture's widget to
// it (RenderWidgetHostViewQt::UpdateBackgroundColor), so a translucent ground was drawn twice, the page's over the same
// colour under it, and what is behind showed at 9% where 30% should (QtSeeThroughSpec: #4473e3 for #6558a6), until a
// background given again (something covering the guest and going) took its place. Set back as it changes, so no frame is
// drawn on it; and since Qt WebEngine then stacks the widget by the colour it meant, `under` says that again after it.
void holdClear(uint64_t id, QQuickWidget *q) {
  Guest *g = guests.value(id);
  if (!g || !wantsThrough(g) || !g->backdrop.isValid() || !g->view->isAncestorOf(q)) return;
  if (q->quickWindow()->color().rgba() == g->backdrop.rgba()) return;
  q->setClearColor(g->backdrop);
  QMetaObject::invokeMethod(q, [id] {
    Guest *k = guests.value(id);
    if (!k || !k->view) return;
    under(k);
    redrawUnder(k);
  }, Qt::QueuedConnection);
}

// script `js` run in guest `g`'s view's document (a sandboxed page's host), in a world of the app's own (the page's
// script never sees it run)
void runApp(Guest *g, const QString &js) {
  if (g->page) g->page->runJavaScript(js, QWebEngineScript::ApplicationWorld);
  else if (g->item)
    QMetaObject::invokeMethod(g->item, "runJavaScript", Q_ARG(QString, js),
                              Q_ARG(quint32, quint32(QWebEngineScript::ApplicationWorld)));
}

// The keys come into a sandboxed guest: its page's frame focused in its host document, and kept so while the guest has
// them. A press in the page focuses its frame as Chromium hears it, but Chromium hears the view's focus apart from the
// press (another channel), and where the focus came after it Chromium gave it to the host's own frame: the page was
// blurred as it was pressed, and its selection drawn inactive until a second press (QtWebSelectionSpec, under either
// renderer). So the host, told the guest has the keys (`framed`, in the app's world), hands its frame's focus back to
// the page's whenever its own frame takes it, until a press away (`blurPage`) says otherwise; and focuses the page's at
// once, whether or not its own document says it has the focus: a page never pressed can be focused as a whole with none
// of its frames so, and nothing says that, `document.hasFocus()` false and no `focus` to come. (Its frame's window
// focused, not its element: the host may still name the element its focused one as its own frame takes the focus back,
// and a focused window's focus is no change.) Once as it is told and
// again a turn after: Chromium lets a focus given while it is giving one go by, and as a page never pressed was given the
// keys (`eui_web_focus`) the host's frame took them a second time, after its page's had, and the first key was lost
void focusPage(Guest *g) {
  if (!g->isPage || !(g->sandbox & Sandboxed)) return;
  runApp(g, QStringLiteral(
                "(function () { window.framed = true; "
                "function into() { var f = document.querySelector('iframe'); "
                "if (window.framed && f && f.contentWindow) f.contentWindow.focus(); } "
                "function twice() { into(); setTimeout(into, 0); } "
                "if (!window.framing) { window.framing = true; addEventListener('focus', twice); } "
                "twice(); })()"));
}

// A first press in a sandboxed page's frame focused the frame and was then blurred (QtWebSelectionSpec, real presses as
// well as sent ones, under either renderer): Qt WebEngine focuses the view's top document as it hands a press on, and
// the press goes to the page's frame, a process of its own, so which comes last is a race; where the top document's
// focus came last the page heard its press unfocused and was blurred after it, and the host's script (`focusPage`)
// focusing the frame from outside it was not heard. So the frame takes its focus back itself: the first blur after a
// press in it asks its host whether the keys are still the guest's, and where they are its window is focused, its
// document then having none. The host says no once a press away or the focus leaving the view has told it (`unframed`),
// and to a frame that was not the last pressed (a frame in the page, blurred by a press in the page round it).
//
// A field pressed lost its caret with that blur (one press in six on a starved machine): Chromium lets go of the frame's
// focused element as the frame is blurred, in one go, and gives the frame alone its focus back. So the element let go of
// with the frame is focused again with it, unless the page has focused another; one the page let go of itself, not in
// the same turn as the frame's blur, is left so.
//
// Now and then the race left the two at odds with no blur at all: the frame, focused already as the press came, asked for
// nothing, while Chromium's browser side had the top document's focus after it and sent every key there, so the page
// looked focused and heard no typing, nor after a second press (6 of 288 presses on a starved machine, QtWebGuestSpec).
// So the host, told of the press (Qt's focus of the top document is before it), focuses the frame pressed itself: no
// change to one that has it.
//
// Frame and host speak by messages (postMessage), heard in the app's world before any of the page's own script, or the
// host's bridge, and stopped there (the listeners the first, capturing), so neither sees them. So nothing is asked of
// Qt's own frames (QWebEngineFrame, Qt 6.8; QML's `children`, 6.10), and the oldest Qt does as the newest: the JVM
// edition's library is built with Qt 6.4. In order, too: the host is told of the keys leaving, by its frame's own
// channel, before Chromium hears of it, so before the blur it makes can be asked about.
const QString PressScript = QStringLiteral(
    "(function () { if (window.everyuiPress) return; window.everyuiPress = true; "
    "var host = /^everyui-page(-open)?:/, press = 'everyui-press', back = 'everyui-press-back'; "
    "if (window === top) { "
    "if (!host.test(location.href)) return; "
    "var last = null; "
    "addEventListener('message', function (e) { "
    "if (e.data !== press && e.data !== back) return; "
    "e.stopImmediatePropagation(); "
    "if (e.data === press) { last = e.source; if (window.framed !== false && last) last.focus(); } "
    "else if (window.framed !== false && e.source && e.source === last) e.source.postMessage(back, '*'); }, true); "
    "return; } "
    "var o = location.ancestorOrigins; "
    "if (!o || !o.length || !host.test(o[o.length - 1])) return; "
    "var pressed = false, left = null, lost = null; "
    "addEventListener('pointerdown', function () { pressed = true; lost = null; top.postMessage(press, '*'); }, true); "
    "addEventListener('blur', function (e) { "
    "if (!pressed) return; "
    "if (e.target !== window) { left = e.composedPath()[0]; setTimeout(function () { left = null; }, 0); return; } "
    "pressed = false; lost = left; top.postMessage(back, '*'); }, true); "
    "addEventListener('message', function (e) { "
    "if (e.source !== top || e.data !== back) return; "
    "e.stopImmediatePropagation(); "
    "if (!document.hasFocus()) window.focus(); "
    "var field = lost, now = document.activeElement; lost = null; "
    "if (field && field.isConnected && field.focus && (!now || now === document.body)) "
    "field.focus({preventScroll: true}); }, true); "
    "})()");
QWebEngineScript pressScript() {
  QWebEngineScript script;
  script.setName("everyui-press");
  script.setSourceCode(PressScript);
  script.setInjectionPoint(QWebEngineScript::DocumentCreation);
  script.setWorldId(QWebEngineScript::ApplicationWorld);
  script.setRunsOnSubFrames(true);
  return script;
}

// guest `g`'s host told the keys are no longer its page's, so a blur to come is not a press's (`PressScript`), until the
// focus comes into the guest again (`focusPage`)
void unframed(Guest *g) {
  if (g->isPage && (g->sandbox & Sandboxed)) runApp(g, QStringLiteral("window.framed = false"));
}

// The item in a guest's `view` that Chromium takes the keys through, the view itself where it has none yet. Given them by
// name: the view's own focus goes to whichever in it last had it, and one let go of (`letGoItem`) has none, the view then
// holding keys its page never hears
QQuickItem *keyed(QQuickItem *view) {
  for (QQuickItem *k : view->childItems())
    if (k->activeFocusOnTab() && k->inherits("QtWebEngineCore::RenderWidgetHostViewQtDelegateItem")) return k;
  return view;
}

// the quick renderer's guest `g`'s item no longer the focus, if it was: the focus let go along its chain up to its
// window's root, and given to the root. Forcing the root's focus alone left it where it was, the root a focus scope
// that keeps the item it holds: the page went on drawing its selection active after a press away
void letGoItem(Guest *g) {
  QQuickWindow *win = g->item ? g->item->window() : nullptr;
  if (!win || !g->item->hasActiveFocus()) return;
  unframed(g);
  QQuickItem *root = win->contentItem();
  for (QQuickItem *i = win->activeFocusItem(); i && i != root; i = i->parentItem())
    if (i->hasFocus()) i->setFocus(false);
  root->forceActiveFocus(Qt::OtherFocusReason);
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
      if (e->type() == QEvent::FocusOut) {
        unframed(g);
        letGoItem(g);
      }
      if (e->type() == QEvent::FocusIn) focusPage(g);
      return false;
    }
    if (!g->view) {
      if (e->type() == QEvent::Show) {
        if (g->isTile) tileShown(g);
        else make(id);
      }
      return false;
    }
    if (e->type() == QEvent::Resize && o == g->view->parentWidget()) g->view->setGeometry(g->view->parentWidget()->rect());
    if (e->type() == QEvent::ChildPolished && o == g->view) under(g);   // its picture's widget made, or made again
    if (e->type() == QEvent::FocusOut) unframed(g);
    if (e->type() == QEvent::FocusIn) focusPage(g);
    if (e->type() == QEvent::FocusIn || e->type() == QEvent::FocusOut)
      emitEvent(id, EUI_WEB_FOCUS, e->type() == QEvent::FocusIn ? 1 : 0, 0);
    return false;
  }
};

// whether guest `g` has the keys: under the quick renderer its item's active focus, or its embed's node's (which hands
// them on to it); under raster its view or a widget in it (the proxy Qt WebEngine makes)
bool focused(Guest *g) {
  if (g->item) {
    if (g->item->hasActiveFocus()) return true;
    Node *n = node(g->id);
    return n && n->widget->hasFocus();
  }
  if (!g->view) return false;
  QWidget *f = QApplication::focusWidget();
  return f && (f == g->view || g->view->isAncestorOf(f));
}

// The focus taken out of guest `g`'s page, as a browser's press outside an iframe takes it, in a world of the app's own
// (the page's script never sees it run). Taking Qt's focus from the guest (`blur`) gives the keys back to the app, but
// Chromium keeps the page focused as a whole while its window is active, so the frame that had the focus kept it and
// its selection stayed drawn in the active colour (Voidcraft's check of 0.1.86 under i3, 2026-12-08; under no window
// manager the whole window is inactive, and it was drawn grey). A sandboxed page is an iframe in its host document
// (`hostDocument`): the iframe element blurred there, the host's body has the focus and the page's frame has none, so
// its selection is drawn inactive, as a browser draws it. An unsandboxed page is the view's own document: its focused
// element blurred (a field's caret gone; what is selected in its text stays, drawn as Chromium draws a page whose view
// has no focus). A press back in the page focuses its frame again, and its selection is drawn active.
void blurPage(Guest *g) {
  if (!g->isPage) return;
  runApp(g, QStringLiteral("(function () { window.framed = false; var a = document.activeElement; "
                           "if (a && a !== document.body && a.blur) a.blur(); })()"));
}

// guest `g`'s focus taken from it, as a browser's press outside an iframe blurs it: its page told so (`blur`,
// `document.hasFocus()` false), its selection drawn as not focused (`blurPage`), and the keys its window's root's, the
// app's
void blur(Guest *g) {
  letGoItem(g);
  if (Win *w = winOf(g->id); w && node(w->root)) node(w->root)->widget->setFocus(Qt::OtherFocusReason);
  blurPage(g);
}

// A press anywhere in a window but on a guest takes the focus from the guest there that has it (`blur`), as in a
// browser, under either renderer. The focus was let go only as it went elsewhere, and a press on what takes none (words,
// a box, most of the screen) moved none: the guest kept the keys and its selection lit (Voidcraft's report of
// 2026-12-07). Heard of the application before the layer's own input, being installed after it (`start`); a press on
// the guest itself, or on a widget in its view, is its own.
struct PressAway : QObject {
  bool eventFilter(QObject *o, QEvent *e) override {
    switch (e->type()) {
      case QEvent::MouseButtonPress: case QEvent::MouseButtonRelease: case QEvent::KeyPress: case QEvent::KeyRelease:
      case QEvent::TouchBegin: case QEvent::TouchEnd: pressed.start(); break;
      default: break;
    }
    if (e->type() != QEvent::MouseButtonPress || !o->isWidgetType()) return false;
    auto *w = static_cast<QWidget *>(o);
    QList<uint64_t> away;
    for (Guest *g : guests) {
      Node *n = g->isTile ? nullptr : node(g->id);
      if (!n || n->widget->window() != w->window() || !focused(g)) continue;
      const bool inside = w == n->widget || (g->view && (w == g->view || g->view->isAncestorOf(w)));
      if (!inside) away << g->id;
    }
    // (each found again: what a guest's going tells the program may let another go)
    for (uint64_t id : away)
      if (Guest *g = guests.value(id)) blur(g);
    return false;
  }
};

// guest `g`'s view's own widgets, which Qt WebEngine makes as its page first loads (the picture's, the view's focus
// proxy): none stacked over the window's other widgets (Qt::WA_AlwaysStackOnTop, which Qt WebEngine sets where the
// page is seen through), so its picture goes under them, through the hole Qt leaves, but where the guest is seen
// through (`seeThrough`), or is just put back under them (`lifting`), when its picture's widget is over them; and each
// followed, so the focus coming into the proxy (a click in the guest) is said as the view's (the proxy was not there as
// the view was made, and a guest's click never brought the app's focus to its embed)
void under(Guest *g) {
  if (!g->view) return;
  const uint64_t id = g->id;
  const bool stacked = g->onTop || g->lifting;
  for (QWidget *w : g->view->findChildren<QWidget *>()) {
    if (stacked && w->inherits("QQuickWidget")) {   // (the picture's widget: Qt WebEngine's is a QQuickWidget)
      if (!w->testAttribute(Qt::WA_AlwaysStackOnTop)) w->setAttribute(Qt::WA_AlwaysStackOnTop, true);
    } else if (w->testAttribute(Qt::WA_AlwaysStackOnTop)) w->setAttribute(Qt::WA_AlwaysStackOnTop, false);
    if (g->isTile) {   // (a call's picture takes no pointer and no focus: they are the app's, in the box under it)
      w->setAttribute(Qt::WA_TransparentForMouseEvents);
      w->setFocusPolicy(Qt::NoFocus);
    }
    if (auto *q = qobject_cast<QQuickWidget *>(w); q && !g->isTile && !q->property("euiHeld").toBool()) {
      q->setProperty("euiHeld", true);
      QObject::connect(q->quickWindow(), &QQuickWindow::colorChanged, q, [id, q] { holdClear(id, q); });
      holdClear(id, q);   // (it may have been cleared to its page's ground before it was heard)
    }
    w->installEventFilter(g->follow);   // (once: a filter installed again is only moved to the front)
  }
}

const char *connect = R"((function () {
  everyuiEmbed.connect(function (text) { console.debug('\u0001everyui:' + text); });
  window.addEventListener('error', function (e) { console.error('uncaught: ' + e.message); });
})();)";

// What a page leaves of the wheel under the quick renderer (DESIGN.md: "What a web guest leaves of the wheel"). Raster's
// guest hands back what its page did not scroll (Chromium's unconsumed scroll, which Qt WebEngine gives the widget the
// view is in), and the layer passes it on (`guestWheel`); a WebEngineView item drops it (its delegate has no widget to
// give it to), so the page says it: a script of the app's own, in a world of its own the page cannot see, in every
// document and frame, hears each turn before the page does (and before Chromium scrolls by it, its listener not
// passive) and finds whether anything from what is under the pointer up to the document's own scroll can go its way,
// as Chromium chains a scroll (a box that keeps its scroll, `overscroll-behavior` contain or none, ends the chain);
// what nothing can take, and the page's own handlers did not take (`defaultPrevented`), it says on the console after
// the app's mark, across and down in pixels and whether a frame said it. A frame's chain goes on in the document it is
// in, so a frame's is asked of the top document at the turn's place (`everyuiWheelTop`), which says it again as its own.
const QString WheelMark = QString(QChar(1)) + "everyui-wheel-" + QUuid::createUuid().toString(QUuid::Id128) + ":";

QString wheelScript() {
  return QString(R"((function () {
  var mark = '%1';
  function viewportOverflow(axis) {
    var h = getComputedStyle(document.documentElement), b = document.body ? getComputedStyle(document.body) : null;
    var o = axis ? h.overflowY : h.overflowX;
    if (o === 'visible' && b) o = axis ? b.overflowY : b.overflowX;
    return o;
  }
  // 1: el scrolls `by` along the axis (0 across, 1 down); 2: it keeps a scroll it cannot go on with; 0: neither
  function can(el, axis, by) {
    var root = el === (document.scrollingElement || document.documentElement);
    var st = getComputedStyle(el);
    var o = root ? viewportOverflow(axis) : (axis ? st.overflowY : st.overflowX);
    if (root ? (o === 'hidden' || o === 'clip') : (o !== 'auto' && o !== 'scroll' && o !== 'overlay')) return 0;
    var size = axis ? el.scrollHeight - el.clientHeight : el.scrollWidth - el.clientWidth;
    if (size < 1) return 0;
    var at = axis ? el.scrollTop : el.scrollLeft, lo = 0, hi = size;
    if (!axis && st.direction === 'rtl') { lo = -size; hi = 0; }
    if (by > 0 ? at < hi - 0.5 : at > lo + 0.5) return 1;
    var keeps = axis ? st.overscrollBehaviorY : st.overscrollBehaviorX;
    return keeps === 'contain' || keeps === 'none' ? 2 : 0;
  }
  function up(el) {
    if (el.parentElement) return el.parentElement;
    var p = el.parentNode;
    return p && p.host ? p.host : null;
  }
  // whether something from `el` up takes `by` along the axis
  function used(el, axis, by) {
    if (!by) return true;
    var root = document.scrollingElement || document.documentElement;
    for (var e = el; e && e !== root && e !== document.documentElement; e = up(e))
      if (e.nodeType === 1 && can(e, axis, by)) return true;
    return can(root, axis, by) !== 0;
  }
  function say(x, y, frame) {
    if (x || y) console.debug(mark + x + ' ' + y + ' ' + (frame ? 1 : 0));
  }
  addEventListener('wheel', function (e) {
    if (e.ctrlKey) return;
    var k = e.deltaMode === 1 ? 40 : e.deltaMode === 2 ? innerHeight : 1;
    var t = e.composedPath ? e.composedPath()[0] : e.target;
    if (!t || t.nodeType !== 1) t = document.documentElement;
    var x = used(t, 0, e.deltaX * k) ? 0 : e.deltaX * k, y = used(t, 1, e.deltaY * k) ? 0 : e.deltaY * k;
    if (!x && !y) return;
    var frame = window !== window.top;
    setTimeout(function () { if (!e.defaultPrevented) say(x, y, frame); }, 0);
  }, { capture: true, passive: false });
  if (window === window.top)
    window.everyuiWheelTop = function (px, py, x, y) {
      var t = document.elementFromPoint(px, py) || document.documentElement;
      var from = t.tagName === 'IFRAME' || t.tagName === 'FRAME' ? up(t) : t;
      say(from && used(from, 0, x) ? 0 : x, from && used(from, 1, y) ? 0 : y, false);
    };
})();)").arg(WheelMark.mid(1).prepend("\\u0001"));
}

// a guest's console after the wheel's mark (`wheelScript`): what its page left of a turn, on to what its embed is in,
// or a frame's, asked of its top document first
bool wheelSaid(uint64_t id, const QString &message) {
  if (!message.startsWith(WheelMark)) return false;
  const QStringList p = message.mid(WheelMark.size()).split(' ');
  if (p.size() < 3) return true;
  const double dx = p[0].toDouble(), dy = p[1].toDouble();
  if (p[2] == "0") {
    guestLeft(id, dx, dy);
    return true;
  }
  Guest *g = guests.value(id);
  if (!g || !g->item) return true;
  const QPointF at = guestTurnAt(id);
  const QString js = QString("typeof everyuiWheelTop === 'function' && everyuiWheelTop(%1, %2, %3, %4)")
                         .arg(at.x()).arg(at.y()).arg(dx).arg(dy);
  QMetaObject::invokeMethod(g->item, "runJavaScript", Q_ARG(QString, js),
                            Q_ARG(quint32, quint32(QWebEngineScript::ApplicationWorld)));
  return true;
}

// the wheel's script (`wheelScript`) put on a quick guest's profile, once: a profile's scripts run in every frame, where a
// view's own run only in frames of its top document's process (Qt WebEngine keys them by its main frame), and a
// sandboxed page's frame, its origin opaque, is a process of its own. The collection is reached through Qt's
// meta-objects, its class being private
void chainWheel(QQuickWebEngineProfile *profile) {
  if (!profile || profile->property("euiWheel").toBool()) return;
  QObject *scripts = profile->property("userScripts").value<QObject *>();
  if (!scripts) return;
  profile->setProperty("euiWheel", true);
  QWebEngineScript script;
  script.setName("everyui-wheel");
  script.setSourceCode(wheelScript());
  script.setInjectionPoint(QWebEngineScript::DocumentCreation);
  script.setWorldId(QWebEngineScript::ApplicationWorld);
  script.setRunsOnSubFrames(true);
  QMetaObject::invokeMethod(scripts, "insert", Q_ARG(QWebEngineScript, script));
}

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
  // and the pages' schemes, a sandboxed page's host documents (`Hosts`): one secure, one not (for an `http:` page), both
  // reaching local content (to frame a file), and neither open to a page's own requests (no CorsEnabled: XMLHttpRequest
  // and fetch are refused before they are asked of `Hosts`)
  for (const QByteArray &name : {PageScheme, PageSchemeOpen}) {
    QWebEngineUrlScheme page(name);
    page.setSyntax(QWebEngineUrlScheme::Syntax::Host);
    page.setFlags(QWebEngineUrlScheme::LocalAccessAllowed |
                  (name == PageScheme ? QWebEngineUrlScheme::SecureScheme : QWebEngineUrlScheme::Flags()));
    QWebEngineUrlScheme::registerScheme(page);
  }
}


// What the engine plays, by its own answers, without waiting on it: a page of the module's own (in a profile of its own,
// kept in memory, never shown) asks `canPlayType` of an audio and a video element once, for every container and codec
// a page commonly gives (`probed`), and the answers fill a table (`plays`) that every question is answered from, a
// type with codecs by its container's answer and each codec's in it. The page goes as soon as it has answered. Qt
// WebEngine as Qt's own binaries and the bundle ship it is built without the codecs a licence is owed for (no H.264, no
// AAC, no MP4 at all), and a Linux distribution's often with them, so it is asked rather than told. Asked from the web
// engine's start (the first guest, or half a second after the first window shows: `eui_web_prepare_plays`); a question
// before the answers come is answered from what every build of Chromium plays (`opened`), never waited for: no loop of
// the program's own is run inside the asking.
QWebEnginePage *prober = nullptr;
QHash<QString, int32_t> playsTable;   // canPlayType's answers by type, once the page has given them
bool playsAnswered = false;
void probeGone() {
  if (!prober) return;
  QWebEngineProfile *profile = prober->profile();
  delete prober;
  delete profile;
  prober = nullptr;
}

// the containers asked, and the codecs asked in each (`type; codecs="codec"`)
const QStringList probedContainers = {
  "audio/mpeg", "audio/mp3", "audio/mp4", "audio/x-m4a", "audio/aac", "audio/ogg", "audio/webm", "audio/wav",
  "audio/x-wav", "audio/wave", "audio/flac", "audio/x-flac", "video/mp4", "video/webm", "video/ogg", "video/quicktime",
  "video/x-matroska", "video/mp2t", "application/vnd.apple.mpegurl", "application/x-mpegurl"};
const QStringList probedCodecs = {
  "avc1.42E01E", "avc1.4D401F", "avc1.640028", "hev1.1.6.L93.B0", "hvc1.1.6.L93.B0", "av01.0.05M.08",
  "vp09.00.10.08", "vp9", "vp8", "mp4a.40.2", "mp4a.40.5", "mp4a.69", "mp3", "opus", "vorbis", "flac", "theora",
  "ac-3", "ec-3", "1"};

// a codec's family, as its answer stands for any of it: `avc1.64001F` as `avc1`'s, `vp09.02.10.10` as `vp09`'s
QString codecFamily(const QString &codec) { return codec.section('.', 0, 0).toLower(); }

// what every build of Chromium plays, the answer before the engine's own come: WebM (VP8, VP9, AV1, Opus, Vorbis), Ogg
// (Opus, Vorbis, FLAC), MP3, FLAC and WAV; nothing of MP4's, H.264's, H.265's or AAC's, which only some builds have
int32_t opened(const QString &container, const QStringList &codecs) {
  static const QStringList containers = {"audio/webm", "video/webm", "audio/ogg", "video/ogg", "audio/mpeg",
    "audio/mp3", "audio/flac", "audio/x-flac", "audio/wav", "audio/x-wav", "audio/wave"};
  static const QStringList families = {"vp8", "vp9", "vp09", "av01", "opus", "vorbis", "flac", "mp3", "1"};
  if (!containers.contains(container)) return 0;
  for (const QString &c : codecs)
    if (!families.contains(codecFamily(c))) return 0;
  return 1;
}

// `type` as its container (lower case, no parameters) and the codecs it names (its `codecs` parameter's)
std::pair<QString, QStringList> partsOf(const QString &type) {
  const QString container = type.section(';', 0, 0).trimmed().toLower();
  QStringList codecs;
  for (const QString &p : type.section(';', 1).split(';', Qt::SkipEmptyParts)) {
    const QString param = p.trimmed();
    if (!param.startsWith("codecs=", Qt::CaseInsensitive)) continue;
    QString list = param.mid(7).trimmed();
    if (list.startsWith('"') || list.startsWith('\'')) list = list.mid(1, list.size() - 2);
    for (const QString &c : list.split(',', Qt::SkipEmptyParts)) codecs << c.trimmed();
  }
  return {container, codecs};
}

// the engine's answer for `type` from the table: its own where it was asked, else its container's and that of each
// codec it names in it (by the codec, or else its family: any `avc1` as `avc1.42E01E`'s); 0 for anything not asked
int32_t fromTable(const QString &type) {
  if (auto it = playsTable.constFind(type); it != playsTable.constEnd()) return *it;
  const auto [container, codecs] = partsOf(type);
  if (!playsTable.value(container, 0)) return 0;
  for (const QString &c : codecs) {
    auto exact = playsTable.constFind(container + "; codecs=\"" + c + "\"");
    if (exact != playsTable.constEnd()) {
      if (!*exact) return 0;
      continue;
    }
    bool any = false;
    for (const QString &asked : probedCodecs)
      if (codecFamily(asked) == codecFamily(c)) {
        any = true;
        if (!playsTable.value(container + "; codecs=\"" + asked + "\"", 0)) return 0;
        break;
      }
    if (!any) return 0;
  }
  return 1;
}

// NVIDIA's driver held loaded for the process's life, where the machine has it. It asks to be told of each fork (its
// `pthread_atfork` handler), and Vulkan's loader takes it in and lets it go again each time it looks for the graphics
// cards, which the engine's GPU thread does as it starts, beside a thread of the engine's that starts its processes: glibc's
// `fork` lets go of its lock before it reads the handler it is to call (2.44), and called into a driver unloaded in that
// moment, a SIGSEGV in `fork` as the app started (one start in a hundred on a machine busy enough). Held, it is taken in
// once and no handler comes or goes. Nothing where it is not there; what it costs, the loader would have paid.
void holdDriver() {
#ifdef __linux__
  dlopen("libGLX_nvidia.so.0", RTLD_LAZY | RTLD_LOCAL | RTLD_NODELETE);
#endif
}

// the page made, and asked once its document is up; its answers kept, and the page let go
void probeStart() {
  if (prober || playsAnswered) return;
  registerScheme();
  holdDriver();
  std::lock_guard<std::mutex> one(gpuStarting());   // (the engine's start, not beside Qt Multimedia's backend's)
  auto *profile = new QWebEngineProfile(qApp);
  prober = new QWebEnginePage(profile, profile);
  onQuit(probeGone);
  QStringList types = probedContainers;
  for (const QString &container : probedContainers)
    for (const QString &codec : probedCodecs) types << container + "; codecs=\"" + codec + "\"";
  QStringList quoted;
  for (QString t : types) quoted << "'" + t.replace("\\", "\\\\").replace("'", "\\'") + "'";
  const QString script = "(function () { var a = document.createElement('audio'), v = document.createElement('video'), "
    "out = []; [" + quoted.join(',') + "].forEach(function (t) { var e = t.indexOf('audio/') === 0 ? a : v; "
    "out.push(t + '\\n' + e.canPlayType(t)); }); return out.join('\\n\\n'); })()";
  QObject::connect(prober, &QWebEnginePage::loadFinished, prober, [script](bool ok) {
    if (!ok || !prober) {
      QTimer::singleShot(0, [] { probeGone(); });
      return;
    }
    prober->runJavaScript(script, [](const QVariant &v) {
      for (const QString &line : v.toString().split("\n\n", Qt::SkipEmptyParts)) {
        const QString answer = line.section('\n', 1);
        playsTable.insert(line.section('\n', 0, 0), answer == "probably" || answer == "maybe" ? 1 : 0);
      }
      playsAnswered = !playsTable.isEmpty();
      QTimer::singleShot(0, [] { probeGone(); });
    });
  });
  prober->setHtml("<!doctype html><title>everyui</title>", QUrl("about:blank"));
}


// a guest's page begun loading: what its end says is the load's asked for (`loaded`)
void begun(uint64_t id) {
  if (Guest *g = guests.value(id)) g->started = true;
}

// ---- a page's picture its own (DESIGN.md: "Embeds on Quick") -------------------------------------------------------
// Qt WebEngine draws a page through an item of its own (its delegate) whose paint node holds a texture of a name OpenGL
// gave it, let go of by its name while the node still draws with it: as the window stops being seen (hidden, minimised,
// and on Wayland merely covered or on another workspace, where no frame is asked of it for a tenth of a second) the
// delegate lets its picture go, the scene graph and its nodes staying; and as a new frame comes whose picture cannot be
// taken. Seen again with no new frame, the node draws with a name that is nobody's (black) or was given since to the next
// texture made, a text's words as a rule: Voidcraft's email page showed a date from the header above it, blown up to
// fill its box, until the pointer moved over it (2026-12-26; GNOME on Wayland, Qt 6.12.1). Put in the window from out
// of it with no new frame it has no node at all, and draws nothing.
//
// So each delegate is given an item of the layer's (KeptItem), which draws nothing and whose paint node stands beside
// the delegate's own in the scene graph, where public API reaches it. As the window stops being seen, before the delegates
// hear of it, each one's picture is copied (`unseen`), as the window may be in plain sight: the compositor a tenth of a
// second late once is all it takes, and every guest in the window loses its picture at once (Voidcraft's pages flickered
// so, 2026-12-27). As the window has synced, before anything is drawn, each is looked at (`checked`): where the texture
// was let go of its copy is drawn, the same picture, until the page's next. With no copy, a texture whose name is gone or
// is another guest's by now is taken from the node and a pixel of the guest's ground drawn in its place, in that very
// frame, and the page is asked for a frame (`mend`). Each is counted and said (`Kept::lost`). Under OpenGL alone, whose
// names are used again; nothing is asked or drawn for a guest whose picture is there. EVERYUI_WEB_PICTURES=unchecked in
// the environment leaves all of it out: a guest then draws with whatever Qt WebEngine left it.

// what a delegate's node and its guest say to each other across the two threads, held by both: the item goes on the
// GUI thread while the render thread may still have its node (as EuiEffectItem::Asked)
struct Kept {
  enum Has { Unseen, Nothing, Ground, Own };   // (Unseen: never looked at, as under another graphics API)
  std::atomic<int> has{Unseen};
  std::atomic<QRgb> ground{0};       // what stands in for its picture
  std::atomic<bool> told{false};     // told of having none, until it has one
  std::atomic<int> lose{0};          // its texture let go of and its name given to another; 2: copied first (eui_web_lose)
  // why its picture was not its own: let go of as the window was seen no more, and its copy drawn; that with no copy; its
  // name no texture's; its name another guest's
  enum Why { Copied, Unseeing, NoTexture, Another, Whys };
  std::atomic<int> lost[Whys] = {};
  // of its copies: how many were nearly all black, how many stood half a second or more until the page drew again, and
  // the longest any stood, in ms
  std::atomic<int> black{0}, slow{0};
  std::atomic<qint64> longest{0};
  // (the GUI thread's: when the last was, by `clock`, whether a look for their end is set, and how many ends were said)
  qint64 last = 0;
  bool watched = false;
  int ends = 0;
  // whether it has had a picture of its page's own
  std::atomic<bool> had{false};
  // how many times it was back in the window with its last picture drawn, its page having none yet
  std::atomic<int> backs{0};
  // and with none, held or its page's, where it had left with one
  std::atomic<int> empties{0};
  // Its last picture, held while its item is out of the window (`leaving`) and until its page draws again: the texture
  // (0 for none), its size, and how the delegate drew it. Under `KeptNodes::lock`
  GLuint held = 0;
  QOpenGLContextGroup *heldBy = nullptr;
  QSize heldSize;
  QRectF heldSource, heldRect;
  bool heldAlpha = false, heldFlipped = false;
  ~Kept();
};
void saidLost(uint64_t id, const std::shared_ptr<Kept> &kept, int why, int times);
void saidBack(uint64_t id, const std::shared_ptr<Kept> &kept, int times);
void saidEmpty(uint64_t id, const std::shared_ptr<Kept> &kept, int times);

// a copy drawn in a guest's picture's place, for the log: which it is of the guest's, how long its window had been seen
// no more (ms), how much of it is black (percent; -1 where it could not be read), which nearly all black one it is (0
// where it is not), and how long it stood until the page drew again (ms) and which slow one that makes it (0 where not)
struct Copy {
  int times = 0;
  qint64 away = 0;
  int dark = -1;
  int black = 0;
  qint64 stood = 0;
  int slow = 0;
};
void saidCopied(uint64_t id, const std::shared_ptr<Kept> &kept, const Copy &copy);
void saidDrawn(uint64_t id, const std::shared_ptr<Kept> &kept, const Copy &copy);
// a copy this much black (percent) is nearly all black, and one that stood this long (ms) slow
constexpr int copyBlack = 90;
constexpr qint64 copySlow = 500;

// the clock losses are timed by, on whichever thread
QElapsedTimer &lossClock() {
  static QElapsedTimer clock = [] { QElapsedTimer t; t.start(); return t; }();
  return clock;
}

// whether guests' pictures are looked at (not with EVERYUI_WEB_PICTURES=unchecked)
bool picturesChecked() {
  static const bool on = qgetenv("EVERYUI_WEB_PICTURES") != "unchecked";
  return on;
}

void missing(uint64_t id, const std::shared_ptr<Kept> &kept);

class KeptNode;
// every delegate's node in every window's scene graph, and which of them was last given each name (by the contexts that
// share it): each window has its own render thread. Never let go, as a node may go after C's statics
struct KeptNodes {
  QMutex lock;
  QList<KeptNode *> all;
  QHash<std::pair<QOpenGLContextGroup *, GLuint>, KeptNode *> newest;
  // the guests whose last picture is held, the first to leave first, and the textures to let go of once a context of
  // theirs is current (a guest goes on the GUI thread, which has none)
  QList<Kept *> holding;
  QList<std::pair<QOpenGLContextGroup *, GLuint>> spent;
};
KeptNodes &keptNodes() {
  static auto *nodes = new KeptNodes;
  return *nodes;
}

// what `kept` holds let go of (under the lock)
void letGoHeld(Kept *kept) {
  if (!kept->held) return;
  keptNodes().spent.append({kept->heldBy, kept->held});
  keptNodes().holding.removeAll(kept);
  kept->held = 0;
}
Kept::~Kept() {
  QMutexLocker lock(&keptNodes().lock);
  letGoHeld(this);
}
// the textures of `gl`'s let go of (under the lock, `gl` current)
void sweep(QOpenGLContext *gl) {
  auto &spent = keptNodes().spent;
  for (qsizetype i = spent.size() - 1; i >= 0; i--)
    if (spent[i].first == gl->shareGroup()) {
      gl->functions()->glDeleteTextures(1, &spent[i].second);
      spent.removeAt(i);
    }
}
// the most the pictures held may take together, in bytes of the graphics card's: the first to have left go first
constexpr qint64 heldMost = 256ll * 1024 * 1024;

class KeptNode : public QSGNode {
public:
  KeptNode(uint64_t id, QQuickWindow *window, std::shared_ptr<Kept> kept) : window(window), id(id), kept(std::move(kept)) {
    QMutexLocker held(&keptNodes().lock);
    keptNodes().all.append(this);
  }
  ~KeptNode() override {
    QMutexLocker held(&keptNodes().lock);
    keptNodes().all.removeAll(this);
    auto &newest = keptNodes().newest;
    for (auto it = newest.begin(); it != newest.end();) it = it.value() == this ? newest.erase(it) : std::next(it);
    // (its item left while the window was given no frame, when no job is run (`HostItem`): the copy made as that began)
    if (stopped || drawn.times) hand(QOpenGLContext::currentContext());
    dropCopy();
  }
  QQuickWindow *const window;   // (which it is in, never read through: it may be let go before its nodes)

  // the window seen no more: the delegate has let go of the texture it made (`releaseResources`), so where it is still
  // here as the window is seen again its name is not its own, though another window's texture may have been given it since
  bool stopped = false;

  // the delegate's texture as it is now, and its name noted as this one's where it is a new one
  void note(QOpenGLContextGroup *group) {
    image = picture();
    QSGTexture *t = image ? image->texture() : nullptr;
    auto *gl = t ? t->nativeInterface<QNativeInterface::QSGOpenGLTexture>() : nullptr;
    const GLuint now = gl ? gl->nativeTexture() : 0;   // (0 for one Qt Quick has yet to upload)
    if (t == texture && now == name) return;
    if (t != texture) {
      if (drawn.times && t) drewAgain();
      drawn = Copy();
      dropCopy();
      stopped = false;
      wrapped = now != 0;
    }
    texture = t;
    name = now;
    if (name) keptNodes().newest.insert({group, name}, this);
  }

  // The window about to be seen no more, its delegate not told yet (`watch`): its picture copied, on the graphics card,
  // to be drawn should the window be seen again with no new frame (`judge`)
  void unseen(QOpenGLContext *gl) {
    if (stopped) return;
    stopped = true;
    stoppedAt = lossClock().elapsed();
    if (wrapped) take(gl);
  }

  bool isOf(const std::shared_ptr<Kept> &k) const { return kept == k; }

  // Its item about to leave the window, its delegate not told yet (`HostItem`): its picture held by its guest, as the
  // delegate and this node have none to put back. One held already, its page not having drawn since, stays
  void leaving(QOpenGLContext *gl) {
    if (kept->held || !image) return;
    if (wrapped && !stopped) take(gl);
    hand(gl);
  }

  // its copy, where it has one, held by its guest
  void hand(QOpenGLContext *gl) {
    if (!copy || !gl || kept->held) return;
    kept->held = copy;
    kept->heldBy = gl->shareGroup();
    kept->heldSize = copySize;
    kept->heldAlpha = alpha;
    kept->heldSource = copySource;
    kept->heldRect = copyRect;
    kept->heldFlipped = copyFlipped;
    copy = 0;   // (the guest's now; still a texture, should this node be drawn again)
    auto &holding = keptNodes().holding;
    holding.append(kept.get());
    qint64 bytes = 0;
    for (const Kept *k : std::as_const(holding)) bytes += qint64(k->heldSize.width()) * k->heldSize.height() * 4;
    while (bytes > heldMost && !holding.isEmpty()) {
      Kept *first = holding.first();
      bytes -= qint64(first->heldSize.width()) * first->heldSize.height() * 4;
      letGoHeld(first);
    }
  }

  // Back in the window with no picture of its page's yet: the one held drawn, as large as it was, from the box's top
  // left and no further than the box, over the ground where it does not fill it. Whether there is one
  bool standsIn(QQuickWindow *w, QOpenGLContext *gl) {
    if (!kept->held || kept->heldBy != gl->shareGroup()) {
      dropStand();
      return false;
    }
    if (stand && standBox == box) return true;
    const bool again = stand != nullptr;
    dropStand();
    const QSizeF shown(std::min(box.width(), kept->heldRect.width()), std::min(box.height(), kept->heldRect.height()));
    if (shown.isEmpty()) return false;
    QSGTexture *in = QNativeInterface::QSGOpenGLTexture::fromNative(kept->held, w, kept->heldSize,
        kept->heldAlpha ? QQuickWindow::TextureHasAlphaChannel : QQuickWindow::TextureIsOpaque);
    if (!in) return false;
    stand = new QSGNode;
    const QColor under = QColor::fromRgba(kept->ground);
    if (shown != box && under.alpha() > 0) {
      QSGRectangleNode *ground = w->createRectangleNode();
      ground->setRect(QRectF(QPointF(0, 0), box));
      ground->setColor(under);
      ground->setFlag(QSGNode::OwnedByParent);
      stand->appendChildNode(ground);
    }
    // (upside down, the page's top is at the source's end)
    const QRectF from = kept->heldSource;
    const QSizeF part(from.width() * shown.width() / kept->heldRect.width(), from.height() * shown.height() / kept->heldRect.height());
    QSGImageNode *held = w->createImageNode();
    held->setTexture(in);
    held->setOwnsTexture(true);
    held->setRect(QRectF(QPointF(0, 0), shown));
    held->setSourceRect(QRectF(QPointF(from.x(), kept->heldFlipped ? from.bottom() - part.height() : from.y()), part));
    if (kept->heldFlipped) held->setTextureCoordinatesTransform(QSGImageNode::MirrorVertically);
    held->setFlag(QSGNode::OwnedByParent);
    stand->appendChildNode(held);
    stand->setFlag(QSGNode::OwnedByParent);
    appendChildNode(stand);
    standBox = box;
    if (!again) {
      const int times = ++kept->backs;
      QMetaObject::invokeMethod(qApp, [id = id, k = kept, times] { saidBack(id, k, times); }, Qt::QueuedConnection);
    }
    return true;
  }

  // the box its guest is drawn in, as KeptItem last synced
  QSizeF box;

  // the texture kept where it is its own, else its copy, else the ground in its place
  void judge(QQuickWindow *w, QOpenGLContext *gl) {
    if (!image || !texture) {
      const bool stands = standsIn(w, gl);
      if (!judged && !stands && kept->had) {
        const int times = ++kept->empties;
        QMetaObject::invokeMethod(qApp, [id = id, k = kept, times] { saidEmpty(id, k, times); }, Qt::QueuedConnection);
      }
      judged = true;
      return say(stands ? Kept::Ground : Kept::Nothing);
    }
    judged = true;
    if (!kept->held) dropStand();
    if (texture == ground) return say(Kept::Ground);
    if (!name) {
      drewBack();
      return say(Kept::Own);
    }
    QOpenGLFunctions *f = gl->functions();
    // (a copy drawn is the layer's own, which Qt WebEngine cannot let go of)
    const int asked = kept->lose.exchange(0), losing = name == copy ? 0 : asked;
    const GLuint lost = name;
    if (losing == 2) take(gl);
    if (losing) f->glDeleteTextures(1, &lost);
    const bool gone = (stopped && wrapped) || losing == 2;
    const qint64 away = stopped ? lossClock().elapsed() - stoppedAt : 0;
    stopped = false;
    const bool none = !gone && !f->glIsTexture(name);
    if (!gone && !none && keptNodes().newest.value({gl->shareGroup(), name}, this) == this) {
      if (emptyYet(f) && standsIn(w, gl)) {
        w->update();   // (looked at again in the next frame, whether or not the page draws)
        return say(Kept::Ground);
      }
      drewBack();
      return say(Kept::Own);
    }
    drewBack();
    if (gone && copy) {
      if (QSGTexture *in = QNativeInterface::QSGOpenGLTexture::fromNative(copy, w, copySize,
              alpha ? QQuickWindow::TextureHasAlphaChannel : QQuickWindow::TextureIsOpaque)) {
        image->setTexture(in);
        image->setOwnsTexture(true);
        texture = in;
        name = copy;
        wrapped = false;   // (the layer's own: nothing lets it go but `dropCopy`)
        keptNodes().newest.insert({gl->shareGroup(), name}, this);
        if (losing) reuse(f, lost);
        copied(f, away);
        return say(Kept::Own);
      }
    }
    QImage one(1, 1, QImage::Format_ARGB32_Premultiplied);
    one.fill(QColor::fromRgba(kept->ground));
    QSGTexture *in = w->createTextureFromImage(one);
    if (!in) return;
    // (the delegate's next picture takes its place, and lets it go, as it does its own last)
    image->setTexture(in);
    image->setOwnsTexture(true);
    ground = texture = in;
    name = 0;
    if (losing) reuse(f, lost);
    count(gone ? Kept::Unseeing : none ? Kept::NoTexture : Kept::Another);
    say(Kept::Ground);
  }

private:
  const uint64_t id;
  const std::shared_ptr<Kept> kept;
  QSGImageNode *image = nullptr;
  QPointer<QSGTexture> texture, ground;   // (guarded: a texture made where one was let go is another)
  GLuint name = 0;
  // whether the texture came with its name, made by the delegate and only wrapped for Qt Quick, rather than uploaded by
  // Qt Quick from a picture (Chromium drawing in software), which has none until the frame is drawn and keeps it
  bool wrapped = false;
  // the copy of its picture (`unseen`), and that picture's size and whether it can be seen through: held until the
  // delegate has another
  GLuint copy = 0;
  QSize copySize;
  bool alpha = false;
  // how the delegate drew it
  QRectF copySource, copyRect;
  bool copyFlipped = false;
  // when the window was last seen no more, and when the copy drawn now was first, by `lossClock`, and what is said of it
  // (its `times` 0 where none is drawn)
  qint64 stoppedAt = 0, drawnAt = 0;
  Copy drawn;
  // what is drawn of the picture held while its page has none (`standsIn`), and the box it was made for
  QSGNode *stand = nullptr;
  bool judged = false;   // (looked at before: a node is made as its item comes into a window)
  QSizeF standBox;

  // the page has drawn since it was put back: the picture held let go of
  void drewBack() {
    dropStand();
    letGoHeld(kept.get());
    emptySince = -1;
  }

  // Whether its first pictures since it was put back are empty: Chromium's first can be black all over, before it has put
  // the page in it (several pages back at once, 50 ms for a large one, 2026-12-29). Looked at only while its last picture
  // is held, and that was not black itself, and for half a second at most: a page may have gone black meanwhile
  bool emptyYet(QOpenGLFunctions *f) {
    if (!kept->held) return false;
    const qint64 now = lossClock().elapsed();
    if (emptySince < 0) {
      emptySince = now;
      heldBlack = darkness(f, kept->held, kept->heldSource.size().toSize().boundedTo(kept->heldSize), true) >= copyBlack;
    }
    if (heldBlack || now - emptySince >= copySlow) return false;
    return darkness(f, name, image->sourceRect().size().toSize().boundedTo(texture->textureSize()), true) >= copyBlack;
  }
  // when it was first looked at since it was put back (-1 where it was not), by `lossClock`, and whether its last
  // picture was black
  qint64 emptySince = -1;
  bool heldBlack = false;

  void dropStand() {
    if (!stand) return;
    removeChildNode(stand);
    delete stand;
    stand = nullptr;
  }

  // the picture copied, where it is there and its own
  void take(QOpenGLContext *gl) {
    if (!gl || copy || !texture || !name) return;
    QOpenGLFunctions *f = gl->functions();
    if (!f->glIsTexture(name) || keptNodes().newest.value({gl->shareGroup(), name}, this) != this) return;
    copySize = texture->textureSize();
    alpha = texture->hasAlphaChannel();
    copySource = image->sourceRect();
    copyRect = image->rect();
    copyFlipped = image->textureCoordinatesTransform().testFlag(QSGImageNode::MirrorVertically);
    if (copySize.isEmpty()) return;
    GLint boundTexture = 0, boundFrame = 0;
    f->glGetIntegerv(GL_TEXTURE_BINDING_2D, &boundTexture);
    f->glGetIntegerv(GL_FRAMEBUFFER_BINDING, &boundFrame);
    GLuint frame = 0;
    f->glGenFramebuffers(1, &frame);
    f->glBindFramebuffer(GL_FRAMEBUFFER, frame);
    f->glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, name, 0);
    if (f->glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) {
      f->glGenTextures(1, &copy);
      f->glBindTexture(GL_TEXTURE_2D, copy);
      f->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
      f->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
      f->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
      f->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
      f->glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, copySize.width(), copySize.height(), 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
      f->glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, copySize.width(), copySize.height());
    }
    f->glBindFramebuffer(GL_FRAMEBUFFER, GLuint(boundFrame));
    f->glBindTexture(GL_TEXTURE_2D, GLuint(boundTexture));
    f->glDeleteFramebuffers(1, &frame);
  }

  void dropCopy() {
    QOpenGLContext *gl = copy ? QOpenGLContext::currentContext() : nullptr;
    if (gl) gl->functions()->glDeleteTextures(1, &copy);
    copy = 0;
  }

  // How much of texture `of`, its first `size`, is black, in percent (`through`: what is seen through too): nine rows of
  // it read back. The GPU is waited for, so at a loss alone,
  // never as a frame is drawn. -1 where it cannot be read
  static int darkness(QOpenGLFunctions *f, GLuint of, QSize size, bool through) {
    if (size.isEmpty()) return -1;
    GLint boundFrame = 0;
    f->glGetIntegerv(GL_FRAMEBUFFER_BINDING, &boundFrame);
    GLuint frame = 0;
    f->glGenFramebuffers(1, &frame);
    f->glBindFramebuffer(GL_FRAMEBUFFER, frame);
    f->glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, of, 0);
    int dark = -1;
    if (f->glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) {
      constexpr int rows = 9;
      const int width = size.width();
      QByteArray row(qsizetype(width) * 4, char(0xff));
      qint64 black = 0;
      for (int i = 0; i < rows; i++) {
        f->glReadPixels(0, int(qint64(size.height()) * (2 * i + 1) / (2 * rows)), width, 1, GL_RGBA, GL_UNSIGNED_BYTE,
                        row.data());
        const auto *p = reinterpret_cast<const uint8_t *>(row.constData());
        // (what is seen through is not black, else)
        for (int x = 0; x < width; x++, p += 4)
          if (p[0] <= 4 && p[1] <= 4 && p[2] <= 4 && (through || p[3] >= 250)) black++;
      }
      dark = int(black * 100 / (qint64(width) * rows));
    }
    f->glBindFramebuffer(GL_FRAMEBUFFER, GLuint(boundFrame));
    f->glDeleteFramebuffers(1, &frame);
    return dark;
  }

  // the copy drawn, its window having been seen no more for `away` ms: counted, looked at, and timed from here
  void copied(QOpenGLFunctions *f, qint64 away) {
    drawn = Copy();
    drawn.times = ++kept->lost[Kept::Copied];
    drawn.away = away;
    drawn.dark = darkness(f, copy, copySize, !alpha);
    if (drawn.dark >= copyBlack) drawn.black = ++kept->black;
    drawnAt = lossClock().elapsed();
    QMetaObject::invokeMethod(qApp, [id = id, k = kept, c = drawn] { saidCopied(id, k, c); }, Qt::QueuedConnection);
  }

  // the delegate has a picture of the page's again, in the copy's place
  void drewAgain() {
    drawn.stood = lossClock().elapsed() - drawnAt;
    if (drawn.stood >= copySlow) drawn.slow = ++kept->slow;
    if (drawn.stood > kept->longest) kept->longest = drawn.stood;   // (one render thread alone writes it)
    QMetaObject::invokeMethod(qApp, [id = id, k = kept, c = drawn] { saidDrawn(id, k, c); }, Qt::QueuedConnection);
  }

  // one more of `why`
  void count(int why) {
    const int times = ++kept->lost[why];
    QMetaObject::invokeMethod(qApp, [id = id, k = kept, why, times] { saidLost(id, k, why, times); }, Qt::QueuedConnection);
  }

  // the delegate's paint node: beside this one's item's node in the delegate's own, the one node there that is
  // geometry (the rest are items'), and always an image node
  QSGImageNode *picture() {
    QSGNode *own = parent();
    QSGNode *group = own ? own->parent() : nullptr;
    for (QSGNode *k = group ? group->firstChild() : nullptr; k; k = k->nextSibling())
      if (k->type() == QSGNode::GeometryNodeType) return static_cast<QSGImageNode *>(k);
    return nullptr;
  }

  void say(int has) {
    kept->has = has;
    if (has == Kept::Own) {
      kept->told = false;
      kept->had = true;
    }
    else if (!kept->told.exchange(true))
      QMetaObject::invokeMethod(qApp, [id = id, k = kept] { missing(id, k); }, Qt::QueuedConnection);
  }

  // a spec's: a magenta texture given the name just let go of, `lost`. The very name, not whichever OpenGL gives next:
  // where Qt Quick uploaded the picture itself (Chromium drawing in software) it still holds that name, and lets it go
  // again after this frame, which would take the ground's texture had that been given it
  static void reuse(QOpenGLFunctions *f, GLuint lost) {
    GLuint next = 0;
    QVarLengthArray<GLuint, 32> others;
    f->glGenTextures(1, &next);
    while (next != lost && others.size() < 256) {
      others.append(next);
      f->glGenTextures(1, &next);
    }
    if (!others.isEmpty()) f->glDeleteTextures(GLsizei(others.size()), others.constData());
    const uint8_t magenta[] = {255, 0, 255, 255};
    f->glBindTexture(GL_TEXTURE_2D, next);
    f->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    f->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    f->glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, magenta);
    f->glBindTexture(GL_TEXTURE_2D, 0);
  }
};

// window `w`'s guests looked at, on its render thread as it has synced (its context current, the GUI thread waiting):
// every new name noted first, so a name let go of by one guest and given to another in the same sync is the other's
void checked(QQuickWindow *w) {
  QSGRendererInterface *r = w->rendererInterface();
  QOpenGLContext *gl = QOpenGLContext::currentContext();
  if (!picturesChecked() || !gl || !r || r->graphicsApi() != QSGRendererInterface::OpenGL) return;
  QMutexLocker held(&keptNodes().lock);
  sweep(gl);
  for (KeptNode *k : std::as_const(keptNodes().all))
    if (k->window == w) k->note(gl->shareGroup());
  for (KeptNode *k : std::as_const(keptNodes().all))
    if (k->window == w) k->judge(w, gl);
}

// window `w` stops being seen, on its render thread: its guests' pictures copied, as their delegates let go of them next
void unseen(QQuickWindow *w) {
  QSGRendererInterface *r = w->rendererInterface();
  if (!picturesChecked() || !r || r->graphicsApi() != QSGRendererInterface::OpenGL) return;
  QOpenGLContext *gl = QOpenGLContext::currentContext();
  QMutexLocker held(&keptNodes().lock);
  for (KeptNode *k : std::as_const(keptNodes().all))
    if (k->window == w) k->unseen(gl);
}

// A guest leaving window `w`: its picture held, on the window's render thread before its delegate lets go of it
class Leaving : public QRunnable {
public:
  Leaving(QQuickWindow *w, std::shared_ptr<Kept> kept) : w(w), kept(std::move(kept)) {}
  void run() override {
    QSGRendererInterface *r = w->rendererInterface();
    QOpenGLContext *gl = QOpenGLContext::currentContext();
    if (!gl || !r || r->graphicsApi() != QSGRendererInterface::OpenGL) return;
    QMutexLocker lock(&keptNodes().lock);
    sweep(gl);
    for (KeptNode *k : std::as_const(keptNodes().all))
      if (k->window == w && k->isOf(kept)) k->leaving(gl);
  }

private:
  QQuickWindow *const w;
  const std::shared_ptr<Kept> kept;
};

// What a guest's item hangs in. Taken out of the window its delegate lets go of its picture, and put back it has none
// until its page draws again: nothing of it was drawn meanwhile, a tenth of a second and more, for every page in the
// window at once as an app puts a whole workspace of them back (Voidcraft, 2026-12-29). An item is told before those in
// it, so the picture is held here before the delegate hears of it (jobs run in the order they were asked for)
class HostItem : public QQuickItem {
public:
  explicit HostItem(uint64_t id) : id(id) {}

protected:
  void releaseResources() override {
    Guest *g = guests.value(id);
    QQuickWindow *w = window();
    if (g && g->kept && w && w->isExposed() && picturesChecked())
      w->scheduleRenderJob(new Leaving(w, g->kept), QQuickWindow::NoStage);
  }

private:
  const uint64_t id;
};

// guest `g` is on another document while out of the window: the picture held is not its page's any more
void staleHeld(Guest *g) {
  if (!g || !g->kept || !g->item || g->item->window()) return;
  QMutexLocker lock(&keptNodes().lock);
  letGoHeld(g->kept.get());
  g->kept->had = false;
}

// Window `w` watched, once. It has to be before a delegate is put in it: a signal's slots run in the order they were
// connected, and a delegate lets its picture go in its own (`releaseResources`). So as a guest is made, before it is put
// in its view's window; and as a guest is moved to another, whose items hear of it children first, a KeptItem before
// the delegate it is in
void watch(QQuickWindow *w) {
  static QSet<QQuickWindow *> watched;
  if (!w || watched.contains(w)) return;
  watched.insert(w);
  QObject::connect(w, &QQuickWindow::afterSynchronizing, w, [w] { checked(w); }, Qt::DirectConnection);
  QObject::connect(w, &QQuickWindow::sceneGraphAboutToStop, w, [w] { unseen(w); }, Qt::DirectConnection);
  QObject::connect(w, &QObject::destroyed, [w] { watched.remove(w); });
}

// the item in a delegate: nothing to see and nothing to press, there for its node
class KeptItem : public QQuickItem {
public:
  KeptItem(uint64_t id, std::shared_ptr<Kept> kept) : id(id), kept(std::move(kept)) {
    setFlag(ItemHasContents);
    setEnabled(false);
  }

protected:
  QSGNode *updatePaintNode(QSGNode *old, UpdatePaintNodeData *) override {
    auto *node = old ? static_cast<KeptNode *>(old) : new KeptNode(id, window(), kept);
    if (QQuickItem *in = parentItem()) node->box = in->size();
    return node;
  }
  void itemChange(ItemChange change, const ItemChangeData &value) override {
    QQuickItem::itemChange(change, value);
    if (change == ItemSceneChange) watch(value.window);
  }

private:
  const uint64_t id;
  const std::shared_ptr<Kept> kept;
};

// what stands in for guest `g`'s picture: nothing where it is seen through (what is behind it shows, as it did before its
// first frame), else the theme's ground, not the black its page is on once it has loaded
QRgb standIn(const Guest *g) { return g->isPage && !g->clear ? g->first.rgba() : qRgba(0, 0, 0, 0); }

// guest `g`'s delegate given its item, as Qt WebEngine puts one in the view (another with each process its page is in).
// Its popups' (a `<select>`'s list) go without: made for each opening, and never given the tab's focus
void keep(Guest *g) {
  const QList<QQuickItem *> items = g->item->childItems();
  for (QQuickItem *k : items) {
    if (!k->inherits("QtWebEngineCore::RenderWidgetHostViewQtDelegateItem") || !k->activeFocusOnTab()) continue;
    if (k->property("euiKept").toBool()) continue;
    k->setProperty("euiKept", true);
    g->kept = std::make_shared<Kept>();
    g->kept->ground = standIn(g);
    auto *item = new KeptItem(g->id, g->kept);
    item->setParent(k);
    item->setParentItem(k);
    QObject::connect(k, &QQuickItem::widthChanged, item, &QQuickItem::update);
    QObject::connect(k, &QQuickItem::heightChanged, item, &QQuickItem::update);
  }
}

// Guest `g`'s page asked for a frame. Nothing public asks Chromium for one, and it draws only what has changed, so
// something is: the root element seen through by a thousandth for some frames, an animation of the app's own world,
// which changes no element, style or size the page can observe but through `getAnimations()`, and no pixel by more than a
// level. Where three such brought none (a document that runs no script), its view a pixel narrower for a moment, which
// the page hears as a resize, and which has Chromium make its pictures anew
void askFrame(Guest *g, int tries) {
  if (tries < 3) {
    runApp(g, QStringLiteral("(function () { var e = document.documentElement; "
                             "if (e && e.animate) e.animate([{opacity: 0.999}, {opacity: 1}], {duration: 80}); })()"));
    return;
  }
  g->item->setWidth(std::max(1.0, g->item->width() - 1));
  QTimer::singleShot(50, g->item, [id = g->id] {
    if (Guest *k = guests.value(id); k && k->item && k->host) k->item->setWidth(k->host->width());
  });
}

// whether guest `g` is without its page's picture, once its page has loaded or where it had one
bool lacks(const Guest *g) {
  return g->kept && (g->kept->has == Kept::Ground || (g->kept->has == Kept::Nothing && g->loaded));
}

// how long a guest has to keep its picture for its losses to be said over
constexpr int lossesOver = 60000;

// the time of day, for a line of the log kept with no time of its own
QByteArray timeOfDay() { return QTime::currentTime().toString("HH:mm:ss.zzz").toLatin1(); }

// guest `id`'s losses over, once none has come for a minute: said with how many there were in all, at most twenty times a
// guest. One look at a time, set again for what is left of the minute where another came meanwhile
void endLost(uint64_t id, const std::shared_ptr<Kept> &kept, int after) {
  QTimer::singleShot(after, qApp, [id, kept] {
    const qint64 since = lossClock().elapsed() - kept->last;
    if (since < lossesOver) return endLost(id, kept, int(lossesOver - since));
    kept->watched = false;
    Guest *g = guests.value(id);
    if (!g || g->kept != kept || ++kept->ends > 20) return;
    const int copied = kept->lost[Kept::Copied], unseeing = kept->lost[Kept::Unseeing], none = kept->lost[Kept::NoTexture],
              another = kept->lost[Kept::Another];
    fprintf(stderr, "[everyui] %s a web guest's picture (%s, %llu) has been let go no more for a minute: %d in all (%d with "
            "a copy drawn, %d not copied, %d no texture's, %d another guest's); of the copies %d nearly all black, %d stood "
            "half a second or more, the longest %lld ms\n", timeOfDay().constData(),
            qPrintable(g->name), (unsigned long long)id, copied + unseeing + none + another, copied, unseeing, none, another,
            kept->black.load(), kept->slow.load(), (long long)kept->longest.load());
  });
}

// guest `id` has lost its picture just now, by whichever way: the look for the end of its losses set, where none is. The
// guest, null where it is gone or has another delegate by now
Guest *losing(uint64_t id, const std::shared_ptr<Kept> &kept) {
  Guest *g = guests.value(id);
  if (!g || g->kept != kept) return nullptr;
  kept->last = lossClock().elapsed();
  if (!kept->watched) {
    kept->watched = true;
    endLost(id, kept, lossesOver);
  }
  return g;
}

// whether the `n`th of something is said: the first, and then each time the count has doubled
bool doubled(int n) { return n > 0 && (n & (n - 1)) == 0; }

// a copy drawn in place of guest `id`'s picture: said as the count of them doubles, and as that of those nearly all black
void saidCopied(uint64_t id, const std::shared_ptr<Kept> &kept, const Copy &copy) {
  Guest *g = losing(id, kept);
  if (!g || !(doubled(copy.times) || doubled(copy.black))) return;
  const QByteArray dark = copy.dark < 0 ? QByteArray("the copy could not be read") : QByteArray::number(copy.dark) + "% of the copy is black";
  fprintf(stderr, "[everyui] %s a web guest's picture (%s, %llu) was let go by Qt WebEngine as its window was given no "
          "frame: a copy of it is drawn (%d so far); the window was away %lld ms, %s (%d nearly all black so far)\n",
          timeOfDay().constData(), qPrintable(g->name), (unsigned long long)id, copy.times, (long long)copy.away,
          dark.constData(), kept->black.load());
}

// guest `id`'s page has drawn again, and its copy is let go: said for each copy said (`saidCopied`), and as the count of
// those that stood half a second or more doubles
void saidDrawn(uint64_t id, const std::shared_ptr<Kept> &kept, const Copy &copy) {
  Guest *g = guests.value(id);
  if (!g || g->kept != kept || !(doubled(copy.times) || doubled(copy.black) || doubled(copy.slow))) return;
  fprintf(stderr, "[everyui] %s a web guest's page (%s, %llu) has drawn again: copy %d of its picture stood %lld ms, %d%% "
          "black (%d stood half a second or more so far, the longest %lld ms)\n", timeOfDay().constData(),
          qPrintable(g->name), (unsigned long long)id, copy.times, (long long)copy.stood, copy.dark, kept->slow.load(),
          (long long)kept->longest.load());
}

// guest `id`'s picture lost with no copy of it to draw, as `why` says, `times` times by now: said the first time and
// then each time the count has doubled, and once more when they are over
void saidLost(uint64_t id, const std::shared_ptr<Kept> &kept, int why, int times) {
  Guest *g = losing(id, kept);
  if (!g || !doubled(times)) return;
  fprintf(stderr, "[everyui] %s a web guest's picture (%s, %llu) was let go while it was shown: its ground stands in until "
          "its page draws again (%s; %d so far)\n", timeOfDay().constData(), qPrintable(g->name), (unsigned long long)id,
          why == Kept::Unseeing ? "its window was given no frame, and it was not copied"
          : why == Kept::NoTexture ? "its name is no texture's" : "its name is another guest's", times);
}

// guest `id` back in its window with its last picture drawn until its page draws: said as the count of them doubles
void saidBack(uint64_t id, const std::shared_ptr<Kept> &kept, int times) {
  Guest *g = guests.value(id);
  if (!g || g->kept != kept || !doubled(times)) return;
  fprintf(stderr, "[everyui] %s a web guest (%s, %llu) is back in its window: the picture it left with is drawn until its "
          "page draws (%d so far)\n", timeOfDay().constData(), qPrintable(g->name), (unsigned long long)id, times);
}

// guest `id` back in its window with nothing to draw until its page draws, where it left with a picture: said as the
// count of them doubles
void saidEmpty(uint64_t id, const std::shared_ptr<Kept> &kept, int times) {
  Guest *g = guests.value(id);
  if (!g || g->kept != kept || !doubled(times)) return;
  fprintf(stderr, "[everyui] %s a web guest (%s, %llu) is back in its window with no picture: its box is empty until its "
          "page draws (%d so far)\n", timeOfDay().constData(), qPrintable(g->name), (unsigned long long)id, times);
}

// guest `id` without its picture: a frame asked for, and again after longer each time, five times at most
void mend(uint64_t id, int tries) {
  Guest *g = guests.value(id);
  if (!g) return;
  g->mending = false;
  if (!g->item || !lacks(g) || g->unmended) return;
  // (out of sight, or of no size, Chromium draws nothing: asked once it is seen again, `keepSeen` and the next sync)
  QQuickWindow *w = g->item->window();
  if (!w || !w->isExposed()) {
    g->kept->told = false;
    return;
  }
  if (!g->item->isVisible() || g->item->width() < 1 || g->item->height() < 1) return;
  if (tries >= 5) {
    fprintf(stderr, "[everyui] a web guest (%s) has no picture of its page: none came of five asked for\n",
            qPrintable(g->name));
    return;
  }
  g->mending = true;
  askFrame(g, tries);
  QTimer::singleShot(100 << tries, [id, tries] { mend(id, tries + 1); });
}

// guest `id` said to be without its picture (`checked`), shown, sized or loaded: seen to at once where it had one, and
// where it has had none, once Chromium has had a moment to draw it by itself, as it does
void missing(uint64_t id, const std::shared_ptr<Kept> &kept) {
  Guest *g = guests.value(id);
  if (!g || g->kept != kept || g->mending || !lacks(g)) return;
  if (kept->has == Kept::Ground || kept->had) return mend(id, 0);
  g->mending = true;
  QTimer::singleShot(250, [id] { mend(id, 0); });
}
void keepSeen(uint64_t id) {
  if (Guest *g = guests.value(id); g && g->kept) missing(id, g->kept);
}

// a guest's page loaded (or not): the host's channel connected, and what waited for it run; a WebView's told
// (EUI_WEB_MESSAGE 4), of the load asked for last alone, once it has begun (`started`), so the end of one it replaced,
// which may come after it was asked for, is not taken for its own
void loaded(uint64_t id, bool ok) {
  Guest *k = guests.value(id);
  if (!k) return;
  if (k->view) under(k);   // (the view's picture is made as its page first loads)
  const bool asked = k->started;
  k->started = false;
  if (!ok) {
    // (Qt WebEngine drops a page's own scripts as it refuses, or hands on, an address for another program (`mailto:`, an
    // app's own scheme): every document after was without the app's. Such a navigation always ends as a load that failed)
    if (k->isPage) scripted(k);
    if (k->isPage && asked) {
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
    // (a sandboxed one's host in the scheme as it is now: it may have changed since the host was asked for)
    declareScheme(k);
    const QString said = ok ? "1" : "0";
    if (asked) emitEvent(id, EUI_WEB_MESSAGE, 4, 0, &said);
  } else run(QString::fromUtf8(connect));
  k->loaded = true;
  if (k->slow) {
    k->slow = false;
    fprintf(stderr, "[everyui] %s a web page (%s, %llu) has loaded, %lld ms after it was asked for\n", timeOfDay().constData(),
            qPrintable(k->name), (unsigned long long)id, (long long)k->asked.elapsed());
  }
  keepSeen(id);
  for (const QString &js : k->waiting) run(js);
  k->waiting.clear();
}

// a tile's node shown, said once (EUI_WEB_CALL 5, b the node): the call's page opens its page then, as a page opened
// into a view not shown (its node, or a box it is in, hidden) is neither drawn nor drawn later under raster
void tileShown(Guest *g) {
  if (g->shown) return;
  g->shown = true;
  emitEvent(0, EUI_WEB_CALL, 5, double(g->id));
}

// the process that draws a view's page (raster's view, or the quick renderer's item), 0 where it has none
qint64 processOf(QWebEngineView *view, QQuickItem *item) {
  if (view && view->page()) return view->page()->renderProcessPid();
  return item ? item->property("renderProcessPid").toLongLong() : 0;
}
qint64 callProcess();

// whether process `pid` still runs (one that has ended and is not yet taken note of by its parent does not)
bool runs(qint64 pid) {
  if (pid <= 0 || ::kill(pid_t(pid), 0) != 0) return false;
#ifdef __linux__
  QFile stat("/proc/" + QString::number(pid) + "/stat");
  if (!stat.open(QIODevice::ReadOnly)) return false;
  const QByteArray said = stat.readAll();
  return said.mid(said.lastIndexOf(')') + 2, 1) != "Z";
#else
  return true;
#endif
}

// The pages let go, their processes waited for, a third of a second at the most: each ends by itself once its page has
// gone, as the loop is given a turn. The application's end stops the engine, and its compositor lets go of what draws
// each page still joined to it, where one that played a stream could be freed twice (viz::FrameSinkManagerImpl's end,
// through FrameSinkBundleImpl: a program that quit with its camera's preview live ended on SIGABRT, once in some
// hundreds): none is joined to it once its process has gone.
constexpr int pagesEndMs = 300;
void pagesEnded(const QSet<qint64> &pids) {
  QElapsedTimer since;
  since.start();
  while (since.elapsed() < pagesEndMs && std::any_of(pids.begin(), pids.end(), runs)) {
    QCoreApplication::sendPostedEvents(nullptr, QEvent::DeferredDelete);
    QCoreApplication::processEvents(QEventLoop::ExcludeUserInputEvents, 10);
    QThread::msleep(2);
  }
  if (!pids.isEmpty()) QThread::msleep(5);   // (the end of the last heard by the compositor's thread)
}

// the views (their pages with them) let go as the loop ends, before the application, whose end stops the engine
void letGoCall();

void letGoAll() {
  {
    std::lock_guard<std::mutex> held(replying);
    repliesTaken = false;
  }
  QSet<qint64> pids{callProcess()};
  for (Guest *g : guests) pids.insert(processOf(g->view, g->item));
  pids.remove(0);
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
    delete g->profile;   // (a fresh page's, after its page)
    g->profile = nullptr;
    delete g->quickProfile;
    g->quickProfile = nullptr;
  }
  for (const auto &each : leaving) {
    delete each.first.data();
    delete each.second.data();
  }
  leaving.clear();
  letGoCall();
  delete component;
  component = nullptr;
  delete engine;
  engine = nullptr;
  pagesEnded(pids);
}

// the web engine started with the first guest: the embeds' scheme, and its files asked of the program
void start(bool quick) {
  if (files) return;
  holdDriver();
  registerScheme();
  files = new Files;
  {
    std::lock_guard<std::mutex> one(gpuStarting());   // (the engine's start, not beside Qt Multimedia's backend's)
    if (quick) QQuickWebEngineProfile::defaultProfile()->installUrlSchemeHandler(Scheme, files);
    else QWebEngineProfile::defaultProfile()->installUrlSchemeHandler(Scheme, files);
  }
  onBackdrop(restyleLater);
  onQuit(letGoAll);
  auto *away = new PressAway;
  away->setParent(qApp);
  qApp->installEventFilter(away);
  QTimer::singleShot(0, [] { probeStart(); });   // (what the engine plays, asked as it starts, on a turn of its own)
}

// the QML engine and the guests' component, made with the first guest: whether they could be
bool quickReady() {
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
  return !component->isError();
}

QQuickWebEngineProfile *callQuickProfile();

// guest `id`'s WebEngineView, made in its node's item where the quick renderer draws its window: what it says heard,
// its focus said, its page loading
bool makeQuick(uint64_t id, Guest *g, View *v) {
  if (!quickReady()) return false;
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
    if (key == "loading" && v.size() >= 2 && v[1].toInt() == 0) begun(id);
    if (key == "at") tellAddress(id);
    if (key == "asked" && v.size() >= 4) {
      QPointer<QObject> item(guests.contains(id) ? guests.value(id)->item : nullptr);
      const bool stop = (v[3].toBool() && taken(id, v[1].toUrl(), v[2].toInt())) || unpressed(id, v[1].toUrl());
      if (item) item->setProperty("stopped", stop);
    }
    if (key == "popped" && v.size() >= 2) {   // (asked, and shown in the page's place, on a turn of its own)
      const QUrl to = v[1].toUrl();
      QTimer::singleShot(0, [id, to] {
        if (!to.isEmpty() && to.scheme() != "about" && !taken(id, to, QWebEnginePage::NavigationTypeOther)) replaced(id, to);
      });
    }
    if (key == "loading") staleHeld(guests.value(id));
    if (key == "loading" && v.size() >= 2 && v[1].toInt() >= 1) {
      tellAddress(id);
      loaded(id, v[1].toInt() == 2);
    }
    if (key == "download" && v.size() >= 2)
      download(guests.value(id), qobject_cast<QWebEngineDownloadRequest *>(v[1].value<QObject *>()));
    if (key == "webauth" && v.size() >= 2) webAuth(id, v[1].value<QObject *>());
    if (key == "framed" && v.size() >= 2) {   // (on a turn of its own: the item's url set inside its own request)
      const QString to = v[1].toString();
      QTimer::singleShot(0, [id, to] { framed(id, to); });
    }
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
  g->host = new HostItem(id);
  g->host->setProperty("euiEmbedHost", QVariant::fromValue<qulonglong>(id));
  g->item->setParentItem(g->host);
  g->item->setProperty("euiEmbed", g->name);
  g->item->setProperty("euiEmbedNode", QVariant::fromValue<qulonglong>(id));
  QObject::connect(g->host, &QQuickItem::widthChanged, g->item, [g] { g->item->setWidth(g->host->width()); });
  QObject::connect(g->host, &QQuickItem::heightChanged, g->item, [g] { g->item->setHeight(g->host->height()); });
  // its page's picture kept its own (`checked`), its delegate being put in it as its page is first shown
  QObject::connect(g->item, &QQuickItem::childrenChanged, g->item, [id] {
    if (Guest *k = guests.value(id); k && k->item) keep(k);
  });
  keep(g);
  QObject::connect(g->item, &QQuickItem::visibleChanged, g->item, [id] {
    keepSeen(id);
    // Hidden, it keeps no place for the keys: Qt Quick has each item keep its own (`focus`), and gave them back to it as it
    // was shown again, from a field pressed meanwhile. On a turn of its own, once Qt Quick is done with the hiding
    if (Guest *k = guests.value(id); k && k->item && !k->item->isVisible())
      QTimer::singleShot(0, k->item, [item = k->item] {
        QQuickItem *root = item->window() ? item->window()->contentItem() : nullptr;
        if (!item->isVisible())
          for (QQuickItem *i = keyed(item); i && i != root; i = i->parentItem())
            if (i->hasFocus()) i->setFocus(false);
      });
  });
  QObject::connect(g->item, &QQuickItem::heightChanged, g->item, [id] { keepSeen(id); });
  // the focus coming into the guest (a click in it) or leaving it said, and the keys then its embed's node's (the
  // layer hands them on to the guest)
  QObject::connect(g->item, &QQuickItem::activeFocusChanged, g->item, [id](bool on) {
    if (Node *n = node(id); n && on && !n->widget->hasFocus()) n->widget->setFocus(Qt::OtherFocusReason);
    emitEvent(id, EUI_WEB_FOCUS, on ? 1 : 0, 0);
  });
  // the pointer, the wheel and the keys at its embed's node, which the layer hands on to the guest; its moves as well
  // (a call's picture takes none: they are the app's, at the box it is drawn in)
  if (g->isTile) g->item->setEnabled(false);
  else if (Node *n = node(id)) {
    n->widget->setProperty("euiGuest", true);
    n->widget->setMouseTracking(true);
  }
  if (auto *w = qobject_cast<QQuickWindow *>(v->onScreen())) watch(w);
  v->embed(id, g->host);
  if (g->isPage) g->item->setProperty("profile", QVariant::fromValue(quickProfileOf(g)));
  if (!g->isTile) chainWheel(g->isPage ? quickProfileOf(g) : QQuickWebEngineProfile::defaultProfile());
  if (g->isTile) {
    g->item->setProperty("profile", QVariant::fromValue(callQuickProfile()));
    if (QObject *s = g->item->property("settings").value<QObject *>()) s->setProperty("playbackRequiresUserGesture", false);
  }
  settle(g);
  if (!g->url.isEmpty()) g->item->setProperty("url", shownOf(g));
  if (g->focus) g->item->forceActiveFocus(Qt::OtherFocusReason);
  return true;
}

// a WebView's page shown: its view (or the quick renderer's item) sent to it, or to the document a sandboxed one is
// framed in, what was waiting for the last let go
void showPage(Guest *g) {
  if (g->url.isEmpty()) return;
  g->loaded = false;
  // said where it is long about it, and again as it has loaded (`loaded`): nothing told a page slow to start on a busy
  // machine from one that never would (Voidcraft's mail, an empty white box, 2026-12-29). Its address is not said
  g->asked.start();
  g->slow = false;
  QTimer::singleShot(slowLoad, qApp, [id = g->id, n = ++g->shows] {
    Guest *k = guests.value(id);
    if (!k || k->shows != n || k->loaded) return;
    k->slow = true;
    fprintf(stderr, "[everyui] %s a web page (%s, %llu) has not loaded %lld s after it was asked for\n",
            timeOfDay().constData(), qPrintable(k->name), (unsigned long long)id, (long long)(k->asked.elapsed() / 1000));
  });
  g->started = false;
  g->waiting.clear();
  if (g->view) g->view->load(shownOf(g));
  else if (g->item) {
    g->item->setProperty("given", QUrl(g->url).toString());
    g->item->setProperty("url", shownOf(g));
  }
}

// a guest's view counted while it is there (`guestViews`: the holes an effect round it punches again)
void counted(QWebEngineView *view) {
  guestViews++;
  QObject::connect(view, &QObject::destroyed, [] { guestViews--; });
}

// what guest `id`'s page tells under raster, heard: its loads, where it has gone, its security key requests
void hearPage(uint64_t id, Guest *g) {
  QObject::connect(g->page, &QWebEnginePage::loadStarted, g->view, [id] { begun(id); });
  QObject::connect(g->page, &QWebEnginePage::loadFinished, g->view, [id](bool ok) {
    tellAddress(id);
    loaded(id, ok);
  });
  if (g->isPage) {
    QObject::connect(g->page, &QWebEnginePage::urlChanged, g->view, [id] { tellAddress(id); });
    QObject::connect(g->page, &QWebEnginePage::loadProgress, g->view, [id] { tellAddress(id); });
  }
  hearAuth(id, g->page);
}

// guest `g`'s page made again under raster, in the profile it is to have now (a page's profile is its own from its
// making): a new page in the view, its settings as they were, the old one let go
void remake(Guest *g) {
  Page *old = g->page;
  g->page = new Page(g->id, profileOf(g), g->view);
  g->page->setBackgroundColor(g->backdrop);   // (as the last was: one seen through is not given it again)
  hearPage(g->id, g);
  g->view->setPage(g->page);
  settle(g);
  if (asking) old->deleteLater();   // (the engine may be waiting on an answer of its)
  else delete old;
  g->loaded = false;
  g->started = false;
}

// guest `id`'s view, made in its node and its page loading: the web engine started with the first
void make(uint64_t id) {
  Guest *g = guests.value(id);
  Node *n = node(id);
  if (!g || g->isTile || g->view || g->item || !n) return;   // (a tile's view is made as its page opens: makeTile)
  if (View *v = viewOf(id); v && makeQuick(id, g, v)) return;
  start(false);
  g->view = new QWebEngineView(n->widget);
  counted(g->view);
  g->page = new Page(id, g->isPage ? profileOf(g) : QWebEngineProfile::defaultProfile(), g->view);
  g->backdrop = backdrop(id);
  g->page->setBackgroundColor(g->backdrop);
  settle(g);
  g->view->setPage(g->page);
  g->view->setContextMenuPolicy(Qt::NoContextMenu);
  g->view->setProperty("euiEmbed", g->name);
  g->view->setGeometry(n->widget->rect());
  g->view->installEventFilter(g->follow);
  hearPage(id, g);
  if (!g->url.isEmpty()) g->view->load(shownOf(g));
  g->view->show();
  if (g->focus) g->view->setFocus(Qt::OtherFocusReason);
  under(g);
  seeThrough(g);   // (an embed's, by its box's ground; a WebView's settled with its page)
}


// ---- calls (everyui.render.QtCalls: DESIGN.md, "Calls on Qt") -----------------------------------------------------
// LiveKit's browser client runs in a page of its own (everyui-embed://everyui-call/call.html), never shown, in a profile
// of its own kept off the record: the program's asks run in it (`eui_web_call_run`), and what comes of them is said on
// its console after a mark, told as EUI_WEB_CALL (a 0, its words; 1 the page's own; 4 loaded, "1" or "0"). What it asks
// of the person is the program's to answer: the microphone and the camera (2: b the ask, the kinds asked for, "microphone
// camera"; `eui_web_call_answer`), and a screen or a window to share (3: b the ask, a line each, "s\tname" a screen, "w\t
// name" a window; `eui_web_call_screen`), where Qt WebEngine has its picker's lists (6.7 on), else the screen alone.
//
// A call's picture is drawn in a box of the app's (`eui_web_tile`) by a page the call's page opens (window.open, "tile.
// html#<node>", of its own origin, so its script draws its tracks in the new page's video element): Qt WebEngine asks
// for a view for it, and the box's is made then, a guest as an embed's is (drawn under what EveryUI draws over it), but
// taking no pointer and no focus. Under raster the call's page has a view, never shown, without which the pages it opens
// are not drawn; under quick it is a WebEngineView item, not visible, in the first window's scene.
const QString CallSaid = QString(QChar(1)) + "everyui-call:";

void callTold(const QString &message, int line, const QString &source) {
  if (message.startsWith(CallSaid)) {
    const QString text = message.mid(CallSaid.size());
    emitEvent(0, EUI_WEB_CALL, 0, 0, &text);
  } else {
    const QString said = QString("%1 (%2:%3)").arg(message, source).arg(line);
    emitEvent(0, EUI_WEB_CALL, 1, 0, &said);
  }
}

bool makeTile(Guest *g);

// the call's page under raster: what it says heard
struct CallPage : QWebEnginePage {
  CallPage(QWebEngineProfile *p, QObject *parent) : QWebEnginePage(p, parent) {}
protected:
  void javaScriptConsoleMessage(JavaScriptConsoleMessageLevel, const QString &message, int line, const QString &source) override {
    callTold(message, line, source);
  }
};

struct Call {
  bool loaded = false;
  QStringList waiting;
  QWebEngineProfile *profile = nullptr;
  QWebEngineView *view = nullptr;
  CallPage *page = nullptr;
  QQuickWebEngineProfile *quickProfile = nullptr;
  QQmlComponent *component = nullptr;
  QQmlContext *context = nullptr;
  QQmlPropertyMap *heard = nullptr;
  QQuickItem *item = nullptr;
  int asked = 0;
  QHash<int, std::function<void(bool)>> asks;
  QHash<int, std::function<void(int, int)>> screens;
};
Call *call = nullptr;

// the call's page under the quick renderer: what it says and how its loading goes written into `heard`, the page it
// opens given the item `place` names (set as it asks, `window`), and what it asks of the person handed to the program
QString callQml() {
  QString qml = R"(import QtQml
import QtWebEngine
WebEngineView {
  id: root
  property int told: 0
  property var place: null
  // seen (its timers run at their pace; a page not visible runs them once a second), but drawn as nothing and taking
  // nothing: clear, under all, of no size
  opacity: 0
  enabled: false
  z: -1
  width: 1
  height: 1
  settings.javascriptCanOpenWindows: true
  settings.playbackRequiresUserGesture: false
  settings.screenCaptureEnabled: true
  onJavaScriptConsoleMessage: (level, message, line, source) => { heard.said = [++told, message, line, source] }
  onLoadingChanged: (info) => { heard.loading = [++told, info.status] }
  onNewWindowRequested: (request) => {
    heard.window = [++told, request.requestedUrl.toString()]
    var t = place
    place = null
    if (t) request.openIn(t)
  }
)";
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 8, 0)
  qml += "  onPermissionRequested: (permission) => { heard.permission = [++told, permission] }\n";
#else
  qml += R"(  onFeaturePermissionRequested: (origin, feature) => {
    var kinds = feature === WebEngineView.MediaAudioCapture ? "microphone"
      : feature === WebEngineView.MediaVideoCapture ? "camera"
      : feature === WebEngineView.MediaAudioVideoCapture ? "microphone camera"
      : feature === WebEngineView.DesktopVideoCapture || feature === WebEngineView.DesktopAudioVideoCapture ? "screen" : ""
    heard.feature = [++told, origin, feature, kinds]
  }
  function answerFeature(origin, feature, ok) { grantFeaturePermission(origin, feature, ok) }
)";
#endif
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 7, 0)
  qml += "  onDesktopMediaRequested: (request) => { heard.screen = [++told, request] }\n";
#endif
  return qml + "}\n";
}

// the profile the call's pages load in: off the record, the embeds' scheme answered in it
QWebEngineProfile *callProfile() {
  if (!call->profile) {
    call->profile = new QWebEngineProfile(qApp);
    call->profile->installUrlSchemeHandler(Scheme, files);
  }
  return call->profile;
}
QQuickWebEngineProfile *callQuickProfile() {
  if (!call->quickProfile) {
    call->quickProfile = new QQuickWebEngineProfile(qApp);
    call->quickProfile->installUrlSchemeHandler(Scheme, files);
  }
  return call->quickProfile;
}

void callRun(const QString &js) {
  if (call->page) call->page->runJavaScript(js);
  else if (call->item) QMetaObject::invokeMethod(call->item, "runJavaScript", Q_ARG(QString, js));
}

void callLoaded(bool ok) {
  if (!call) return;
  const QString said = ok ? "1" : "0";
  emitEvent(0, EUI_WEB_CALL, 4, 0, &said);
  if (!ok) return;
  call->loaded = true;
  // seen, for its timers: a page never shown runs them once a second (its meters, its pings to the server, its
  // pictures' pages kept playing); its view is never shown, so it is told so itself
  if (call->page) call->page->setVisible(true);
  for (const QString &js : call->waiting) callRun(js);
  call->waiting.clear();
}

// the microphone, the camera (`kinds`) asked for, answered by the program; a screen is the person's own choice, made
// in the picker (`askScreen`), and is let
void askScreen(const QStringList &sources, std::function<void(int, int)> chosen);
void askPermission(const QString &kinds, std::function<void(bool)> answer) {
  if (kinds.isEmpty()) answer(false);
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 7, 0)
  else if (kinds == "screen") answer(true);
#else
  else if (kinds == "screen") askScreen(QStringList{"s\t"}, [answer](int kind, int) { answer(kind >= 0); });
#endif
  else {
    const int n = ++call->asked;
    call->asks[n] = answer;
    emitEvent(0, EUI_WEB_CALL, 2, n, &kinds);
  }
}

// a screen or a window to share, of `sources` ("s\tname", "w\tname"), chosen by the program: `chosen` its kind (0 a
// screen, 1 a window, -1 none) and its place among those of its kind
void askScreen(const QStringList &sources, std::function<void(int, int)> chosen) {
  const int n = ++call->asked;
  call->screens[n] = chosen;
  const QString text = sources.join('\n');
  emitEvent(0, EUI_WEB_CALL, 3, n, &text);
}

#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 8, 0)
QString kindsOf(QWebEnginePermission::PermissionType t) {
  switch (t) {
    case QWebEnginePermission::PermissionType::MediaAudioCapture: return "microphone";
    case QWebEnginePermission::PermissionType::MediaVideoCapture: return "camera";
    case QWebEnginePermission::PermissionType::MediaAudioVideoCapture: return "microphone camera";
    case QWebEnginePermission::PermissionType::DesktopVideoCapture:
    case QWebEnginePermission::PermissionType::DesktopAudioVideoCapture: return "screen";
    default: return "";
  }
}
void permission(QWebEnginePermission p) {
  askPermission(kindsOf(p.permissionType()), [p](bool ok) mutable {
    if (ok) p.grant();
    else p.deny();
  });
}
#endif

#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 7, 0)
// the picker's lists, each source by its name, the choice made of the request
void desktop(const QWebEngineDesktopMediaRequest &r) {
  QStringList sources;
  auto add = [&sources](QAbstractListModel *m, const char *kind) {
    for (int i = 0; m && i < m->rowCount(); i++)
      sources << QString(kind) + "\t" + m->data(m->index(i), Qt::DisplayRole).toString().replace('\n', ' ');
  };
  add(r.screensModel(), "s");
  add(r.windowsModel(), "w");
  askScreen(sources, [r](int kind, int index) {
    if (kind == 0 && r.screensModel() && index < r.screensModel()->rowCount()) r.selectScreen(r.screensModel()->index(index));
    else if (kind == 1 && r.windowsModel() && index < r.windowsModel()->rowCount()) r.selectWindow(r.windowsModel()->index(index));
    else r.cancel();
  });
}
#endif

// the box a page the call's page opens is drawn in: its node's, as its address says ("tile.html#<node>")
Guest *tileAt(const QUrl &url) {
  bool ok = false;
  const uint64_t id = url.fragment().toULongLong(&ok);
  Guest *g = ok ? guests.value(id) : nullptr;
  return g && g->isTile ? g : nullptr;
}

// a tile's view (raster's, its page the one opened) or item (quick's), made as its page opens: in its node's widget,
// shown with it, filling it as it changes size (`Follow`)
bool makeTile(Guest *g) {
  Node *n = node(g->id);
  if (!n) return false;
  if (g->view || g->item) return true;
  if (View *v = viewOf(g->id)) return makeQuick(g->id, g, v);
  g->view = new QWebEngineView(n->widget);
  counted(g->view);
  g->page = new Page(g->id, callProfile(), g->view);
  g->page->settings()->setAttribute(QWebEngineSettings::PlaybackRequiresUserGesture, false);
  g->backdrop = backdrop(g->id);
  g->page->setBackgroundColor(g->backdrop);
  g->view->setPage(g->page);
  g->view->setContextMenuPolicy(Qt::NoContextMenu);
  g->view->setProperty("euiEmbed", g->name);
  g->view->setGeometry(n->widget->rect());
  g->view->installEventFilter(g->follow);
  g->view->show();
  under(g);
  // a picture that moves: its view painted again at the screen's pace, as a frame of its page reaches the window only
  // with a paint of the window's own under raster (a page that changes now and then waits for the app's next paint)
  auto *pace = new QTimer(g->view);
  QWebEngineView *view = g->view;   // (the view, not its guest: the guest is let go before the view, which goes later)
  QObject::connect(pace, &QTimer::timeout, view, [view] { if (view->isVisible()) view->update(); });
  pace->start(33);
  return true;
}

// what the quick renderer's call page says, heard as `heard` is written
void callHeard(const QString &key, const QVariant &value) {
  const QVariantList v = value.toList();
  if (key == "said" && v.size() >= 4) callTold(v[1].toString(), v[2].toInt(), v[3].toString());
  if (key == "loading" && v.size() >= 2 && v[1].toInt() >= 1) callLoaded(v[1].toInt() == 2);
  if (key == "window" && v.size() >= 2) {
    Guest *g = tileAt(QUrl(v[1].toString()));
    if (g && makeTile(g) && g->item) call->item->setProperty("place", QVariant::fromValue<QObject *>(g->item));
  }
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 8, 0)
  if (key == "permission" && v.size() >= 2) permission(v[1].value<QWebEnginePermission>());
#else
  if (key == "feature" && v.size() >= 4) {
    const QVariant origin = v[1], feature = v[2];
    askPermission(v[3].toString(), [origin, feature](bool ok) {
      if (call && call->item)
        QMetaObject::invokeMethod(call->item, "answerFeature", Q_ARG(QVariant, origin), Q_ARG(QVariant, feature),
                                  Q_ARG(QVariant, QVariant(ok)));
    });
  }
#endif
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 7, 0)
  if (key == "screen" && v.size() >= 2) desktop(v[1].value<QWebEngineDesktopMediaRequest>());
#endif
}

// the call's page made, loading `url`: under quick an item in the first window's scene, under raster a page in a view
// never shown
void startCall(const QString &url) {
  call = new Call;
  if (view) {
    QQuickWindow *w = qobject_cast<QQuickWindow *>(view->onScreen());
    if (!w || !quickReady()) {
      callLoaded(false);
      return;
    }
    start(true);
    call->component = new QQmlComponent(engine);
    call->component->setData(callQml().toUtf8(), QUrl());
    call->context = new QQmlContext(engine);
#if QT_VERSION >= QT_VERSION_CHECK(6, 11, 0)
    call->heard = QQmlPropertyMap::create(call->context);
#else
    call->heard = new QQmlPropertyMap(call->context);
#endif
    call->context->setContextProperty("heard", call->heard);
    QObject::connect(call->heard, &QQmlPropertyMap::valueChanged, call->context, callHeard);
    call->item = qobject_cast<QQuickItem *>(call->component->create(call->context));
    if (!call->item) {
      qWarning("EveryUI: the call's page was not made: %s", qPrintable(call->component->errorString()));
      callLoaded(false);
      return;
    }
    call->item->setParentItem(w->contentItem());
    call->item->setProperty("profile", QVariant::fromValue(callQuickProfile()));
    call->item->setProperty("url", QUrl(url));
    return;
  }
  start(false);
  call->view = new QWebEngineView(window);   // (hidden in the first window: a page whose view is in none opens pages
  call->view->hide();                         // that are not drawn)
  call->page = new CallPage(callProfile(), call->view);
  QWebEngineSettings *s = call->page->settings();
  s->setAttribute(QWebEngineSettings::JavascriptCanOpenWindows, true);
  s->setAttribute(QWebEngineSettings::PlaybackRequiresUserGesture, false);
  s->setAttribute(QWebEngineSettings::ScreenCaptureEnabled, true);
  call->view->setPage(call->page);
  QObject::connect(call->page, &QWebEnginePage::loadFinished, call->page, [](bool ok) { callLoaded(ok); });
  QObject::connect(call->page, &QWebEnginePage::newWindowRequested, call->page, [](QWebEngineNewWindowRequest &r) {
    Guest *g = tileAt(r.requestedUrl());
    if (g && makeTile(g) && g->page) r.openIn(g->page);
  });
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 8, 0)
  QObject::connect(call->page, &QWebEnginePage::permissionRequested, call->page, permission);
#else
  QObject::connect(call->page, &QWebEnginePage::featurePermissionRequested, call->page,
                   [](const QUrl &origin, QWebEnginePage::Feature feature) {
    const QString kinds = feature == QWebEnginePage::MediaAudioCapture ? "microphone"
      : feature == QWebEnginePage::MediaVideoCapture ? "camera"
      : feature == QWebEnginePage::MediaAudioVideoCapture ? "microphone camera"
      : feature == QWebEnginePage::DesktopVideoCapture || feature == QWebEnginePage::DesktopAudioVideoCapture ? "screen" : "";
    askPermission(kinds, [origin, feature](bool ok) {
      if (call && call->page)
        call->page->setFeaturePermission(origin, feature, ok ? QWebEnginePage::PermissionGrantedByUser
                                                            : QWebEnginePage::PermissionDeniedByUser);
    });
  });
#endif
#if QTWEBENGINECORE_VERSION >= QT_VERSION_CHECK(6, 7, 0)
  QObject::connect(call->page, &QWebEnginePage::desktopMediaRequested, call->page, desktop);
#endif
  call->page->load(QUrl(url));
}

// the call's page let go as the loop ends, with the views (before the application, whose end stops the engine)
qint64 callProcess() { return call ? processOf(call->view, call->item) : 0; }

void letGoCall() {
  if (!call) return;
  delete call->view;   // (its page with it)
  delete call->item;
  delete call->context;
  delete call->component;
  call->view = nullptr;
  call->page = nullptr;
  call->item = nullptr;
  call->context = nullptr;
  call->component = nullptr;
  call->heard = nullptr;
  call->loaded = false;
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
  g->at.clear();   // (its address told again, though it is the same)
  g->loaded = false;
  g->started = false;
  g->waiting.clear();
  if (g->url.isEmpty()) return;
  showPage(g);
}

// who a WebView's page says is asking (empty: the engine's own), for the loads after it: a profile of that agent's
void eui_web_agent(uint64_t id, const char *agent) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || g->agent == QString::fromUtf8(agent)) return;
  g->agent = QString::fromUtf8(agent);
  if (g->fresh) {   // (a fresh page's profile is its own: told who is asking, and kept)
    const QString said = g->agent.isEmpty() ? QString() : g->agent;
    if (g->profile) g->profile->setHttpUserAgent(said);
    if (g->quickProfile) g->quickProfile->setHttpUserAgent(said);
    if (g->profile || g->quickProfile) showPage(g);
  } else if (g->view) {
    remake(g);
    if (!g->url.isEmpty()) g->view->load(shownOf(g));
  } else if (g->item) {
    g->item->setProperty("profile", QVariant::fromValue(quickProfileOf(g)));
  }
}

// whether the program is asked of each navigation of a WebView's top document before it is made (`taken`: EUI_WEB_ASK)
void eui_web_asks(uint64_t id, int32_t on) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage) return;
  g->asks = on != 0;
  outside(g);
  if (g->item) g->item->setProperty("asks", g->asks);
}

// a WebView's page in a profile of its own (1: off the record, shared with no other, gone after its page), or in its
// agent's again (0), for the loads after it (the app loads its page again)
void eui_web_fresh(uint64_t id, int32_t on) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage || g->fresh == (on != 0)) return;
  QWebEngineProfile *old = g->profile;
  QQuickWebEngineProfile *quickOld = g->quickProfile;
  g->fresh = on != 0;
  g->profile = nullptr;
  g->quickProfile = nullptr;
  if (g->view) {
    letGoProfile(old, g->page);
    remake(g);
  } else if (g->item) {
    QQuickWebEngineProfile *now = quickProfileOf(g);
    g->item->setProperty("profile", QVariant::fromValue(now));
    chainWheel(now);
    letGoProfile(quickOld, nullptr);   // (the item has another now)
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
// or on its ground (0: `eui_web_ground`)
void eui_web_clear(uint64_t id, int32_t on) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage) return;
  g->clear = on != 0;
  if (g->kept) g->kept->ground = standIn(g);
  settle(g);
}

// a WebView's page's ground, 0xrrggbb: what it is drawn on where it is not clear (the theme's background until its page
// has loaded, then black), given to its page and view now where they are made, else as they are
void eui_web_ground(uint64_t id, int32_t rgb) {
  Guest *g = guests.value(id);
  if (!g || !g->isPage) return;
  g->ground = QColor((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff);
  if (!g->first.alpha() || (rgb & 0xffffff)) g->first = g->ground;   // (black after the first is its loaded page's, a browser's)
  if (g->kept) g->kept->ground = standIn(g);
  if (!g->clear) grounded(g);
}

// the colour scheme sandboxed pages' frames are in (`colorScheme`: "dark", else "light"), for the hosts made after it and
// put on each shown now
void eui_web_scheme(const char *said) {
  const QString now = QString::fromUtf8(said) == "dark" ? "dark" : "light";
  if (now == colorScheme) return;
  colorScheme = now;
  for (Guest *g : guests)
    if (g->loaded) declareScheme(g);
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

// guest `id`'s page given the keys (1), or its window's root (0). A sandboxed page's frame focused in its host each time
// (`focusPage`): the view may have the focus already with its host's own frame focused, a page loaded since it took it
void eui_web_focus(uint64_t id, int32_t on) {
  if (Guest *g = guests.value(id)) {
    g->focus = on != 0;
    if (g->item) {   // the quick renderer's: its item's focus, else its window's root's, as raster gives it
      if (on) {
        keyed(g->item)->forceActiveFocus(Qt::OtherFocusReason);
        if (Node *n = node(id)) n->widget->setFocus(Qt::OtherFocusReason);
        focusPage(g);
      }
      else letGoItem(g);
      if (!on)
        if (Win *w = winOf(id); w && node(w->root)) node(w->root)->widget->setFocus(Qt::OtherFocusReason);
      return;
    }
    if (!g->view) return;
    if (on) {
      g->view->setFocus(Qt::OtherFocusReason);
      focusPage(g);
    }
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
      letGoProfile(g->quickProfile, g->item);
    }
    if (g->view) {
      letGoProfile(g->profile, g->page);
      if (asking) {   // let go of as the app answers of a navigation (`taken`): once the engine has its answer
        g->view->hide();
        QMetaObject::invokeMethod(qApp, [view = QPointer<QWebEngineView>(g->view), page = QPointer<QWebEnginePage>(g->page)] {
          if (view) view->setPage(nullptr);
          if (page) page->deleteLater();
          if (view) view->deleteLater();
        }, Qt::QueuedConnection);
      } else {
        g->view->setPage(nullptr);
        if (g->page) g->page->deleteLater();
        g->view->deleteLater();
      }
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

// the answer to request `job`: its bytes and their type (none for no such file), from any thread
void eui_web_reply(uint64_t job, const uint8_t *bytes, size_t length, const char *mime) {
  if (!files) return;
  QByteArray data(reinterpret_cast<const char *>(bytes), qsizetype(length));
  QByteArray type(mime ? mime : "");
  if (QThread::currentThread() == files->thread()) {
    if (repliesTaken) files->answer(job, data, type);
    return;
  }
  std::lock_guard<std::mutex> held(replying);
  if (repliesTaken)
    QMetaObject::invokeMethod(files, [job, data, type] { if (files) files->answer(job, data, type); }, Qt::QueuedConnection);
}


// the call's page (everyui.render.QtCalls) started loading `url`, once: what it says told as EUI_WEB_CALL
void eui_web_call(const char *url) {
  if (!call) startCall(QString::fromUtf8(url));
}

// a script run in the call's page, held until it has loaded
void eui_web_call_run(const char *script) {
  if (!call) return;
  QString js = QString::fromUtf8(script);
  if (!call->loaded) call->waiting << js;
  else callRun(js);
}

// the program's answer to the call page's ask `ask` for the microphone or the camera (EUI_WEB_CALL 2): let or not
void eui_web_call_answer(int32_t ask, int32_t allow) {
  if (!call) return;
  auto answer = call->asks.take(ask);
  if (answer) answer(allow != 0);
}

// the program's choice for the call page's ask `ask` of a screen to share (EUI_WEB_CALL 3): `kind` 0 a screen, 1 a
// window, -1 none (the sharing refused), `index` its place among its kind's
void eui_web_call_screen(int32_t ask, int32_t kind, int32_t index) {
  if (!call) return;
  auto chosen = call->screens.take(ask);
  if (chosen) chosen(kind, index);
}

// node `id` a box a call draws a picture in: its view made as the call's page opens a page for it ("tile.html#<id>")
void eui_web_tile(uint64_t id) {
  Node *n = node(id);
  if (!n || guests.contains(id)) return;
  auto *g = new Guest;
  g->id = id;
  g->isTile = true;
  g->name = "call";
  g->follow = new Follow(id);
  g->follow->setParent(n->widget);
  n->widget->installEventFilter(g->follow);
  guests[id] = g;
  if (viewOf(id) || n->widget->isVisible()) tileShown(g);   // (quick's items draw whatever raster's widgets show)
}

}  // extern "C"

extern "C" {

// whether the web engine plays a sound or a video of `type` (with its parameters, `codecs`, as the engine reads them):
// 1 where its own answer is "probably" or "maybe", else 0; from the table of its answers once it has given them, and
// before that from what every Chromium plays (`opened`), the engine asked meanwhile. Never waits
int32_t eui_web_plays(const char *type) {
  const QString t = QString::fromUtf8(type).trimmed();
  if (playsAnswered) return fromTable(t);
  QTimer::singleShot(0, [] { probeStart(); });   // (the engine started on a turn of its own, not inside the asking)
  const auto [container, codecs] = partsOf(t);
  return opened(container, codecs);
}

// the engine asked what it plays now, its answers kept for every question after (`eui_web_plays`)
void eui_web_prepare_plays(void) { probeStart(); }

// whether the engine's own answers are in (0 while what every Chromium plays answers)
int32_t eui_web_plays_known(void) { return playsAnswered ? 1 : 0; }

// The engine started before the first guest asks for it (Voidcraft's first editor and Terminal paid for it in their
// embed's turn, 0.6 to 0.9 s): its guests' profile, the quick renderer's where it draws, with their scheme (`start`,
// which makes the engine's context: Chromium, its GPU, 0.3 s and more here), then on a turn of its own what it plays
// asked (`probeStart`). Called on a turn of its own after the first window's first paint (`WebGuest.warm`)
void eui_web_warm(void) { start(view != nullptr); }

// A spec's: guest `id`'s picture lost as Qt WebEngine loses one, its texture let go of and its name given to a magenta
// one, and no frame asked of its page (`on` 1; 2, copied first, as when its window is given no frame), until told to be
// (0). 1 where the guest has a picture to lose
int32_t eui_web_lose(uint64_t id, int32_t on) {
  Guest *g = guests.value(id);
  if (!g || !g->item || !g->kept || (on && g->kept->has != Kept::Own)) return 0;
  g->unmended = on != 0;
  if (on) {
    g->kept->lose = on;
    g->item->window()->update();   // (a frame of the window's, no change of any item's)
    if (QQuickItem *k = g->item->childItems().value(0)) for (QQuickItem *each : k->childItems()) each->update();
  } else keepSeen(id);
  return 1;
}

}  // extern "C"
