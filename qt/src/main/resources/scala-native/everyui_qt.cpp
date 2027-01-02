// EveryUI's render library on Qt 6 Widgets (the ABI: everyui.h).
//
// The program owns the tree's meaning; this library owns the widgets. Every container is an EuiBox, a QWidget placed
// at the program's x and y and size, painting its own look (background or gradient, corners, border, a drawing's
// figures) and its children's box shadows and focus rings. Text is an EuiText painting a QTextLayout, so what is
// measured is what is drawn; a picture is an EuiImage; a field a frameless QLineEdit, and a box of lines a frameless
// QPlainTextEdit, so typing, IME, selection and the context menu are Qt's own. What a widget cannot be by itself
// (turned, scaled, blurred, darkened, tinted, faded at its edges, seen through) an EuiEffect draws over it. Input is
// heard once, at the application, and walked up the node chain.

#include "everyui_qt.h"
#include "everyui_exit.h"
#include "everyui_display.h"
#include "everyui_qt_view.h"
#include "everyui_qt_atspi.h"

#include <QAbstractEventDispatcher>
#include <QAccessibleObject>
#include <QAccessibleWidget>
#include <QBackingStore>
#include <QBuffer>
#include <QCache>
#include <QClipboard>
#include <QDesktopServices>
#include <QDir>
#include <QElapsedTimer>
#include <QEnterEvent>
#include <QFile>
#include <QFileInfo>
#include <QDropEvent>
#include <QFontDatabase>
#include <QFontInfo>
#include <QGraphicsEffect>
#include <QGlyphRun>
#include <QImageReader>
#include <QKeyEvent>
#include <QLineEdit>
#include <QMenu>
#include <QMimeData>
#include <QNativeGestureEvent>
#include <QPaintEngine>
#include <QPixmapCache>
#include <QPainter>
#include <QPointer>
#include <QPainterPath>
#include <QPlainTextEdit>
#include <QScrollBar>
#include <QRawFont>
#include <QScreen>
#include <QStyle>
#include <QStyleHints>
#include <memory>
#include <QSurfaceFormat>
#include <QSvgRenderer>
#include <QTextBlock>
#include <QTextBoundaryFinder>
#include <QTextLayout>
#include <QThread>
#include <QTimeZone>
#include <QThreadPool>
#include <QTimer>
#include <dlfcn.h>
#if defined(__GLIBC__)
#include <malloc.h>
#endif
#include <QToolTip>
#include <QUrl>
#include <QWheelEvent>
#include <QWindow>
#include <QNetworkInformation>
#include <QRegularExpression>
#include <QXmlStreamReader>
#include <QXmlStreamWriter>
#include <QPlatformSurfaceEvent>
#include <QQuickItem>
#include <QQuickWindow>
#include <QInputMethod>
#include <QInputMethodEvent>
#include <QPointingDevice>
#include <QTextCharFormat>
#include <QTouchEvent>
#include <algorithm>
#include <atomic>
#include <thread>
#include <cmath>
#include <csignal>
#include <functional>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <deque>
#include <vector>
#if defined(__linux__)
#include <linux/perf_event.h>
#include <sys/syscall.h>
#include <unistd.h>
#endif

// The collector's defaults on Scala Native (EveryUIQtPlugin's everyuiQtHeapCap and everyuiQtGcThreads, defined as
// EVERYUI_GC_MAXIMUM_HEAP_SIZE and EVERYUI_GC_NPROCS): put in the environment before main, where Scala Native starts
// its collector, which reads them there, unless the environment the program was started in has them already, so a
// launcher's or a person's own GC_MAXIMUM_HEAP_SIZE and GC_NPROCS win. The JVM's edition is built without them.
#if defined(EVERYUI_GC_MAXIMUM_HEAP_SIZE) || defined(EVERYUI_GC_NPROCS)
#include <string>
#include <unistd.h>
namespace {
__attribute__((constructor)) void euiCollectorDefaults() {
#ifdef EVERYUI_GC_MAXIMUM_HEAP_SIZE
  setenv("GC_MAXIMUM_HEAP_SIZE", EVERYUI_GC_MAXIMUM_HEAP_SIZE, 0);
#endif
#ifdef EVERYUI_GC_NPROCS
  // at most the processors less one, as Commix takes its own default
  long others = std::max(1L, sysconf(_SC_NPROCESSORS_ONLN) - 1L);
  setenv("GC_NPROCS", std::to_string(std::min(long(EVERYUI_GC_NPROCS), others)).c_str(), 0);
#endif
}
}  // namespace
#endif

// fontconfig started as the layer is loaded, on a thread of its own: its configuration read and its fonts' caches
// mapped (FcInit), which the drawing thread did as the first face was registered (eui_load_font) or the first words were
// laid out, after the application was made. It is the one part of the fonts that is the process's: Qt's font database
// is made with the application and its faces are each thread's own, so they are made where they are drawn. Found in the
// fontconfig Qt has loaded (Linux's; elsewhere there is none to start).
#if defined(__linux__)
namespace {
__attribute__((constructor)) void euiFontconfigAhead() {
  std::thread([] {
    if (void *fc = dlopen("libfontconfig.so.1", RTLD_LAZY | RTLD_NOLOAD)) {
      if (auto init = reinterpret_cast<int (*)()>(dlsym(fc, "FcInit"))) init();
      dlclose(fc);
    }
  }).detach();
}
}  // namespace
#endif

namespace eui {

QApplication *app = nullptr;
QWidget *window = nullptr;
uint64_t root = 0;
int guestViews = 0;
std::vector<Win *> wins;

Win *winAt(const QWidget *w) {
  const QWidget *top = w ? w->window() : nullptr;
  for (Win *x : wins)
    if (x->top == top) return x;
  return nullptr;
}

Win *winOf(uint64_t id) {
  if (id == 0) {
    for (Win *x : wins)
      if (!x->closed) return x;
    return nullptr;
  }
  for (uint64_t at = id; Node *n = node(at); at = n->parent)
    if (n->top) {
      for (Win *x : wins)
        if (x->root == at) return x;
      return nullptr;
    }
  return nullptr;
}

// the quick renderer's popups (eui_popup): each a window of its own drawn by a view of its own, by the popup's node
QHash<uint64_t, View *> popupViews;
QHash<uint64_t, Surface *> popupSurfaces;

View *viewOf(uint64_t id) {
  if (Win *w = winOf(id)) return w->view;
  if (!view || popupViews.isEmpty()) return nullptr;
  for (uint64_t at = id; Node *n = node(at); at = n->parent)
    if (n->popup) return popupViews.value(at);
  return nullptr;
}

// the view drawing the window whose top level (raster's, the model's under quick) is `top`
View *viewAt(const QWidget *top) {
  if (Win *w = winAt(top)) return w->view;
  return popupViews.isEmpty() ? nullptr : popupViews.value(top ? top->property("eui").toULongLong() : 0);
}

// every view: each window's and each popup's
template <typename F> void eachView(F f) {
  for (Win *w : wins)
    if (w->view) f(w->view);
  for (View *v : popupViews) f(v);
}

namespace {

eui_event_fn callback = nullptr;
std::vector<Node *> nodes;   // by number - 1; a freed node's slot is null and its number is not used again
QWidget *limbo = nullptr;    // where a node taken from its parent waits: never shown, so it never becomes a window
uint64_t calls = 0, serial = 0;
// what the idle audit counts at all times (eui_audit_report): frames ticked, the program's timers fired, offscreen
// effect renders, and calls posted to this thread from another
uint64_t tickCount = 0, timerCount = 0, effectCount = 0;
// and the time the window took to paint (its update requests: drawn and put on the screen), and motions to step
double paintMs = 0, stepMs = 0;
std::atomic<uint64_t> postCount{0};
long live = 0;
QElapsedTimer started;
bool keepRunning = false;   // going on with the window closed (eui_keep_running)
// a picture decoded: its first frame, whole; whether it has more of them (a moving one: "moving pictures"), and those
// frames' encoded bytes, where it was given by its bytes (a file's are read from the file)
struct Picture : QImage {
  bool moves = false;
  QByteArray bytes;
  Picture() = default;
  Picture(const QImage &image) : QImage(image) {}
  qsizetype kb() const { return std::max<qsizetype>(1, (sizeInBytes() + bytes.size()) / 1024); }
};
double pictureBudget = 192 * 1024;            // KB (eui_image_cache), what moving pictures hold taken from it
QCache<QString, Picture> images(192 * 1024);   // pictures given by their bytes, by name; their cost in KB
QHash<QString, QByteArray> svgs;              // SVG pictures given by their bytes, by name
// pictures being decoded by the layer's threads, in the order asked (eui_image_decode)
struct Decoding {
  uint64_t ticket = 0;
  QString name;
  bool file = false;
  bool done = false;
  bool ok = false;
  Picture image;
  QByteArray svg;
};
std::deque<Decoding *> decodings;
uint64_t lastDecoding = 0;
QHash<QString, Picture> handed;   // files' pictures, for the nodes told them on this turn
bool handedClearing = false;
uint64_t decodedOff = 0, decodedThere = 0;   // pictures decoded by the layer's threads, and on the drawing thread
uint64_t handedShown = 0;                     // nodes given a file's picture decoded by them
QStringList handedOrder;                      // the first names handed over, in order (eui_image_report)

// An SVG document as QtSvg draws it as a browser does: QtSvg reads a length in percent as that many pixels (a
// `<rect width="100%">` 100 pixels wide, whatever the drawing's size; Qt 6.4 to 6.12), where SVG makes it a share of
// the viewport the element is in (the nearest `<svg>`'s viewBox, else its width and height): a checkerboard of a
// pattern over `width="100%" height="100%"` drew as a 100-pixel square in its box's corner. Each percent length is
// written as the user units it is (x, width and the like of the viewport's width, y and height of its height, r of its
// diagonal over the square root of two), except on what measures in its object's own bounding box (a gradient's, a
// pattern's or a mask's own attributes, a filter's) and on the outermost `<svg>`'s width and height, which say its box:
// those, in percent with a viewBox, become the viewBox's (a browser's natural size then follows the viewBox's). A
// document with no percent length, or none QXmlStreamReader reads, is handed back as it came.
QByteArray svgSized(const QByteArray &doc) {
  if (!doc.contains('%')) return doc;
  QXmlStreamReader in(doc);
  in.setNamespaceProcessing(false);
  QByteArray out;
  QXmlStreamWriter w(&out);
  struct Port { double width, height; };
  std::vector<Port> ports;
  bool changed = false;
  auto number = [](const QString &s, bool *ok) { return QStringView(s).trimmed().toDouble(ok); };
  auto absolute = [&](const QString &s, double ofPort, double fallback) {
    bool ok = false;
    QString t = s.trimmed();
    if (t.endsWith('%')) {
      double v = number(t.chopped(1), &ok);
      return ok ? v / 100.0 * ofPort : fallback;
    }
    if (t.endsWith("px")) t.chop(2);
    double v = number(t, &ok);
    return ok ? v : fallback;
  };
  static const QStringList across = {"x", "width", "cx", "rx", "x1", "x2", "fx", "dx"};
  static const QStringList down = {"y", "height", "cy", "ry", "y1", "y2", "fy", "dy"};
  static const QStringList ownBox = {"linearGradient", "radialGradient", "pattern", "mask", "filter", "clipPath"};
  while (!in.atEnd()) {
    in.readNext();
    if (in.tokenType() == QXmlStreamReader::StartElement) {
      QString tag = in.qualifiedName().toString();
      QString local = tag.mid(tag.indexOf(':') + 1);
      QXmlStreamAttributes attrs = in.attributes();
      Port port = ports.empty() ? Port{0, 0} : ports.back();
      bool outermost = local == "svg" && ports.empty();
      w.writeStartElement(tag);
      if (local == "svg") {
        QStringList box = attrs.value("viewBox").toString().split(QRegularExpression("[\\s,]+"), Qt::SkipEmptyParts);
        bool okW = false, okH = false;
        double bw = box.size() == 4 ? box[2].toDouble(&okW) : 0, bh = box.size() == 4 ? box[3].toDouble(&okH) : 0;
        bool hasBox = okW && okH && bw > 0 && bh > 0;
        double ww = absolute(attrs.value("width").toString(), port.width, hasBox ? bw : 0);
        double wh = absolute(attrs.value("height").toString(), port.height, hasBox ? bh : 0);
        if (outermost) {
          ww = attrs.value("width").toString().trimmed().endsWith('%') ? (hasBox ? bw : 0) : ww;
          wh = attrs.value("height").toString().trimmed().endsWith('%') ? (hasBox ? bh : 0) : wh;
        }
        ports.push_back(hasBox ? Port{bw, bh} : Port{ww, wh});
      } else ports.push_back(port);
      bool skip = ownBox.contains(local);
      for (const QXmlStreamAttribute &a : attrs) {
        QString name = a.qualifiedName().toString(), value = a.value().toString();
        if (value.trimmed().endsWith('%') && !skip) {
          bool box = outermost && (name == "width" || name == "height");
          double of = across.contains(name) ? port.width : down.contains(name) ? port.height
                    : name == "r" ? std::sqrt((port.width * port.width + port.height * port.height) / 2.0) : -1;
          if (box) {
            const Port &mine = ports.back();
            double v = name == "width" ? mine.width : mine.height;
            if (v > 0 && attrs.hasAttribute("viewBox")) {
              value = QString::number(v);
              changed = true;
            }
          } else if (of > 0 && !outermost) {
            value = QString::number(absolute(value, of, 0));
            changed = true;
          }
        }
        w.writeAttribute(name, value);
      }
    } else if (in.tokenType() == QXmlStreamReader::EndElement) {
      if (!ports.empty()) ports.pop_back();
      w.writeEndElement();
    } else if (in.tokenType() != QXmlStreamReader::Invalid) w.writeCurrentToken(in);
  }
  if (in.hasError() || !changed) return doc;
  return out;
}

// the SVG document a picture's name is: given by its bytes, or a file of one; none for any other picture
QByteArray svgOf(const QString &name) {
  if (name.isEmpty()) return QByteArray();
  if (svgs.contains(name)) return svgs.value(name);
  if (name.endsWith(".svg", Qt::CaseInsensitive)) {
    QFile f(name);
    if (f.open(QIODevice::ReadOnly)) return svgSized(f.readAll());
  }
  return QByteArray();
}

bool frameAsked = false, deferredTick = false;
// whether any window has painted once: the frame clock ticks from then
bool anyPainted() {
  for (Win *w : wins)
    if (w->painted && !w->closed) return true;
  return false;
}
// the first window still open, and its root: what a call naming no window means (`window`, `root`), kept as windows close
void refirst() {
  Win *f = winOf(0);
  window = f ? f->top : nullptr;
  root = f ? f->root : 0;
  // (the quick renderer's: its view and surface; none while no window is open, `view` still saying it draws)
  if (view) {
    if (f && f->view) view = f->view;
    surface = f ? f->surface : nullptr;
  }
}
// whether `w` is the top level of one of the app's windows
bool isTop(const QWidget *w) {
  for (Win *x : wins)
    if (x->top == w) return true;
  return false;
}
void motionsLater();   // (motion: its own section)
void wordPicturesStale(uint64_t id);   // (the pictures that move among a node's words: their own section)
bool filming();        // (whether there is a moving picture, and each played or resting: moving pictures' section)
void refreshFilms();
void popupGone(uint64_t id);   // (popups: their own section)
void relook(uint64_t id);   // (an effect or not: applyEffect's section)
QObject *tickFilter();   // (the frame clock's, Ticks)
QSet<uint64_t> turned;   // the nodes drawn turned or scaled (applyEffect): the pointer finds what is drawn (`drawnAt`)
struct Frame { double start, update, paint, end; };
std::vector<Frame> frames;
bool recording = false;
std::optional<Frame> pendingFrame;

// what is drawn may have changed: every call of the program's that changes what is in the window, and every event it hears
// (which may change what the layer draws of its own, a selection lit, a hover), moves it on. A drawing kept of a node
// (EuiEffect's) is good only while it stands still; a motion's own steps do not move it (stepMotion), nor does what is
// read, nor a change to what is in no window: rows built for a list out of sight (Voidcraft's, all the time) drew a
// still blurred backdrop again each time, and a frame that changed nothing in the window waited on a paint of others
uint64_t looks = 0;
// whether a node is in a window: under the root, or a popup's box (eui_popup), or one of those itself
bool inWindow(uint64_t id) {
  for (Node *n = node(id); n; n = node(n->parent))
    if (n->popup || n->top) return true;
  return false;
}
// a call of the program's, and one that changes `id` (0: the window), moving `looks` on where that is in a window
inline void count(uint64_t id) {
  calls++;
  if (id == 0 || inWindow(id)) looks++;
  viewTouched(id);   // (and what the quick renderer draws of it: DESIGN.md)
}
// a call of the program's that changes nothing drawn: a read, a node made (in no window yet), a timer
inline void asked() { calls++; }
// the size the app is drawn at (eui_set_f64(0, EUI_SCALE)): every length the program gives is drawn that many times over,
// and every one it reads back is in its own units again
double zoom = 1;
inline double Z(double v) { return v * zoom; }
double nowMs() {
  if (!started.isValid()) started.start();
  return started.nsecsElapsed() / 1e6;
}
// `f` on the thread that draws after `ms`, by a precise timer: to the microsecond from Qt 6.8, in whole milliseconds
// before it, which took no finer interval
template <typename F> void preciseAfter(double ms, F f) {
#if QT_VERSION >= QT_VERSION_CHECK(6, 8, 0)
  QTimer::singleShot(std::chrono::microseconds(int64_t(std::max(ms, 0.0) * 1000)), Qt::PreciseTimer, app, std::move(f));
#else
  QTimer::singleShot(std::chrono::milliseconds(std::llround(std::max(ms, 0.0))), Qt::PreciseTimer, app, std::move(f));
#endif
}
// what it is drawn with: its motion's while one moves it, else its own
double opacityOf(const Node &n) { return n.moveOpacity.value_or(n.opacity); }
double rotationOf(const Node &n) { return n.moveRotation.value_or(n.rotation); }
QPointF scaleOf(const Node &n) { return n.moveScale.value_or(QPointF(n.scale, n.scale)); }
bool shown(const Node &n) { return n.visible && opacityOf(n) > 0; }
uint64_t idOf(const QObject *o) { return o ? o->property("eui").toULongLong() : 0; }
QPointF placed(QWidget *w, QPointF p);
void wordsTouched(uint64_t id);
void firstPaint(Win *w);   // (a window's first paint said: its own section)
bool isEditor(int kind) { return kind == EUI_FIELD || kind == EUI_SECRET || kind == EUI_AREA; }
QString str(const char *s) { return QString::fromUtf8(s ? s : ""); }

// "x y blur #hex", or none for ""
Shadow parseShadow(const QString &s) {
  Shadow r;
  QStringList p = s.split(' ', Qt::SkipEmptyParts);
  if (p.size() < 4) return r;
  r.x = p[0].toDouble();
  r.y = p[1].toDouble();
  r.blur = p[2].toDouble();
  r.color = parseColor(p[3]);
  r.on = r.color.isValid();
  return r;
}

// "linear <angle> <stops>" or "radial <x> <y> <radius> <stops>", the stops as everyui.Gradient encodes them
// ("#rrggbbaa at,..."); none for ""
Paint parsePaint(const QString &s) {
  Paint p;
  QStringList head = s.split(' ', Qt::SkipEmptyParts);
  if (head.size() < 3) return p;
  int stopsAt = 0;
  if (head[0] == "linear") {
    p.kind = 1;
    p.angle = head[1].toDouble();
    stopsAt = 2;
  } else if (head[0] == "radial" && head.size() >= 5) {
    p.kind = 2;
    p.x = head[1].toDouble();
    p.y = head[2].toDouble();
    p.radius = head[3].toDouble();
    stopsAt = 4;
  } else return p;
  for (const QString &stop : head.mid(stopsAt).join(' ').split(',', Qt::SkipEmptyParts)) {
    QStringList kv = stop.trimmed().split(' ');
    if (kv.size() == 2) p.stops.push_back({kv[1].toDouble(), parseColor(kv[0])});
  }
  if (p.stops.empty()) p.kind = 0;
  return p;
}

// the paint as a brush over `r`: a linear one by a CSS angle (0 up, 90 right), as the JavaFX backend lays it
QBrush brushOf(const Paint &p, const QRectF &r) {
  QGradientStops stops;
  for (auto &[at, c] : p.stops) stops.push_back({std::clamp(at, 0.0, 1.0), c});
  if (p.kind == 2) {
    QRadialGradient g(r.topLeft() + QPointF(Z(p.x), Z(p.y)), std::max(0.01, Z(p.radius)));
    g.setStops(stops);
    return QBrush(g);
  }
  double rad = p.angle * M_PI / 180.0, dx = std::sin(rad) / 2, dy = -std::cos(rad) / 2;
  QLinearGradient g(r.x() + (0.5 - dx) * r.width(), r.y() + (0.5 - dy) * r.height(),
                    r.x() + (0.5 + dx) * r.width(), r.y() + (0.5 + dy) * r.height());
  g.setStops(stops);
  return QBrush(g);
}

// a box blur three times over (close to a Gaussian), in place, on a premultiplied image
void blurImage(QImage &img, int radius) {
  if (radius < 1) return;
  const int w = img.width(), h = img.height();
  std::vector<uint32_t> line(std::max(w, h));
  auto pass = [&](uint32_t *p, int n, int stride) {
    for (int k = 0; k < 3; k++) {
      for (int i = 0; i < n; i++) line[i] = p[i * stride];
      int sum[4] = {0, 0, 0, 0};
      auto add = [&](uint32_t c, int sign) {
        for (int b = 0; b < 4; b++) sum[b] += sign * int((c >> (b * 8)) & 255);
      };
      for (int i = -radius; i <= radius; i++) add(line[std::clamp(i, 0, n - 1)], 1);
      const int span = 2 * radius + 1;
      for (int i = 0; i < n; i++) {
        uint32_t c = 0;
        for (int b = 0; b < 4; b++) c |= uint32_t(sum[b] / span) << (b * 8);
        p[i * stride] = c;
        add(line[std::clamp(i - radius, 0, n - 1)], -1);
        add(line[std::clamp(i + radius + 1, 0, n - 1)], 1);
      }
    }
  };
  auto *bits = reinterpret_cast<uint32_t *>(img.bits());
  const int stride = img.bytesPerLine() / 4;
  for (int y = 0; y < h; y++) pass(bits + y * stride, w, 1);
  for (int x = 0; x < w; x++) pass(bits + x, h, stride);
}

// ---- text ----------------------------------------------------------------------------------------------------

// the weights each family was asked for at drawn at, by family, weight and slant (cssWeight); forgotten when a font
// file is loaded, which may add a face to one
QHash<QString, int> weightsChosen;

// the weight a browser draws `weight` at, of the weights `have` (in order) that a family has faces of (CSS Fonts 4's
// matching): 400 to 500 tries itself up to 500, then lighter, then heavier; above 500 itself and heavier, then
// lighter; below 400 itself and lighter, then heavier. `weight` itself where there are none
int cssMatch(const std::vector<int> &have, int weight) {
  if (have.empty() || std::find(have.begin(), have.end(), weight) != have.end()) return weight;
  // the lightest above `from` up to `upTo`, and the heaviest below `from`: -1 where there is none
  auto heavier = [&](int from, int upTo) { for (int w : have) if (w > from && w <= upTo) return w; return -1; };
  auto lighter = [&](int from) { int best = -1; for (int w : have) if (w < from) best = w; return best; };
  int w;
  if (weight >= 400 && weight <= 500) {
    w = heavier(weight, 500);
    if (w < 0) w = lighter(weight);
    if (w < 0) w = heavier(500, 1000);
  } else if (weight > 500) {
    w = heavier(weight, 1000);
    if (w < 0) w = lighter(weight);
  } else {
    w = lighter(weight);
    if (w < 0) w = heavier(weight, 1000);
  }
  return w > 0 ? w : weight;
}

// the weight of `family` (the system's where it is empty) a browser draws `weight` at, of its faces slanted or upright
// as asked where it has both (cssMatch). Qt takes the nearest, so a semibold 600 of a system face with no SemiBold
// (Noto Sans: Medium and Bold) was drawn Medium, lighter than the browser's Bold
int cssWeight(const QString &family, int weight, bool italic) {
  const QString key = family + QLatin1Char('|') + QString::number(weight) + (italic ? QStringLiteral("i") : QString());
  auto hit = weightsChosen.constFind(key);
  if (hit != weightsChosen.constEnd()) return *hit;
  // the family drawn: the system's for none, and an alias or a name not installed as Qt resolves it
  QFont asked;
  if (!family.isEmpty()) asked.setFamilies({family});
  const QString name = QFontInfo(asked).family();
  std::vector<int> all, slanted;
  for (const QString &style : QFontDatabase::styles(name)) {
    int w = QFontDatabase::weight(name, style);
    if (w <= 0) continue;
    all.push_back(w);
    if (QFontDatabase::italic(name, style) == italic) slanted.push_back(w);
  }
  std::vector<int> &have = slanted.empty() ? all : slanted;
  std::sort(have.begin(), have.end());
  have.erase(std::unique(have.begin(), have.end()), have.end());
  int chosen = cssMatch(have, weight);
  weightsChosen.insert(key, chosen);
  return chosen;
}

QFont fontFor(const QString &family, int weight, bool italic, double size, double letterSpacing, double fine = 1) {
  QFont f;
  if (!family.isEmpty()) f.setFamilies({family});
  // the face a browser chooses where the family has none of that weight (cssWeight)
  f.setWeight(QFont::Weight(std::clamp(cssWeight(family, std::clamp(weight, 100, 900), italic), 100, 900)));
  f.setItalic(italic);
  // pixels as points at the window's logical resolution, `fine` times over: Qt draws a size in points at the whole
  // pixels nearest it (fineOf)
  f.setPointSizeF(Z(size > 0 ? size : 14.0) * fine * 72.0 / (window ? window->logicalDpiY() : 96.0));
  f.setHintingPreference(QFont::PreferNoHinting);
  if (letterSpacing != 0) f.setLetterSpacing(QFont::AbsoluteSpacing, Z(letterSpacing) * fine);
  return f;
}
QFont fontOf(const Node &n, double fine = 1) { return fontFor(n.family, n.weight, n.italic, n.size, n.letterSpacing, fine); }

// how many times larger than it is drawn a node's words are laid out: 8, or 16 where that makes a size whole. Qt takes
// a size in points to the whole pixels nearest it (QFontDatabase rounds the pixel size it works out, and has no
// fractional one of its own), so a 10 px label with the app drawn 1.25 times larger was 13 px, not 12.5, 4 % wider and
// taller than the web's; and a face's letters at a small whole size are not as wide as its outlines say, Open Sans's at
// 11 px 0.7 % wider and at 20 px 0.6 %, where a browser lays them out by their outlines. Laid out eight times larger, the
// size is the one asked for to an eighth of a pixel and the widths the outlines' (to 0.01 px over 20 letters), and the
// words are drawn that much smaller
double fineOf(const Node &n) {
  auto whole = [&](double k) {
    auto at = [&](double size) { double v = Z(size > 0 ? size : 14.0) * k; return std::abs(v - std::round(v)) < 1e-6; };
    if (!at(n.size)) return false;
    for (const Run &r : n.runs) if (r.size > 0 && !at(r.size)) return false;
    return true;
  };
  return whole(8) ? 8.0 : 16.0;
}

bool rightToLeft(const Node &n) {
  if (n.direction == "rtl") return true;
  if (n.direction == "auto") return n.text.isRightToLeft();
  return n.direction.isEmpty() && QGuiApplication::layoutDirection() == Qt::RightToLeft;
}

// The joiner `keepWhole` puts in words after a slash: the word joiner (U+2060) where the face they are laid out in has
// one; else, where it has that, the zero width no-break space (U+FEFF), which holds a line together as the word joiner
// does (both are WJ in Unicode's line breaking, and both are drawn as nothing) and which faces lacking the joiner often
// have (Open Sans, Roboto Mono). A character the face lacks is looked for in the fallback families the system has, one
// fontconfig match each, until one has it, for every face, size and weight it is laid out in; the word joiner in Roboto
// Mono (Markdown's code) went through all of them first and found it in none, some 200 matches a face, about 100 ms of
// a chat's first window. Chosen once a face (its family, weight and slant), afresh as faces are added.
QHash<QString, QChar> joinersChosen;
QChar joinerOf(const QString &family, int weight, bool italic) {
  const QString key = family + QChar('\t') + QString::number(weight) + (italic ? QChar('i') : QChar('n'));
  if (auto it = joinersChosen.constFind(key); it != joinersChosen.constEnd()) return *it;
  const QRawFont raw = QRawFont::fromFont(fontFor(family, weight, italic, 14.0, 0.0));
  const QChar joiner = raw.isValid() && !raw.supportsCharacter(QChar(0x2060)) && raw.supportsCharacter(QChar(0xFEFF))
    ? QChar(0xFEFF) : QChar(0x2060);
  joinersChosen.insert(key, joiner);
  return joiner;
}
// a node's own, and a run's (its own face's)
QChar joinerOf(const Node &n) { return joinerOf(n.family, n.weight, n.italic); }
QChar joinerOf(const Node &n, const Run &r) {
  return joinerOf(r.family.isEmpty() ? n.family : r.family, r.weight > 0 ? r.weight : n.weight, (r.flags & 1) || n.italic);
}

// words held together where JavaFX holds them and Unicode's line breaking would not: after a slash (a URL, a path)
// that is followed by more, a joiner (`joinerOf`, drawn as nothing) keeps the line from breaking there
QString keepWhole(const QString &s, QChar joiner) {
  if (!s.contains(QChar('/')) && !s.contains(QChar('\\'))) return s;
  QString out;
  out.reserve(s.size() + 8);
  for (qsizetype i = 0; i < s.size(); i++) {
    out += s[i];
    if ((s[i] == QChar('/') || s[i] == QChar('\\')) && i + 1 < s.size() && !s[i + 1].isSpace()) out += joiner;
  }
  return out;
}
QString keepWhole(const Node &n) { return keepWhole(n.text, joinerOf(n)); }
QString keepWhole(const Node &n, const Run &r) { return keepWhole(r.text, joinerOf(n, r)); }

// the runs' words as one paragraph, each run's look a format over its range (an inline picture held as a space as
// wide as the picture, drawn there by the text's paint)
void runFormats(const Node &n, QString &text, QList<QTextLayout::FormatRange> &formats, double fine) {
  text.clear();
  for (const Run &r : n.runs) {
    QTextLayout::FormatRange f;
    f.start = text.size();
    QString words = r.image.isEmpty() ? keepWhole(n, r) : QString(QChar(0x2002));
    text += words;
    f.length = words.size();
    QFont font = fontFor(r.family.isEmpty() ? n.family : r.family, r.weight > 0 ? r.weight : n.weight,
                         (r.flags & 1) || n.italic, r.size > 0 ? r.size : n.size, (r.flags & 8) ? r.letterSpacing : n.letterSpacing, fine);
    if (!r.image.isEmpty()) {
      double em = Z(r.size > 0 ? r.size : n.size > 0 ? n.size : 14.0) * 1.25 * fine;
      font.setLetterSpacing(QFont::AbsoluteSpacing, em - QFontMetricsF(font).horizontalAdvance(QChar(0x2002)));
    }
    QTextCharFormat &c = f.format;
    c.setFont(font);
    if (r.color.isValid()) c.setForeground(r.color);
    if (r.background.isValid()) c.setBackground(r.background);
    if ((r.flags & 2) || !r.href.isEmpty()) c.setFontUnderline(true);
    if (r.flags & 4) c.setFontStrikeOut(true);
    if (!r.href.isEmpty()) {
      c.setAnchor(true);
      c.setAnchorHref(r.href);
    }
    formats.push_back(f);
  }
}

// where a browser puts the baseline of words in a line `lineHeight` tall (the app's pixels), as Chrome lays one out
// (font_metrics.cc; checked against it at 1, 1.25, 1.75 and 2 screen pixels to the pixel, sizes 9 to 12): in the screen's
// pixels, the face's ascent and descent each rounded to whole ones, a system face's descent rounded down taking a pixel
// from its ascent on a screen of more than one pixel to the pixel (where Chrome places its letters at fractions of one),
// and the line's leading split about them with the part above rounded down; at the app's own size, made larger by its
// zoom as the web's root is. Face.baseline is the same line unrounded, which Qt drew a pixel off where it fell between two
// (a count in a small pill below its middle at 2 to the pixel, where the browser had it on it)
double webBaseline(const Node &n, const QTextLine &line, double lineHeight, double fine) {
  double d = window ? window->devicePixelRatioF() : 1.0;
  double ascent = line.ascent() / fine / zoom * d, descent = line.descent() / fine / zoom * d;
  double a = std::round(ascent), below = std::round(descent);
  if (n.family.isEmpty() && d > 1 && below < descent && a >= 1) {
    a--;
    below++;
  }
  return Z((a + std::floor((lineHeight * d - a - below) / 2)) / d);
}

// the words laid out at `width` (on their own lines where it is 0 or less), `fine` times larger than they are drawn
// (fineOf): their size as drawn, each line placed in the layout's own units; `words` in place of their own where
// given (keepWhole's, as the layer cut them: cutOf)
uint64_t wordsLaidOut = 0;   // how many times words have been laid out (eui_text_report)
QSizeF layOut(const Node &n, QTextLayout &layout, double width, double fine, const QString *words = nullptr) {
  wordsLaidOut++;
  QString text = words ? *words : keepWhole(n);
  QList<QTextLayout::FormatRange> formats;
  if (!n.runs.empty()) runFormats(n, text, formats, fine);
  text.replace('\n', QChar::LineSeparator);
  layout.setText(text);
  layout.setFont(fontOf(n, fine));
  layout.setFormats(formats);
  QTextOption opt;
  opt.setWrapMode(width > 0 ? QTextOption::WrapAtWordBoundaryOrAnywhere : QTextOption::ManualWrap);
  opt.setTextDirection(rightToLeft(n) ? Qt::RightToLeft : Qt::LeftToRight);
  QFontMetricsF fm(layout.font());
  opt.setTabStopDistance(fm.horizontalAdvance(' ') * std::max(1, n.tabSize));
  layout.setTextOption(opt);
  double y = 0, widest = 0;
  layout.beginLayout();
  for (;;) {
    QTextLine line = layout.createLine();
    if (!line.isValid()) break;
    line.setLineWidth(width > 0 ? width * fine : 1e6);
    double natural = n.runs.empty() ? fm.ascent() + fm.descent() : line.ascent() + line.descent();
    double lh = n.lineHeight > 0 ? Z(n.lineHeight) * fine : natural;
    // the baseline where the program puts it in the line (the face's own, as every backend places a line: Face), rounded
    // as the browser rounds it (webBaseline); else the line's own height centred in it
    line.setPosition(QPointF(0, n.baseline > 0 ? y + webBaseline(n, line, n.lineHeight, fine) * fine - line.ascent() : y + (lh - natural) / 2));
    y += lh;
    widest = std::max(widest, line.naturalTextWidth());
  }
  layout.endLayout();
  return QSizeF(widest, y) / fine;
}

QSizeF measure(Node &n, double width) {
  if (width <= 0) {
    if (!n.whole) {
      QTextLayout l;
      n.whole = layOut(n, l, -1, fineOf(n));
    }
    return *n.whole;
  }
  if (n.wrappedAt != width) {
    QTextLayout l;
    n.wrapped = layOut(n, l, width, fineOf(n));
    n.wrappedAt = width;
  }
  return n.wrapped;
}

// ---- words the layer cuts itself (EUI_CUT) -------------------------------------------------------------------------
// A line of words held to a width with an ellipsis, or wrapped words held to a number of lines, was cut by the program:
// it wrote each try (half the letters, then half of what was left) and measured it, some ten layouts a line, the most
// of a first window's layouts (Voidcraft's: 5,600 for 660 views). The layer cuts them itself, as the web leaves its cut
// to CSS: Qt's own elision (QFontMetricsF::elidedText) at the width they are drawn at, once a change of the words, their
// face, the cut or that width; and it says whether it cut them (EUI_ELIDED) and the box they take (EUI_DRAWN_WIDTH,
// EUI_DRAWN_HEIGHT), so nothing of theirs is measured but the words whole. DESIGN.md: "Qt cuts words itself".

uint64_t textMeasured = 0, wordsCut = 0;   // eui_measure_text's calls, and the words the layer cut (eui_text_report)

// the width a node's words are cut at, the window's pixels: a line's, its limit, or its own width where narrower; the
// lines' where they wrap, as `wordsBox` lays them out (their own width, else their limit where they pass it, to the whole
// pixel at or past it, as `ensure` lays them out), -1 for the lines they were written with; 0 for no cut
double cutWidthOf(Node &n) {
  if (n.kind != EUI_TEXT || !n.runs.empty()) return 0;
  const double w = n.w > 0 ? Z(n.w) : 0;
  if (n.cutLines > 0) {
    if (!n.wrap) return -1;
    if (w > 0) return std::ceil(w);
    if (n.wrapLimit > 0) return std::ceil(std::min(measure(n, -1).width(), Z(n.wrapLimit)));
    return -1;
  }
  if (n.cutWidth > 0 && !n.wrap) return w > 0 ? std::min(w, Z(n.cutWidth)) : Z(n.cutWidth);
  return 0;
}

// the words cut as EUI_CUT asks, at the width they are drawn at now (cutWidthOf): once a change
void cutOf(Node &n) {
  const double at = cutWidthOf(n);
  if (at == n.cutAt) return;
  n.cutAt = at;
  n.cutSerial++;
  n.cutSizeAt = -2;
  n.elided = false;
  n.cutText.clear();
  if (at == 0) return;
  const double fine = fineOf(n);
  const QString whole = keepWhole(n);
  const QFontMetricsF fm(fontOf(n, fine));
  const QChar ellipsis(0x2026);
  QString cut;
  if (n.cutLines <= 0) {
    // a line, cut where it is wider than its room (measured whole, as the program measured it) to the most of its letters
    // that fit with the ellipsis: at its end, its start, or its middle
    if (measure(n, -1).width() <= at) return;
    const Qt::TextElideMode mode = n.cutSide == 1 ? Qt::ElideLeft : n.cutSide == 2 ? Qt::ElideMiddle : Qt::ElideRight;
    cut = fm.elidedText(whole, mode, at * fine);
    if (cut.isEmpty()) cut = QString(ellipsis);   // (room for none of them: the ellipsis alone, as the program left it)
  } else {
    // lines, laid out where they are drawn: past `cutLines` of them, the last kept ends in an ellipsis, the rest of its
    // words cut to fit it, then back to the last whole word where one ends past half of all that is kept (as the program
    // cut them)
    QTextLayout l;
    layOut(n, l, at, fine);
    if (l.lineCount() <= n.cutLines) return;
    const QString laid = l.text();   // (keepWhole's, a line break a line separator)
    const int start = l.lineAt(n.cutLines - 1).textStart();
    QString rest = laid.mid(start);
    if (const int br = int(rest.indexOf(QChar(QChar::LineSeparator))); br >= 0) rest.truncate(br);
    const double room = at > 0 ? at * fine : 1e9;
    int keep = int(rest.size());
    if (fm.horizontalAdvance(rest + ellipsis) > room) {
      // (two ellipses after it, so Qt cuts it whatever fits: what it keeps is of the line's own words, and its ellipsis)
      const QString e = fm.elidedText(rest + ellipsis + ellipsis, Qt::ElideRight, room);
      keep = std::min(keep, std::max(0, int(e.size()) - 1));
    }
    const int total = start + keep;
    const int space = int(laid.left(total).lastIndexOf(QChar(' ')));
    cut = laid.left(space > total / 2 ? space : total).trimmed() + ellipsis;
  }
  if (cut.isEmpty() || cut == whole) return;
  n.cutText = cut;
  n.elided = true;
  wordsCut++;
}

// the size of a node's words as they are drawn, at `width` as `measure` takes it: as the layer cut them, where it did
QSizeF drawn(Node &n, double width) {
  cutOf(n);
  if (!n.elided) return measure(n, width);
  if (n.cutSizeAt != width) {
    QTextLayout l;
    n.cutSize = layOut(n, l, width, fineOf(n), &n.cutText);
    n.cutSizeAt = width;
  }
  return n.cutSize;
}

// the box a node's words are drawn in, the window's pixels, before the room for a shadow: as wide as the program made
// it, else as its words (whole, or as the layer cut them), or the width they wrap at where they pass it; as tall as
// their lines there
QSizeF wordsBox(Node &n) {
  const double w = n.w > 0 ? Z(n.w) : n.w, h = n.h > 0 ? Z(n.h) : n.h;
  const double cw = w > 0 ? w : n.wrap && n.wrapLimit > 0 ? std::min(drawn(n, -1).width(), Z(n.wrapLimit)) : drawn(n, -1).width();
  const double ch = h > 0 ? h : n.wrap ? drawn(n, std::ceil(cw)).height() : drawn(n, -1).height();
  return QSizeF(cw, ch);
}

// the words a node draws, as they read: as the layer cut them (its joiners gone, a line separator a line break), else
// its own
QString drawnWords(Node &n) {
  cutOf(n);
  if (!n.elided) return n.text;
  QString s = n.cutText;
  s.remove(joinerOf(n));
  s.replace(QChar(QChar::LineSeparator), QChar('\n'));
  return s;
}

// ---- what a widget cannot be by itself: turned, scaled, blurred, darkened, tinted, faded, seen through ------------

// what an effect drew again since the last report (the idle audit's): its node's pixels drawn offscreen, logical
double effectPixels = 0;
double effectMs = 0;
// what the window repainted (its root's paints' regions), less the pictures taken of it (eui_screenshot)
double windowPixels = 0;
// what a window composed through the RHI sent the GPU of its pixels: Qt uploads the box round all a frame repainted, so
// two marks in far corners send nearly the whole window each step (the frame's region, `frameRegion`, while it paints)
double composedPixels = 0;
QRegion frameRegion;
// the pictures scaled to their size on the screen since the last report (EuiImage: once, until their size changes)
uint64_t picturesScaled = 0;
bool grabbing = false;
int effectDepth = 0;

// whether what a node draws can be kept as a picture while it stands still: it and all it holds boxes, words and
// pictures (an editor, a player or a web guest draws itself as it likes), and few of them
bool keepable(const Node &n, int &budget) {
  if (--budget < 0 || (n.kind != EUI_BOX && n.kind != EUI_TEXT && n.kind != EUI_IMAGE)) return false;
  for (uint64_t c : n.children)
    if (Node *k = node(c); k && !keepable(*k, budget)) return false;
  return true;
}
// the parts of a widget its painter is asked to draw (the dirty region the window repaints, in the widget's own
// coordinates, each to the whole pixels round it), each apart, two whose pixels meet (what is seen through them would be
// drawn there twice) as the box round both: all of it where the painter says nothing of one. Each apart however many
// there are and however far apart: as the box round them all, a dozen spinners about a window drew a backdrop and the
// panels over it again offscreen nearly whole at each step (Voidcraft, 2026-11-30)
std::vector<QRect> dirtyIn(QPainter *p, QWidget *w) {
  QPaintEngine *e = p->paintEngine();
  QRegion clip = e ? e->systemClip() : QRegion();
  bool invertible = false;
  QTransform back = p->deviceTransform().inverted(&invertible);
  if (clip.isEmpty() || !invertible) return {w->rect()};
  std::vector<QRect> parts;
  for (const QRect &r : clip)
    if (QRect part = back.mapRect(QRectF(r)).toAlignedRect() & w->rect(); !part.isEmpty()) parts.push_back(part);
  for (bool met = true; met;) {
    met = false;
    for (size_t i = 0; i < parts.size() && !met; i++)
      for (size_t j = i + 1; j < parts.size() && !met; j++)
        if (parts[i].intersects(parts[j])) {
          parts[i] |= parts[j];
          parts.erase(parts.begin() + j);
          met = true;
        }
  }
  return parts;
}

// whether it is, or holds, a picture drawn with its pixels as squares (EUI_IMAGE_SMOOTH)
bool unsmoothed(const Node &n) {
  if (n.kind == EUI_IMAGE) return !n.smooth;
  for (uint64_t c : n.children)
    if (Node *k = node(c); k && k->visible && unsmoothed(*k)) return true;
  return false;
}

// a node's pixels tinted, darkened, multiplied, faded at its edges and blurred, as it asks (an image drawn at `ratio`, its
// widget's corner `at` in it)
QPixmap treated(const Node &n, QPixmap px, QPointF at = QPointF()) {
  if (!(n.blur > 0 || n.darken > 0 || n.tint.isValid() || n.multiply.isValid() || n.fadeAcross)) return px;
  QImage img = px.toImage().convertToFormat(QImage::Format_ARGB32_Premultiplied);
  QPainter ip(&img);
  QRectF all(0, 0, img.width() / img.devicePixelRatio(), img.height() / img.devicePixelRatio());
  ip.setCompositionMode(QPainter::CompositionMode_SourceAtop);
  if (n.tint.isValid()) ip.fillRect(all, n.tint);
  if (n.darken > 0) ip.fillRect(all, QColor(0, 0, 0, int(std::clamp(n.darken, 0.0, 1.0) * 255)));
  if (n.multiply.isValid()) {   // every channel scaled (Platform.tint)
    ip.setCompositionMode(QPainter::CompositionMode_Multiply);
    ip.fillRect(all, n.multiply);
    ip.setCompositionMode(QPainter::CompositionMode_SourceAtop);
  }
  if (n.fadeAcross) {
    bool across = n.fadeAcross == 1;
    const QSizeF box = n.widget->size();
    double length = std::max(1.0, across ? box.width() : box.height());
    QLinearGradient g(at, at + QPointF(across ? length : 0, across ? 0 : length));
    g.setColorAt(0, Qt::transparent);
    g.setColorAt(std::clamp(Z(n.fadeStart) / length, 0.0, 1.0), Qt::black);
    g.setColorAt(std::clamp(1 - Z(n.fadeEnd) / length, 0.0, 1.0), Qt::black);
    g.setColorAt(1, Qt::transparent);
    ip.setCompositionMode(QPainter::CompositionMode_DestinationIn);
    ip.fillRect(all, g);
  }
  ip.end();
  if (n.blur > 0) blurImage(img, int(std::round(Z(n.blur) / 2 * img.devicePixelRatio())));
  return QPixmap::fromImage(img);
}

bool turnsOnItsOwn(const Node &n);   // (motion: its own section)

class EuiEffect : public QGraphicsEffect {
public:
  uint64_t id;
  // what it last drew of its node, treated (`treated`), kept while nothing changed (`looks`) and nothing in it moved
  // (`stale`, set by a motion's step inside it): a node turning on its own, a spinner's glyph or a ring's halves, is
  // turned as a picture each step rather than drawn again, and a still blurred backdrop is not blurred again
  QPixmap kept;
  uint64_t keptAt = 0;
  QSize keptSize;
  qreal keptRatio = 0;
  bool stale = true;
  explicit EuiEffect(uint64_t id) : id(id) {}
  QRectF boundingRectFor(const QRectF &r) const override {
    Node *n = node(id);
    if (!n) return r;
    QPointF k = scaleOf(*n);
    double grow = Z(n->blur) * 2;
    if (rotationOf(*n) != 0 || k.x() > 1 || k.y() > 1) {
      // turned about its own box's middle, and scaled: as far as the corner farthest from it reaches, past the edge
      // nearest it, and a pixel for the smoothed edge
      QPointF c = r.topLeft() + n->ownF.center();
      double reach = 0;
      for (QPointF corner : {r.topLeft(), r.topRight(), r.bottomLeft(), r.bottomRight()})
        reach = std::max(reach, std::hypot(corner.x() - c.x(), corner.y() - c.y()));
      reach *= std::max({1.0, k.x(), k.y()});
      double near = std::min({c.x() - r.left(), r.right() - c.x(), c.y() - r.top(), r.bottom() - c.y()});
      grow += std::max(0.0, std::ceil(reach - near) + 1);
    }
    return r.adjusted(-grow, -grow, grow, grow);
  }

protected:
  void draw(QPainter *p) override {
    Node *n = node(id);
    effectCount++;
    // its time, the outermost effect's alone (what it draws holds the others it draws)
    struct Timed {
      double from;
      Timed() : from(effectDepth++ ? -1 : nowMs()) {}
      ~Timed() { if (--effectDepth == 0) effectMs += nowMs() - from; }
    } timed;
    if (!n) return;
    const qreal ratio = p->device()->devicePixelRatio();
    int budget = 64;
    const bool keeps = (n->motion || n->blur > 0) && keepable(*n, budget);
    if (keeps && !stale && keptAt == looks && keptSize == n->widget->size() && keptRatio == ratio && !kept.isNull() &&
        onGrid(p, n->widget->rect(), ratio).at == keptOrigin) {
      show(p, *n, kept, QPointF(keptOrigin));
      return;
    }
    // drawn as it is, not turned, blurred or faded across: only the part the window repaints, so a spinner turning in a
    // rounded panel draws the panel again under the spinner alone, not all of it each step
    const bool whole = rotationOf(*n) != 0 || scaleOf(*n) != QPointF(1, 1) || n->blur > 0 || n->fadeAcross;
    if (!whole && !keeps) {
      std::vector<QRect> parts = dirtyIn(p, n->widget);
      if (parts.empty()) return;
      if (parts.size() > 1 || parts[0] != n->widget->rect()) {
        for (const QRect &part : parts) {
          Grid g = onGrid(p, part, ratio);
          effectPixels += double(part.width()) * part.height();
          show(p, *n, treated(*n, picture(*n, g, ratio), -QPointF(g.at)), QPointF(g.at));
        }
        return;
      }
    }
    Grid g = onGrid(p, n->widget->rect(), ratio);
    QPixmap px = picture(*n, g, ratio);
    if (px.isNull()) return;
    effectPixels += double(n->widget->width()) * n->widget->height();
    px = treated(*n, px, -QPointF(g.at));
    if (keeps) {
      kept = px;
      keptAt = looks;
      keptSize = n->widget->size();
      keptRatio = ratio;
      keptOrigin = g.at;
      stale = false;
    } else if (!kept.isNull()) kept = QPixmap();
    show(p, *n, px, QPointF(g.at));
  }

private:
  QPoint keptOrigin;   // where the kept picture is drawn (on the screen's pixels: onGrid)


  // where a picture of the widget's `part` (its own whole pixels) is drawn: from a whole pixel of the widget's at or
  // before the part's corner that is on a whole pixel of the screen's too (`at`), as far as the part reaches (`device`,
  // the screen's pixels). Where the screen has more pixels than the window (QT_SCALE_FACTOR 1.25) a widget's pixel is
  // not on one of the screen's (a widget at 98 is at 122.5 of them), and a picture made from the part's own corner, as
  // Qt's sourcePixmap makes one, was drawn back between the screen's pixels: smoothed where it is turned (a spinner's
  // glyph softer and a pixel off what a whole repaint draws) and put on the nearest where it is not (a ring cut by a
  // disc a pixel clockwise). At 1.25 and 1.75 every fourth of the window's pixels is on one of the screen's
  struct Grid {
    QPoint at;
    QRect source;
    QSize device;
  };
  static Grid onGrid(QPainter *p, const QRect &part, qreal ratio) {
    const QTransform t = p->deviceTransform();
    QPoint at = part.topLeft();
    // the painter only scaled by the screen's pixels and moved, as a widget's and an effect's own are
    if (t.type() <= QTransform::TxScale && qFuzzyCompare(t.m11(), ratio) && qFuzzyCompare(t.m22(), ratio)) {
      auto onScreen = [&](double origin, int from) {
        for (int v = from; v > from - 16; v--)
          if (double d = origin + ratio * v; std::abs(d - std::round(d)) < 1e-3) return v;
        return from;
      };
      at = QPoint(onScreen(t.dx(), part.left()), onScreen(t.dy(), part.top()));
    }
    return {at, part, QSize(int(std::ceil((part.right() + 1 - at.x()) * ratio - 1e-3)),
                            int(std::ceil((part.bottom() + 1 - at.y()) * ratio - 1e-3)))};
  }
  // the widget's pixels drawn on those of the screen at `g`
  static QPixmap picture(const Node &n, const Grid &g, qreal ratio) {
    if (g.device.isEmpty()) return QPixmap();
    QPixmap px(g.device);
    px.setDevicePixelRatio(ratio);
    px.fill(Qt::transparent);
    n.widget->render(&px, g.source.topLeft() - g.at, QRegion(g.source), QWidget::DrawChildren);
    return px;
  }

  // its pixels (all of them, or the part at `at`) drawn faded, turned and scaled about its own box's middle, and cut to
  // its rounded corners or exact edges, as it asks
  void show(QPainter *p, const Node &n, const QPixmap &px, QPointF at) {
    const bool cut = n.clip && (n.radius > 0 || n.cutsExactly);
    const QRectF drawn(at, px.deviceIndependentSize());
    const bool masks = cut && !within(n, drawn) && n.w > 0 && n.h > 0 && n.w <= 256 && n.h <= 256;
    p->save();
    p->setOpacity(p->opacity() * opacityOf(n));
    QPointF k = scaleOf(n);
    if (rotationOf(n) != 0 || k != QPointF(1, 1)) {
      // about its own box's middle, as the web and JavaFX turn it: not its widget's, which stands on whole pixels and holds
      // what spills from it too
      QPointF c = n.ownF.center();
      // (what holds a picture's pixels as squares, made larger, keeps them so)
      p->setRenderHint(QPainter::SmoothPixmapTransform, rotationOf(n) != 0 || k.x() <= 1 || !unsmoothed(n));
      p->translate(c);
      p->rotate(rotationOf(n) * 180.0 / M_PI);
      p->scale(k.x(), k.y());
      p->translate(-c);
    }
    if (masks) p->drawImage(at, cutOut(n, px, at));
    else {
      if (cut && !within(n, drawn)) {   // what it holds cut to its rounded corners, or its exact edges, smoothly
        QPainterPath round;
        round.addRoundedRect(n.ownF, Z(n.radius), Z(n.radius));
        p->setRenderHint(QPainter::Antialiasing);
        p->setClipPath(round, Qt::IntersectClip);
      }
      p->drawPixmap(at, px);
    }
    holes(p, n, drawn);
    p->restore();
  }

  // the hole each web guest's view in it leaves (an embed's QWebEngineView, whose picture Qt composes under the window's
  // raster pixels through a transparent hole its widget punches as it is drawn), punched again where its picture was
  // drawn (`drawn`): drawn offscreen, a texture widget punches its hole in the effect's picture, or puts a grab of its
  // frame there, never in the window's store, so a guest in a rounded box that cuts it, or in one fading, showed the
  // box's ground, or its first frame at its first size (a view grown to its page's height stayed the ground below it:
  // Voidcraft's email thread). With the cut and the opacity it is drawn with, so its corners are cut and it fades with
  // the box.
  static void holes(QPainter *p, const Node &n, const QRectF &drawn) {
    if (guestViews <= 0) return;
    bool any = false;
    for (QWidget *w : n.widget->findChildren<QWidget *>()) {
      if (!w->property("euiEmbed").isValid() || !w->isVisibleTo(n.widget)) continue;
      const QRectF hole = QRectF(w->mapTo(n.widget, QPoint(0, 0)), QSizeF(w->size())) & drawn & QRectF(n.widget->rect());
      if (hole.isEmpty()) continue;
      if (!any) p->setCompositionMode(QPainter::CompositionMode_Source);
      any = true;
      p->fillRect(hole, Qt::transparent);
    }
  }

  // whether pixels drawn at `r` lie inside its box and clear of its rounded corners, where its cut takes nothing
  static bool within(const Node &n, const QRectF &r) {
    if (!n.ownF.contains(r)) return false;
    const double c = Z(n.radius);
    if (c <= 0) return true;
    const QRectF &o = n.ownF;
    for (QRectF corner : {QRectF(o.left(), o.top(), c, c), QRectF(o.right() - c, o.top(), c, c),
                          QRectF(o.left(), o.bottom() - c, c, c), QRectF(o.right() - c, o.bottom() - c, c, c)})
      if (corner.intersects(r)) return false;
    return true;
  }

  // a small node's pixels (all of them, or the part at `at`) cut to its rounded corners or exact edges by a mask of
  // its shape, kept: the same smoothed edge as a clip path, as a picture drawn straight. A clip path's spans past an
  // edge are many, and Qt's raster engine spreads so many over its thread pool, which a spinner on a disc woke at
  // every step
  QImage cutOut(const Node &n, const QPixmap &px, QPointF at) {
    const qreal ratio = px.devicePixelRatio();
    const QSize size = n.widget->size();
    if (mask.isNull() || maskSize != size || maskRatio != ratio || maskOwn != n.ownF || maskRadius != n.radius) {
      mask = QImage(size * ratio, QImage::Format_ARGB32_Premultiplied);
      mask.setDevicePixelRatio(ratio);
      mask.fill(Qt::transparent);
      QPainter mp(&mask);
      mp.setRenderHint(QPainter::Antialiasing);
      mp.setPen(Qt::NoPen);
      mp.setBrush(Qt::black);
      mp.drawRoundedRect(n.ownF, Z(n.radius), Z(n.radius));
      mp.end();
      maskSize = size;
      maskRatio = ratio;
      maskOwn = n.ownF;
      maskRadius = n.radius;
    }
    QImage img = px.toImage().convertToFormat(QImage::Format_ARGB32_Premultiplied);
    img.setDevicePixelRatio(ratio);
    QPainter ip(&img);
    ip.setCompositionMode(QPainter::CompositionMode_DestinationIn);
    ip.drawImage(-at, mask);
    ip.end();
    return img;
  }
  QImage mask;
  QSize maskSize;
  qreal maskRatio = 0;
  QRectF maskOwn;
  double maskRadius = -1;
};

// ---- the widgets -----------------------------------------------------------------------------------------------

void paintShadow(QPainter &p, Node &c, const QRectF &at) {
  const Shadow &s = c.shadow;
  int pad = int(std::ceil(Z(s.blur) * 2));
  QSize want(int(at.width()) + 2 * pad, int(at.height()) + 2 * pad);
  if (c.shadowImage.isNull() || c.shadowFor != want) {
    qreal dpr = p.device()->devicePixelRatioF();
    QImage img(want * dpr, QImage::Format_ARGB32_Premultiplied);
    img.setDevicePixelRatio(dpr);
    img.fill(Qt::transparent);
    QPainter ip(&img);
    ip.setRenderHint(QPainter::Antialiasing);
    ip.setPen(Qt::NoPen);
    ip.setBrush(s.color);
    ip.drawRoundedRect(QRectF(pad, pad, at.width(), at.height()), Z(c.radius), Z(c.radius));
    ip.end();
    blurImage(img, int(std::round(Z(s.blur) / 2 * dpr)));
    c.shadowImage = img;
    c.shadowFor = want;
  }
  p.drawImage(QPointF(at.x() - pad + Z(s.x), at.y() - pad + Z(s.y)), c.shadowImage);
}

bool lendsOpacity(const Node &n);   // (an effect or not: applyEffect's section)
// the opacity a node paints itself with: none of its own where an effect already applies it, and that of the box it is
// in where that box lends it its own (lendsOpacity)
double paintOpacity(const Node &n) {
  double o = n.widget->graphicsEffect() ? 1.0 : opacityOf(n);
  if (Node *p = node(n.parent); p && opacityOf(*p) < 1 && !p->widget->graphicsEffect() && lendsOpacity(*p)) o *= opacityOf(*p);
  return o;
}

class EuiBox : public QWidget {
public:
  using QWidget::QWidget;
  QSvgRenderer *drawing = nullptr;
  ~EuiBox() override { delete drawing; }

protected:
  void paintEvent(QPaintEvent *e) override {
    Node *n = node(idOf(this));
    if (!n) return;
    if (n->top && !grabbing) {   // a root draws under all of it: what the window repainted
      for (const QRect &r : e->region()) windowPixels += double(r.width()) * r.height();
      frameRegion += e->region();
    }
    QPainter p(this);
    p.setOpacity(paintOpacity(*n));
    p.setRenderHint(QPainter::Antialiasing);
    QRectF r = n->top ? QRectF(rect()) : n->ownF;
    if (n->gradient.kind || (n->background.isValid() && n->background.alpha() > 0)) {
      QBrush fill = n->gradient.kind ? brushOf(n->gradient, r) : QBrush(n->background);
      p.setPen(Qt::NoPen);
      p.setBrush(fill);
      if (n->radius > 0) p.drawRoundedRect(r, Z(n->radius), Z(n->radius));
      else p.fillRect(r, fill);
    }
    if (drawing && drawing->isValid()) {   // in the program's units over the box
      drawing->setViewBox(QRectF(0, 0, width() / zoom, height() / zoom));
      drawing->render(&p, r);
    }
    if (n->borderWidth > 0 && n->borderColor.isValid()) {
      double half = Z(n->borderWidth) / 2;
      p.setPen(QPen(n->borderColor, Z(n->borderWidth)));
      p.setBrush(Qt::NoBrush);
      p.drawRoundedRect(r.adjusted(half, half, -half, -half), std::max(0.0, Z(n->radius) - half), std::max(0.0, Z(n->radius) - half));
    }
    // its children's shadows and focus rings, over its own fill, figures and border and under the children themselves
    // (each a widget painted after this one), as a browser stacks a child's box-shadow and outline over its parent's box
    for (uint64_t cid : n->children) {
      Node *c = node(cid);
      if (!c || !shown(*c)) continue;
      QRectF at(QPointF(c->widget->pos()) + c->ownF.topLeft(), c->ownF.size());   // its own box, not what spills from it
      if (c->shadow.on) paintShadow(p, *c, at);
      if (c->ring.isValid()) {   // the focus ring, round the child's own shape, just outside it
        // as wide and as far out as the app's focus look says (`FocusLook`), else 2 wide and 1.5 out
        double w = c->ringWidth < 0 ? 2.0 : c->ringWidth, o = c->ringOffset < 0 ? 1.5 : c->ringOffset;
        p.setPen(QPen(c->ring, w));
        p.setBrush(Qt::NoBrush);
        double r = Z(c->ringRadius > 0 ? c->ringRadius : c->radius) + o;
        p.drawRoundedRect(at.adjusted(-o, -o, o, o), r, r);
      }
    }
    if (n->top) firstPaint(winAt(this));
  }
};

// a picture of `own` whole in the middle of `box`, as large as it goes (the web's `object-fit: contain`)
QRectF fittedIn(const QRectF &box, QSizeF own) {
  if (own.isEmpty()) return box;
  const QSizeF size = own.scaled(box.size(), Qt::KeepAspectRatio);
  return QRectF(box.center() - QPointF(size.width() / 2, size.height() / 2), size);
}

class EuiText : public QWidget {
public:
  using QWidget::QWidget;
  QTextLayout layout;
  double laidAt = -2, laidRatio = 0;   // (its baseline rounded to the screen's pixels: webBaseline)
  uint64_t laidCut = 0;   // the cut its words were laid out with (Node::cutSerial)
  double fine = 1;   // its layout's units to the widget's (fineOf): what the layout says is that many times larger
  bool stale = true;

  double inner(const Node &n) { return std::ceil(n.ownF.width()) - (n.textShadow.on ? Z(std::abs(n.textShadow.x) + 2 * n.textShadow.blur) : 0); }
  // where a line starts across the node, in the layout's units: aligned in its width, the alignment's ends swapped for
  // words read leftwards
  double lineShift(const Node &n, const QTextLine &line) {
    double room = inner(n) * fine - line.naturalTextWidth();
    int align = n.align;
    if (rightToLeft(n) && align != 1) align = 2 - align;
    return (align == 1 ? room / 2 : align == 2 ? room : 0) - line.x();
  }
  // its words laid out as they are drawn now, at its width: as the layer cut them, where it did (cutOf)
  void ensure() {
    Node *n = node(idOf(this));
    if (!n) return;
    double wrapAt = n->wrap ? inner(*n) : -1;
    double ratio = devicePixelRatioF();
    cutOf(*n);
    if (stale || laidAt != wrapAt || laidRatio != ratio || laidCut != n->cutSerial) {
      fine = fineOf(*n);
      layOut(*n, layout, wrapAt, fine, n->elided ? &n->cutText : nullptr);
      laidAt = wrapAt;
      laidRatio = ratio;
      laidCut = n->cutSerial;
      stale = false;
      wordPicturesStale(idOf(this));
    }
  }
  // each picture among its words: which run it is, and the square its space was laid as, in the layout's units
  template <typename F> void eachPicture(const Node &n, F f) {
    int at = 0;
    for (int k = 0; k < int(n.runs.size()); k++) {
      const Run &r = n.runs[k];
      if (!r.image.isEmpty()) {
        const double em = Z(r.size > 0 ? r.size : n.size > 0 ? n.size : 14.0) * 1.25 * fine;
        for (int i = 0; i < layout.lineCount(); i++) {
          QTextLine line = layout.lineAt(i);
          if (at < line.textStart() || at >= line.textStart() + line.textLength()) continue;
          f(k, QRectF(line.cursorToX(at) + lineShift(n, line), line.y() + (line.height() - em) / 2, em, em));
        }
      }
      at += r.image.isEmpty() ? int(keepWhole(n, r).size()) : 1;
    }
  }
  // the link under a point in the widget, "" where there is none
  QString linkAt(QPointF at) {
    Node *n = node(idOf(this));
    if (!n || n->runs.empty()) return QString();
    ensure();
    at = (at - n->ownF.topLeft()) * fine;
    for (int i = 0; i < layout.lineCount(); i++) {
      QTextLine line = layout.lineAt(i);
      if (at.y() < line.y() || at.y() > line.y() + line.height()) continue;
      int pos = line.xToCursor(at.x() - lineShift(*n, line), QTextLine::CursorOnCharacter);
      for (const auto &f : layout.formats())
        if (pos >= f.start && pos < f.start + f.length && f.format.isAnchor()) return f.format.anchorHref();
    }
    return QString();
  }
  // the run whose letters are under a point in the widget, -1 where there is none: only on a line's letters, so
  // nothing between two lines or beside the words, and a run wrapped over two lines on either
  int runAt(QPointF at) {
    Node *n = node(idOf(this));
    if (!n || n->runs.empty()) return -1;
    ensure();
    at = (at - n->ownF.topLeft()) * fine;
    for (int i = 0; i < layout.lineCount(); i++) {
      QTextLine line = layout.lineAt(i);
      if (at.y() < line.y() || at.y() >= line.y() + line.height()) continue;
      double x = at.x() - lineShift(*n, line);
      if (x < line.x() || x >= line.x() + line.naturalTextWidth()) return -1;
      int pos = line.xToCursor(x, QTextLine::CursorOnCharacter);
      // (counted as runFormats lays the runs out: a picture is one place)
      int start = 0;
      for (int k = 0; k < int(n->runs.size()); k++) {
        const Run &r = n->runs[k];
        int length = r.image.isEmpty() ? int(keepWhole(*n, r).size()) : 1;
        if (pos >= start && pos < start + length) return k;
        start += length;
      }
      return -1;
    }
    return -1;
  }

  // where the runs' words from character `from` up to `to` are laid (counted as the program gave them, a picture's words
  // too), a box for each stretch of a line, in the program's units from the node's own corner: x, y, width and height of
  // each in `out`, as many as `room` holds, and how many there are. A line of words of both directions has several
  int boxesOf(int from, int to, double *out, int room) {
    Node *n = node(idOf(this));
    if (!n || n->runs.empty() || to <= from) return 0;
    ensure();
    // the same places in the layout's words: a joiner put in after a slash is one more, a picture one alone (runFormats)
    int first = -1, last = -1, at = 0, place = 0;
    for (const Run &r : n->runs) {
      const int length = int(r.text.size()), laid = r.image.isEmpty() ? int(keepWhole(*n, r).size()) : 1;
      const int a = std::max(from - at, 0), b = std::min(to - at, length);
      if (b > a) {
        auto placeOf = [&](int i) {
          if (!r.image.isEmpty()) return place;
          int joined = 0;
          if (laid != length)
            for (int k = 0; k < i; k++)
              if ((r.text[k] == QChar('/') || r.text[k] == QChar('\\')) && k + 1 < length && !r.text[k + 1].isSpace()) joined++;
          return place + i + joined;
        };
        if (first < 0) first = placeOf(a);
        last = placeOf(b - 1) + 1;
      }
      at += length;
      place += laid;
    }
    if (first < 0) return 0;
    int found = 0;
    const double unit = 1 / fine / zoom;
    for (int i = 0; i < layout.lineCount(); i++) {
      QTextLine line = layout.lineAt(i);
      const int start = std::max(first, line.textStart()), end = std::min(last, line.textStart() + line.textLength());
      const double shift = lineShift(*n, line), low = line.x(), high = line.x() + line.naturalTextWidth();
      double l = 0, r = 0;
      bool open = false;
      auto close = [&]() {
        if (open && found < room) {
          out[found * 4] = (l + shift) * unit;
          out[found * 4 + 1] = line.y() * unit;
          out[found * 4 + 2] = (r - l) * unit;
          out[found * 4 + 3] = line.height() * unit;
        }
        if (open) found++;
        open = false;
      };
      for (int p = start; p < end; p++) {
        const double x = line.cursorToX(p, QTextLine::Leading), y = line.cursorToX(p, QTextLine::Trailing);
        // (the space a line broke at hangs past its words)
        const double a = std::clamp(std::min(x, y), low, high), b = std::clamp(std::max(x, y), low, high);
        if (b - a < 0.01) continue;
        if (open && (std::abs(a - r) < 0.5 || std::abs(b - l) < 0.5)) {
          l = std::min(l, a);
          r = std::max(r, b);
        } else {
          close();
          l = a;
          r = b;
          open = true;
        }
      }
      close();
    }
    return found;
  }

  // its words painted by `p`, at its widget's corner, with `opacity` (raster's paint, and the quick renderer's picture
  // of them: paintWordsNow); where `within` is given, the lines that reach it alone (a picture moving over them has what
  // is under it painted again at each frame)
  void paintWords(QPainter &p, double opacity, QRectF within = QRectF()) {
    Node *n = node(idOf(this));
    if (!n) return;
    const Shadow &s = n->textShadow;
    ensure();
    p.translate(n->ownF.topLeft());   // the fraction of a pixel its place has past its widget's
    if (!within.isEmpty()) within = QRectF((within.topLeft() - n->ownF.topLeft()) * fine, within.size() * fine);
    p.setOpacity(opacity);
    p.setRenderHint(QPainter::TextAntialiasing);
    p.setRenderHint(QPainter::Antialiasing);
    auto drawLines = [&](QPainter &q, QPointF at, const QBrush &brush) {
      q.setPen(QPen(brush, 1));
      for (int i = 0; i < layout.lineCount(); i++) {
        QTextLine line = layout.lineAt(i);
        // (a letter may reach past its line, by less than the line is tall)
        if (!within.isEmpty() && (line.y() - line.height() > within.bottom() || line.y() + 2 * line.height() < within.top()))
          continue;
        line.draw(&q, at + QPointF(lineShift(*n, line), 0));
      }
    };
    if (s.on) {
      qreal dpr = devicePixelRatioF();
      QImage img(size() * dpr, QImage::Format_ARGB32_Premultiplied);
      img.setDevicePixelRatio(dpr);
      img.fill(Qt::transparent);
      QPainter ip(&img);
      ip.scale(1 / fine, 1 / fine);
      const QRectF part = within;
      within = QRectF();   // (the whole shadow, blurred as one)
      drawLines(ip, QPointF(Z(s.x), Z(s.y)) * fine, s.color);
      within = part;
      ip.end();
      blurImage(img, int(std::round(Z(s.blur) / 2 * dpr)));
      p.drawImage(0, 0, img);
    }
    p.scale(1 / fine, 1 / fine);   // the layout's units: its words laid out larger than they are drawn (fineOf)
    if (n->outline.isValid() && n->outlineWidth > 0) {   // the edge laid outside the letters: stroked under the fill
      QPainterPath path;
      for (int i = 0; i < layout.lineCount(); i++) {
        QTextLine line = layout.lineAt(i);
        for (const QGlyphRun &g : line.glyphRuns()) {
          QRawFont raw = g.rawFont();
          auto ids = g.glyphIndexes();
          auto at = g.positions();
          for (int k = 0; k < ids.size(); k++)
            path.addPath(raw.pathForGlyph(ids[k]).translated(at[k] + QPointF(lineShift(*n, line), 0)));
        }
      }
      QPen pen(n->outline, Z(n->outlineWidth) * 2 * fine);
      pen.setJoinStyle(Qt::RoundJoin);
      p.strokePath(path, pen);
    }
    // the words selected with the pointer, lit behind their letters as a browser lights a selection
    if (n->litTo > n->litFrom) {
      QColor lit = QGuiApplication::palette().color(QPalette::Highlight);
      lit.setAlphaF(0.4f);
      for (int i = 0; i < layout.lineCount(); i++) {
        QTextLine line = layout.lineAt(i);
        int from = std::max(n->litFrom, line.textStart()), to = std::min(n->litTo, line.textStart() + line.textLength());
        if (to <= from) continue;
        double a = line.cursorToX(from), b = line.cursorToX(to), shift = lineShift(*n, line);
        p.fillRect(QRectF(std::min(a, b) + shift, line.y(), std::abs(b - a), line.height()), lit);
      }
    }
    QBrush fill(n->color);
    if (n->textGradient.kind) {
      fill = brushOf(n->textGradient, QRectF(rect()));
      fill.setTransform(QTransform::fromScale(fine, fine));
    }
    drawLines(p, QPointF(0, 0), fill);
    // inline pictures, where their spaces were laid: one that moves is a node of its own there
    eachPicture(*n, [&](int k, QRectF square) {
      const Run &r = n->runs[k];
      if (r.apart) return;
      QImage file;
      QImage *img = images.object(r.image);
      if (!img) { file = QImage(r.image); img = &file; }
      if (!img->isNull()) p.drawImage(fittedIn(square, img->size()), *img);
    });
  }

protected:
  void paintEvent(QPaintEvent *e) override {
    Node *n = node(idOf(this));
    if (!n) return;
    QPainter p(this);
    paintWords(p, paintOpacity(*n), e->rect() == rect() ? QRectF() : QRectF(e->rect()));
  }
};

class EuiImage : public QWidget {
public:
  using QWidget::QWidget;
  QPixmap scaled;

protected:
  void paintEvent(QPaintEvent *) override {
    Node *n = node(idOf(this));
    if (!n || (n->pixmap.isNull() && n->svg.isEmpty())) return;
    QSize want = (n->ownF.size() * devicePixelRatioF()).toSize();   // its own box, its fraction drawn too
    const QSize made = n->svg.isEmpty() ? pictureAt(want, n->pixmap.size(), n->smooth) : want;
    if (scaled.size() != made) {   // drawn at its size once: an SVG from its document, sharp; a raster smoothly scaled
      picturesScaled++;
      if (!n->svg.isEmpty()) {
        QImage img(want, QImage::Format_ARGB32_Premultiplied);
        img.fill(Qt::transparent);
        QPainter ip(&img);
        QSvgRenderer(n->svg).render(&ip, QRectF(QPointF(0, 0), QSizeF(want)));
        ip.end();
        scaled = QPixmap::fromImage(img);
      } else scaled = n->pixmap.scaled(made, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
      // (its own pixels are the picture's, not copied to say so)
      if (made == want) scaled.setDevicePixelRatio(devicePixelRatioF());
    }
    QPainter p(this);
    p.setOpacity(paintOpacity(*n));
    if (n->radius > 0) {
      p.setRenderHint(QPainter::Antialiasing);
      QPainterPath clip;
      clip.addRoundedRect(n->ownF, Z(n->radius), Z(n->radius));
      p.setClipPath(clip);
    }
    p.setRenderHint(QPainter::SmoothPixmapTransform, n->smooth);
    if (made == want) p.drawPixmap(n->ownF.topLeft(), scaled);
    else p.drawPixmap(n->ownF, scaled, QRectF(scaled.rect()));
  }
};

// the top-level window: closing is the program's to hear, and each paint closes the frame its tick began
// `w`'s first paint said, once, on a turn of its own
void firstPaint(Win *w) {
  if (!w || w->painted || !node(w->root)) return;
  w->painted = true;
  const uint64_t r = w->root;
  QTimer::singleShot(0, [r] { if (winOf(r)) emitEvent(r, EUI_FIRST_PAINT, nowMs(), 0); });
}

// `w` let go: out of the list, its content's node no longer a root (in limbo, where the program frees it), its top level
// deleted
void letGo(Win *w) {
  auto at = std::find(wins.begin(), wins.end(), w);
  if (at == wins.end()) return;
  wins.erase(at);
  if (Node *n = node(w->root)) {
    n->top = false;
    n->widget->setParent(limbo);
  }
  w->top->deleteLater();
  View *v = w->view;   // (the quick renderer's window and items)
  Surface *s = w->surface;
  delete w;
  refirst();
  delete v;
  delete s;
}

// `w` closed for good, the program told: the last window open ends the app, unless something keeps it going (a tray
// icon: eui_keep_running); any other is let go once the loop comes round, the program having let its content go
void closed(Win *w) {
  w->closed = true;
  refirst();
  bool open = false;
  for (Win *x : wins)
    if (!x->closed) open = true;
  if (!open && !keepRunning) QApplication::quit();
  else QTimer::singleShot(0, [w] { letGo(w); });
}

class EuiWindow : public QWidget {
public:
  using QWidget::QWidget;

protected:
  bool event(QEvent *e) override {
    if (e->type() == QEvent::UpdateRequest) {
      const double began = nowMs();
      bool r = QWidget::event(e);
      paintMs += nowMs() - began;
      // composed through the RHI (a window with an embed): the box round what the frame repainted went to the GPU
      if (!frameRegion.isEmpty()) {
        if (windowHandle() && windowHandle()->surfaceType() != QSurface::RasterSurface) {
          const QRect all = frameRegion.boundingRect();
          composedPixels += double(all.width()) * all.height();
        }
        frameRegion = QRegion();
      }
      // the window's first paint, whatever it painted: the root may paint nothing of its own, covered whole by what it
      // holds (an embed's web view filling the window), and a walk waiting on the first paint waited for ever
      firstPaint(winAt(this));
      if (pendingFrame) {
        double end = nowMs();
        Frame f = *pendingFrame;
        f.paint = end - (f.start + f.update);
        f.end = end;
        if (recording) frames.push_back(f);
        pendingFrame.reset();
      }
      return r;
    }
    // each told with its window's root, the window it is (DESIGN.md: "Several windows in one runtime")
    const uint64_t r = ownRoot();
    if (e->type() == QEvent::WindowActivate || e->type() == QEvent::WindowDeactivate)
      emitEvent(r, EUI_WINDOW_FOCUS, e->type() == QEvent::WindowActivate ? 1 : 0, 0);
    // minimised or restored: shown or not (presenceOf, which hears its window's exposure too: Ticks)
    if (e->type() == QEvent::WindowStateChange || e->type() == QEvent::Hide) presenceOf(winAt(this));
    // maximised or restored, or on another screen: its place may have changed (EUI_PLACED)
    if (e->type() == QEvent::WindowStateChange || e->type() == QEvent::ScreenChangeInternal) emitEvent(r, EUI_PLACED, 0, 0);
    // shown, hidden or minimised: its motions run or rest, and as it is exposed or not (Ticks, on its window, which
    // a window shown before the loop runs has from its first showing)
    if (e->type() == QEvent::Show && windowHandle() && tickFilter()) windowHandle()->installEventFilter(tickFilter());
    if (e->type() == QEvent::WindowStateChange || e->type() == QEvent::Show || e->type() == QEvent::Hide) motionsLater();
    return QWidget::event(e);
  }
  // asked first (a 0): the program may hold it, to ask the person (Platform.leaveGuard); then closing for good (a 1)
  // The last window closed ends the app, unless something keeps it going (a tray icon: eui_keep_running); any other
  // is let go once the loop comes round, the others going on.
  void closeEvent(QCloseEvent *e) override {
    Win *w = winAt(this);
    const uint64_t r = w ? w->root : 0;
    if (!(w && w->leaving) && emitEvent(r, EUI_CLOSE, 0, 0)) {
      e->ignore();
      return;
    }
    if (w) w->closing = true;
    emitEvent(r, EUI_CLOSE, 1, 0);
    QWidget::closeEvent(e);
    if (w) closed(w);
  }
  void resizeEvent(QResizeEvent *) override {
    if (Node *n = node(ownRoot())) n->widget->setGeometry(0, 0, width(), height());
    emitEvent(ownRoot(), EUI_RESIZE, width(), height());
    emitEvent(ownRoot(), EUI_PLACED, 0, 0);
  }
  void moveEvent(QMoveEvent *) override { emitEvent(ownRoot(), EUI_PLACED, 0, 0); }

private:
  uint64_t ownRoot() const {
    Win *w = winAt(this);
    return w ? w->root : 0;
  }
};

// What glibc's malloc holds free handed back to the system (`malloc_trim`): the pictures a frame makes and lets go (a
// text's paint on black and on white, a decoded picture, a scaled one) leave its arenas holding free pages they keep, 12
// to 15 MB of a window drawn by either renderer (Voidcraft's agentwork window, DESIGN.md: "The quick renderer's
// memory"). Done while frames run at most every 10 s (half a millisecond each), and as the motions come to rest at
// most every second: no timer of its own, so a window left alone still wakes for nothing. Elsewhere, nothing.
void giveBack(bool resting) {
#if defined(__GLIBC__)
  static QElapsedTimer since;
  if (since.isValid() && since.elapsed() < (resting ? 1000 : 10000)) return;
  since.start();
  malloc_trim(0);
#else
  (void)resting;
#endif
}

// one tick of the frame clock: the program's frame, its work timed; the paint it causes closes the frame
void tick() {
  if (!frameAsked) return;
  giveBack(false);
  frameAsked = false;
  double start = nowMs();
  if (pendingFrame) {   // a tick that painted nothing
    if (recording) frames.push_back(*pendingFrame);
    pendingFrame.reset();
  }
  tickCount++;
  const uint64_t was = looks;
  emitEvent(0, EUI_FRAME, start, 0);
  const double end = nowMs();
  // closed by the paint it causes; one that changed nothing in the window causes none, and is not charged with the next
  // paint of what else moves (a spinner's step): a frame that changed only rows out of sight took a motion's paint for
  // its own
  if (looks != was) pendingFrame = Frame{start, end - start, 0, end};
  else if (recording) frames.push_back(Frame{start, end - start, 0, end});
}

// where the frame clock ticks on Wayland: the window's own update requests, paced by the compositor's frame callbacks
// how many times the window's native surface has been let go since it was first made (made again, or hidden): what a
// check reads across the first embed's view (eui_test_window)
int surfacesLost = 0;

class Ticks : public QObject {
public:
  bool eventFilter(QObject *o, QEvent *e) override {
    if (e->type() == QEvent::PlatformSurface &&
        static_cast<QPlatformSurfaceEvent *>(e)->surfaceEventType() == QPlatformSurfaceEvent::SurfaceAboutToBeDestroyed)
      surfacesLost++;
    if (e->type() == QEvent::Expose) {
      motionsLater();   // shown, covered or minimised: its motions run or rest
      for (Win *w : wins)   // and shown or not (presenceOf)
        if (w->top && !w->surface && w->top->windowHandle() == o) presenceOf(w);
    }
    if (e->type() != QEvent::UpdateRequest || !frameAsked) return false;
    // the frame's step, then the window painted as the request asks: it is the window's too (a web view's picture
    // changed: a call's video, an embed), and one taken for the tick alone left it unpainted while frames were asked
    // (on X11 an update request comes only for a paint, and a picture moving beside a motion was never put up)
    tick();
    return false;
  }
};
Ticks *ticks = nullptr;
QObject *tickFilter() { return ticks; }

// X11 has no frame callback for a raster window: a tick at the screen's refresh rate instead, each due a period after
// the last was due (not after it ran late), as a frame clock keeps time
// the window the frame clock is paced by: the first open that has painted, shown
Win *paced() {
  for (Win *w : wins)
    if (!w->closed && w->painted && w->top->isVisible()) return w;
  for (Win *w : wins)
    if (!w->closed && w->painted) return w;
  return nullptr;
}

void askTick() {
  if (!anyPainted()) {   // ticks come once a window is on screen
    deferredTick = true;
    QTimer::singleShot(4, [] { if (deferredTick) { deferredTick = false; askTick(); } });
    return;
  }
  static const bool wayland = QGuiApplication::platformName().startsWith("wayland");
  Win *by = paced();
  if (wayland) {
    if (by && by->surface) by->surface->requestFrame();   // (the quick renderer's window: its own update requests)
    else if (QWindow *wh = by ? by->top->windowHandle() : nullptr) wh->requestUpdate();
    return;
  }
  static double due = 0;
  QScreen *s = by && by->top->screen() ? by->top->screen() : QGuiApplication::primaryScreen();
  due = std::max(due + 1000.0 / std::max(s ? s->refreshRate() : 60.0, 1.0), nowMs());
  double wait = due - nowMs();
  preciseAfter(wait, [] { tick(); });
}

// ---- placing -----------------------------------------------------------------------------------------------------

QRect spilled(const Node &c);

// A node's widget sized and put where it goes in its parent. Words in no parent yet are not laid out to size them: they
// are placed as they are put in one (eui_insert), and a view of words is made and set up before that (its font's
// family, weight and size each set apart, the platform's defaults first: an icon's glyph laid out in the default face
// before its own was set, looked for in every fallback family), each set laying them out again in a face it then left.
void place(uint64_t id) {
  Node *n = node(id);
  if (!n || n->top) return;
  if (n->kind == EUI_TEXT && !n->parent) return;
  double w = n->w > 0 ? Z(n->w) : n->w, h = n->h > 0 ? Z(n->h) : n->h;
  if (n->kind == EUI_TEXT) {   // (its words as drawn: whole, or as the layer cut them)
    const QSizeF box = wordsBox(*n);
    w = box.width();
    h = box.height();
    if (n->textShadow.on) {   // room for the shadow beside and under the words
      w += Z(std::abs(n->textShadow.x) + 2 * n->textShadow.blur);
      h += Z(std::abs(n->textShadow.y) + 2 * n->textShadow.blur);
    }
  }
  // its place in the window, fractional: its widget on the whole pixel at or before it, the fraction drawn by the painter
  Node *p = node(n->parent);
  double pax = p && !p->top ? p->ax : 0, pay = p && !p->top ? p->ay : 0;
  double ax = pax + Z(n->x + n->moveX), ay = pay + Z(n->y + n->moveY);
  double fx = ax - std::floor(ax), fy = ay - std::floor(ay);
  n->own = QRect(int(std::floor(ax) - std::floor(pax)), int(std::floor(ay) - std::floor(pay)),
                 int(std::ceil(std::max(w, 0.0) + fx)), int(std::ceil(std::max(h, 0.0) + fy)));
  bool shifted = ax != n->ax || ay != n->ay;
  n->ax = ax;
  n->ay = ay;
  // what of its children spills out of a box that does not clip, its widget grown to hold: JavaFX draws a child past its
  // box, and a QWidget would cut it there (a slider's value over its thumb)
  QRect all(0, 0, n->own.width(), n->own.height());
  if (n->kind == EUI_BOX && !n->clip)
    for (uint64_t cid : n->children)
      if (Node *c = node(cid); c && shown(*c)) all |= spilled(*c);
  int sx = -std::min(0, all.left()), sy = -std::min(0, all.top());
  QSize size(std::max(all.right() + 1, n->own.width()) + sx, std::max(all.bottom() + 1, n->own.height()) + sy);
  QRect g(n->own.topLeft() - QPoint(sx, sy) + (p ? QPoint(p->sx, p->sy) : QPoint()), size);
  bool moved = sx != n->sx || sy != n->sy;
  n->sx = sx;
  n->sy = sy;
  QRectF ownF(sx + fx, sy + fy, std::max(w, 0.0), std::max(h, 0.0));
  if (ownF != n->ownF) {
    n->ownF = ownF;
    n->widget->update();
    wordPicturesStale(id);   // (its lines may be aligned in another width)
  }
  if (n->widget->geometry() != g) {
    n->widget->setGeometry(g);
    motionsLater();
    if (p && (n->shadow.on || n->ring.isValid())) p->widget->update();
    // a parent that holds what spills out of it reaches again, where this reaches past its box or did
    if (p && !p->top && p->kind == EUI_BOX && !p->clip && (!QRect(0, 0, p->own.width(), p->own.height()).contains(spilled(*n)) || p->sx || p->sy || p->widget->size() != p->own.size()))
      place(n->parent);
  }
  // a rounded box that clips cuts what it holds only while something reaches past its corners (reachesCorners)
  relook(id);
  relook(n->parent);
  if (moved || shifted)   // its children's places follow from its own
    for (uint64_t cid : n->children) place(cid);
}

// where a node's widget reaches in its parent's box: its own box, and what spills out of it
QRect spilled(const Node &c) { return QRect(c.own.topLeft() - QPoint(c.sx, c.sy), c.widget->size()); }

// a node's colour changed: its words drawn again, a field's palette given it; nothing laid out again, nor measured
void recolor(uint64_t id) {
  Node *n = node(id);
  if (!n) return;
  if (n->kind == EUI_TEXT) {
    auto *t = static_cast<EuiText *>(n->widget);
    t->stale = true;
    t->update();
  } else if (isEditor(n->kind)) {
    QPalette pal = n->widget->palette();
    pal.setColor(QPalette::Text, n->color);
    QColor ph = n->color;
    ph.setAlphaF(ph.alphaF() * 0.55f);
    pal.setColor(QPalette::PlaceholderText, ph);
    n->widget->setPalette(pal);
  }
}

void restyle(uint64_t id) {
  Node *n = node(id);
  if (!n) return;
  n->whole.reset();
  n->wrappedAt = -1;
  n->cutAt = -2;   // (cut again as it is next drawn or read: cutOf)
  if (n->kind == EUI_TEXT) {
    auto *t = static_cast<EuiText *>(n->widget);
    t->stale = true;
    t->update();
    place(id);
    wordsTouched(id);
    wordPicturesStale(id);
  } else if (isEditor(n->kind)) {
    n->widget->setFont(fontOf(*n));
    QPalette pal = n->widget->palette();
    pal.setColor(QPalette::Text, n->color);
    QColor ph = n->color;
    ph.setAlphaF(ph.alphaF() * 0.55f);
    pal.setColor(QPalette::PlaceholderText, ph);
    n->widget->setPalette(pal);
    n->widget->setLayoutDirection(rightToLeft(*n) ? Qt::RightToLeft : Qt::LeftToRight);
    if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget))
      a->setTabStopDistance(QFontMetricsF(fontOf(*n)).horizontalAdvance(' ') * std::max(1, n->tabSize));
  }
}

bool inEmbed(QWidget *w);

// a page or an embed's guest about to be hidden with the keys: they go to its window's root, as a browser's go to the
// page where a focused frame is hidden. Left to it, Qt hands them to the next widget that takes any: another page
void takeKeysFrom(QWidget *hiding, uint64_t id) {
  QWidget *had = hiding->window()->focusWidget();
  // (under quick the keys are its embed's node's, as `euiGuest` says)
  const bool guest = had && (inEmbed(had) || had->property("euiGuest").isValid());
  if (!guest || (had != hiding && !hiding->isAncestorOf(had))) return;
  if (Win *w = winOf(id); w && node(w->root) && node(w->root)->widget != hiding)
    node(w->root)->widget->setFocus(Qt::OtherFocusReason);
}

void applyVisible(uint64_t id) {
  Node *n = node(id);
  if (!n || (!n->parent && !n->top)) return;
  if (n->widget->isHidden() == shown(*n)) motionsLater();   // (what moves in it runs or rests)
  if (!n->widget->isHidden() && !shown(*n)) takeKeysFrom(n->widget, id);
  n->widget->setVisible(shown(*n));
  if (Node *p = node(n->parent); p && !p->top && p->kind == EUI_BOX && !p->clip) place(n->parent);
  if (n->shadow.on || n->ring.isValid()) if (Node *p = node(n->parent)) p->widget->update();
}

void applyEffect(uint64_t id);

// a box that clips: from now on what it holds is cut at its exact edges (Node::cutsExactly)
void cutExactly(uint64_t id) {
  Node *n = node(id);
  if (!n || !n->clip || n->cutsExactly) return;
  n->cutsExactly = true;
  applyEffect(id);
}

// whether a node is small: a ring's half, a dial's hand, a glyph, not a page or a dialog
bool small(const Node &n) { return n.w > 0 && n.h > 0 && n.w <= 256 && n.h <= 256; }

// every box that clips inside `id`
void cutInside(uint64_t id) {
  if (Node *n = node(id))
    for (uint64_t c : n->children) {
      cutExactly(c);
      cutInside(c);
    }
}

// a small node turned (a Ring's half turning into view): the boxes that clip it, the one it is in and those in
// it, cut at their exact edges, so that what they cut away shows no sliver past an edge a fraction of a pixel along
void cutAround(uint64_t id) {
  Node *n = node(id);
  if (!n || !small(*n)) return;
  cutExactly(n->parent);
  cutInside(id);
}

// Opacity is the painter's where the node draws alone (a leaf: no offscreen copy), or lends it to the one thing it holds
// (lendsOpacity); any other box with children, a rounded box that clips what reaches past its corners (reachesCorners),
// a field, or anything turned, scaled, blurred, darkened, tinted or faded is drawn through its EuiEffect, offscreen first. One whose motion turns or scales it keeps its effect the whole cycle,
// through the turn's zero too.
// whether what a box holds is drawn past its rounded corners, or past its own box where that is a fraction of a pixel
// inside its widget: a child's widget (all it draws, what spills from it with it) or what its effect draws round it, and
// its shadow and focus ring, which the box draws. A box that cuts what it holds to its corners cuts nothing where
// nothing does, and is drawn with no effect, straight onto the window, as any other: a rounded panel was drawn offscreen
// and then onto the window every time anything in it changed, all of it whenever the window was drawn whole, and again
// for each rounded box in it (Voidcraft's panels and its transcript's bubbles)
bool reachesCorners(const Node &n) {
  const QRectF &o = n.ownF;
  const double c = std::min({Z(n.radius), o.width() / 2, o.height() / 2});
  const QRectF bounds(n.widget->rect());
  // whether pixels at `r` are past its own box, or past one of its rounded corners: the point of `r` nearest that corner
  // outside the circle that rounds it, by more than the half pixel its smoothed edge takes
  auto past = [&](QRectF r) {
    r &= bounds;
    if (r.isEmpty()) return false;
    if (!o.contains(r)) return true;
    if (c <= 0) return false;
    const QPointF near[] = {r.topLeft(), r.topRight(), r.bottomLeft(), r.bottomRight()};
    const QPointF centre[] = {{o.left() + c, o.top() + c}, {o.right() - c, o.top() + c},
                              {o.left() + c, o.bottom() - c}, {o.right() - c, o.bottom() - c}};
    for (int i = 0; i < 4; i++) {
      const QPointF d = near[i] - centre[i];
      if ((i % 2 ? d.x() > 0 : d.x() < 0) && (i < 2 ? d.y() < 0 : d.y() > 0) && std::hypot(d.x(), d.y()) > c - 0.5)
        return true;
    }
    return false;
  };
  for (uint64_t id : n.children) {
    const Node *k = node(id);
    if (!k || !shown(*k)) continue;
    QRectF at(k->widget->rect());
    if (QGraphicsEffect *e = k->widget->graphicsEffect()) at = e->boundingRectFor(at);
    if (past(at.translated(k->widget->pos()))) return true;
    const QRectF own(QPointF(k->widget->pos()) + k->ownF.topLeft(), k->ownF.size());
    if (k->shadow.on) {
      const double pad = std::ceil(Z(k->shadow.blur) * 2);
      if (past(own.adjusted(-pad, -pad, pad, pad).translated(Z(k->shadow.x), Z(k->shadow.y)))) return true;
    }
    if (k->ring.isValid()) {
      const double w = (k->ringWidth < 0 ? 2.0 : k->ringWidth) + (k->ringOffset < 0 ? 1.5 : k->ringOffset);
      if (past(own.adjusted(-w, -w, w, w))) return true;
    }
  }
  return false;
}
// (words hold something where a picture among them moves: wordPicturesStale)
bool leafNode(const Node &n) {
  return n.kind == EUI_IMAGE || ((n.kind == EUI_TEXT || n.kind == EUI_BOX) && n.children.empty());
}
bool wantsEffect(const Node &n) {
  const double o = opacityOf(n);
  return n.blur > 0 || n.darken > 0 || n.tint.isValid() || n.multiply.isValid() || n.fadeAcross || rotationOf(n) != 0 ||
         scaleOf(n) != QPointF(1, 1) || turnsOnItsOwn(n) || (o > 0 && o < 1 && !leafNode(n) && !lendsOpacity(n)) ||
         (n.clip && !n.children.empty() && (n.cutsExactly || (n.radius > 0 && reachesCorners(n))));
}
// whether a box seen through can have what it holds drawn with its opacity, straight onto the window, rather than drawn
// offscreen and then faded: it draws nothing of its own and holds one thing that draws alone, so nothing of it is drawn
// over another part of it. A backdrop's picture faded over the window's ground (Voidcraft's, the whole window) was drawn
// offscreen and faded again under every change over it
bool lendsOpacity(const Node &n) {
  if (n.kind != EUI_BOX || n.children.size() != 1 || n.gradient.kind || (n.background.isValid() && n.background.alpha() > 0) ||
      (n.borderWidth > 0 && n.borderColor.isValid()) || static_cast<EuiBox *>(n.widget)->drawing)
    return false;
  const Node *c = node(n.children[0]);
  return c && leafNode(*c) && !c->shadow.on && !c->ring.isValid() && !wantsEffect(*c);
}
void applyEffect(uint64_t id) {
  Node *n = node(id);
  if (!n) return;
  if (rotationOf(*n) != 0 || scaleOf(*n) != QPointF(1, 1) || turnsOnItsOwn(*n)) {
    turned.insert(id);
    if (rotationOf(*n) != 0 || turnsOnItsOwn(*n)) cutAround(id);
  } else turned.remove(id);
  if (wantsEffect(*n)) {
    if (!n->widget->graphicsEffect()) n->widget->setGraphicsEffect(new EuiEffect(id));   // (the only effect a node has)
    else n->widget->graphicsEffect()->update();
  } else if (n->widget->graphicsEffect()) {
    n->widget->setGraphicsEffect(nullptr);
  }
  applyVisible(id);
  n->widget->update();
  relook(n->parent);   // what it is in may lend it its opacity now, or no longer can, or be reached past its corners
}
// a box seen through, or one rounded that cuts what it holds, drawn through its effect or not as what it draws and holds
// now has it (lendsOpacity, reachesCorners)
void relook(uint64_t id) {
  Node *n = node(id);
  if (n && n->kind == EUI_BOX && (opacityOf(*n) < 1 || (n->clip && n->radius > 0)) &&
      wantsEffect(*n) != (n->widget->graphicsEffect() != nullptr))
    applyEffect(id);
}

// ---- motion: tracks a node runs on its own, again and again (eui_motion), run only while it is seen --------------
//
// Every motion is stepped by one clock (`motionClock`), all on the same tick, so the steps of every spinner in the
// window are drawn in one paint. A step turns, scales or fades a node without drawing it again: its effect keeps its
// picture (EuiEffect::kept) and draws it turned, and the boxes it is in draw again only the part under it. A small node's
// motion that does not move it across (a busy glyph, a ring 48 points or less, turning, breathing or fading) is stepped
// 30 times a second; anything larger, or moving across, at 60, as Qt's own animations were. A 13 px glyph turning once
// a second moves under 1.5 px at its edge a step at 30, which reads as smooth as at 60, and costs half (Android steps
// every motion at about 30, CONSUMING.md). A busy ring round a 32 px avatar (BusyRing, 40 across) was 24 points past
// that and ran the clock at 60 for the whole window: in a window composed through the RHI (one with an embed) every
// frame is the whole window composed again, whatever it repainted, so its rate is what the window costs (Voidcraft,
// 2026-12-01).

QSet<uint64_t> moving;
bool motionStep = false;   // a motion's own step under way

struct Track {
  QString property;
  double ms = 1, delay = 0;
  std::vector<std::pair<double, QPointF>> keys;   // each key at its fraction of the cycle, in order
};

// a node's motion: its tracks, its clock (where its time began, less the time it rested) and its last step
class EuiMotion : public QObject {
public:
  uint64_t id = 0;
  std::vector<Track> tracks;
  double began = 0, restedAt = -1, stepped = -1e9;
  bool smallStep = false;   // stepped at the small rate
  bool running() const { return restedAt < 0; }
  bool turns() const {
    for (const Track &t : tracks) if (t.property == "rotation" || t.property == "scale") return true;
    return false;
  }
};
EuiMotion *motionOf(const Node &n) { return static_cast<EuiMotion *>(n.motion); }
bool turnsOnItsOwn(const Node &n) { return n.motion && motionOf(n)->turns(); }

// a track's value `t` ms into it, straight between its keys
QPointF valueAt(const Track &t, double ms) {
  double at = std::fmod(ms, t.ms) / t.ms;
  const auto &k = t.keys;
  if (at <= k.front().first) return k.front().second;
  for (size_t i = 1; i < k.size(); i++)
    if (at <= k[i].first) {
      double span = k[i].first - k[i - 1].first;
      double f = span > 0 ? (at - k[i - 1].first) / span : 1;
      return k[i - 1].second + (k[i].second - k[i - 1].second) * f;
    }
  return k.back().second;
}

// what every effect a node is in keeps is stale: what it holds moved
void staleAbove(const Node &n) {
  for (Node *a = node(n.parent); a; a = node(a->parent))
    if (auto *e = static_cast<EuiEffect *>(a->widget->graphicsEffect())) e->stale = true;   // (the only effect a node has)
}

// the step's change of look drawn: the node's effect turns its kept picture, and every effect it is in draws again
// (what it holds moved). Where the step changes what the node is drawn through (faded to nothing, or no longer seen
// through an effect) it is applied whole (applyEffect)
void lookStepped(uint64_t id) {
  Node *n = node(id);
  if (!n) return;
  staleAbove(*n);
  if (wantsEffect(*n) != (n->widget->graphicsEffect() != nullptr) || shown(*n) != !n->widget->isHidden()) applyEffect(id);
  else n->widget->update();
}

void stepMotion(EuiMotion &m, double now) {
  m.stepped = now;
  Node *n = node(m.id);
  if (!n) return;
  const double t = now - m.began;
  bool placedAgain = false, looked = false;
  motionStep = true;   // its own step moves it: no check of what is seen for that
  for (const Track &k : m.tracks) {
    if (t < k.delay || k.keys.empty()) continue;
    QPointF at = valueAt(k, t - k.delay);
    if (k.property == "position") {
      if (n->moveX != at.x() || n->moveY != at.y()) {
        n->moveX = at.x();
        n->moveY = at.y();
        placedAgain = true;
      }
    } else if (k.property == "rotation") {
      if (n->moveRotation != at.x()) { n->moveRotation = at.x(); looked = true; }
    } else if (k.property == "opacity") {
      if (n->moveOpacity != at.x()) { n->moveOpacity = at.x(); looked = true; }
    } else if (n->moveScale != at) {
      n->moveScale = at;
      looked = true;
    }
  }
  if (placedAgain) {
    place(m.id);
    staleAbove(*n);
  }
  if (looked) lookStepped(m.id);
  motionStep = false;
  if (View *v = view ? viewOf(m.id) : nullptr) v->moved(m.id);
}

// the one clock every motion steps by: at the small rate while only small motions run, at the full one otherwise, and
// stopped while none runs
QTimer *motionClock = nullptr;
constexpr double fullStep = 1000.0 / 60, smallStepMs = 1000.0 / 30;
uint64_t motionSteps = 0, motionTicks = 0;
void motionTick();
void paceMotions() {
  bool any = false, full = false;
  for (uint64_t id : moving)
    if (Node *n = node(id); n && n->motion && motionOf(*n)->running()) {
      any = true;
      if (!motionOf(*n)->smallStep) full = true;
    }
  if (!any) {
    if (motionClock) {
      if (motionClock->isActive()) giveBack(true);
      motionClock->stop();
    }
    return;
  }
  if (!motionClock) {
    motionClock = new QTimer(app);
    motionClock->setObjectName("motions");
    motionClock->setTimerType(Qt::PreciseTimer);
    QObject::connect(motionClock, &QTimer::timeout, [] { motionTick(); });
  }
  int interval = int(std::floor(full ? fullStep : smallStepMs));
  if (motionClock->interval() != interval || !motionClock->isActive()) motionClock->start(interval);
}
void motionTick() {
  motionTicks++;
  giveBack(false);
  const double now = nowMs();
  struct Timed { double from; ~Timed() { stepMs += nowMs() - from; } } timed{now};
  for (uint64_t id : QList<uint64_t>(moving.begin(), moving.end()))
    if (Node *n = node(id); n && n->motion) {
      EuiMotion &m = *motionOf(*n);
      // due a step: a period on from the last, less a little for the clock's own lateness
      if (m.running() && now - m.stepped >= (m.smallStep ? smallStepMs : fullStep) - 4) {
        stepMotion(m, now);
        motionSteps++;
      }
    }
}

// a motion rested, its time standing still, or run on from where it rested
void restMotion(EuiMotion &m, bool rest) {
  if (rest == !m.running()) return;
  const double now = nowMs();
  if (rest) m.restedAt = now;
  else {
    m.began += now - m.restedAt;
    m.restedAt = -1;
  }
}

// whether a motion's node is seen: shown, it and everything it is in, some of the place it stands in inside what the
// boxes that clip it show, and the window on the screen (not minimised, not hidden). Its place without what the motion
// moves it by, which may carry it out of view and back (a shimmer across a row)
bool ours(QWidget *w);
bool seenMoving(const Node &n) {
  if (View *v = view ? viewAt(n.widget->window()) : nullptr) return v->seen(n);   // (its items)
  QWidget *top = n.widget->window();
  if (!ours(top) || !n.widget->isVisible() || !top->windowHandle() || !top->windowHandle()->isExposed()) return false;
  Node *p = node(n.parent);
  if (!p) return !n.widget->visibleRegion().isEmpty();
  QRect rest = n.widget->geometry().translated(-int(std::lround(Z(n.moveX))), -int(std::lround(Z(n.moveY))));
  return p->widget->visibleRegion().intersects(rest);
}

// each motion running while its node is seen, and resting while not: a spinner taken off the screen, in a box hidden,
// scrolled out of view or cut off by a box that clips it, or in a window minimised, keeps no clock ticking. Its clock
// otherwise ran at the screen's rate with nothing drawn: a row's spinner scrolled away woke the loop sixty times a
// second for as long as the app was open
void refreshMotions() {
  for (uint64_t id : moving)
    if (Node *n = node(id); n && n->motion) {
      EuiMotion &m = *motionOf(*n);
      m.smallStep = n->ownF.width() > 0 && n->ownF.height() > 0 && n->ownF.width() <= Z(48) && n->ownF.height() <= Z(48) &&
                    std::none_of(m.tracks.begin(), m.tracks.end(), [](const Track &t) { return t.property == "position"; });
      restMotion(m, !seenMoving(*n));
    }
  paceMotions();
  if (filming()) refreshFilms();
}

// refreshMotions once the loop comes round, however many places changed meanwhile (a list scrolled moves every row)
bool motionsAsked = false;
void motionsLater() {
  if ((moving.isEmpty() && !filming()) || motionsAsked || motionStep) return;
  motionsAsked = true;
  QTimer::singleShot(0, app, [] {
    motionsAsked = false;
    refreshMotions();
  });
}

// the motion stopped, and what it moved given back to the node's own
void stopMotion(uint64_t id) {
  Node *n = node(id);
  if (!n || !n->motion) return;
  delete n->motion;
  n->motion = nullptr;
  moving.remove(id);
  n->moveX = n->moveY = 0;
  n->moveRotation.reset();
  n->moveOpacity.reset();
  n->moveScale.reset();
  place(id);
  applyEffect(id);
  paceMotions();
}

// "property seconds delay at:a:b at:a:b ..." a line a track (position, rotation, opacity, scale), each key at its
// fraction of the cycle, straight between keys; a track with a delay waits that long once, then repeats
void startMotion(uint64_t id, const QString &spec) {
  stopMotion(id);
  Node *n = node(id);
  if (!n || spec.trimmed().isEmpty()) return;
  auto *m = new EuiMotion;
  m->id = id;
  for (const QString &line : spec.split('\n', Qt::SkipEmptyParts)) {
    QStringList p = line.split(' ', Qt::SkipEmptyParts);
    if (p.size() < 4) continue;
    Track t;
    t.property = p[0];
    t.ms = std::max(1.0, std::round(std::max(0.001, p[1].toDouble()) * 1000));
    t.delay = std::round(p[2].toDouble() * 1000);
    for (int i = 3; i < p.size(); i++) {
      QStringList k = p[i].split(':');
      if (k.size() == 3) t.keys.push_back({std::clamp(k[0].toDouble(), 0.0, 1.0), QPointF(k[1].toDouble(), k[2].toDouble())});
    }
    std::stable_sort(t.keys.begin(), t.keys.end(), [](const auto &a, const auto &b) { return a.first < b.first; });
    if (!t.keys.empty()) m->tracks.push_back(t);
  }
  m->began = nowMs();
  n->motion = m;
  moving.insert(id);
  if (m->turns()) applyEffect(id);   // its effect from the start, kept the whole cycle
  stepMotion(*m, m->began);   // its first values at once, as it starts
  refreshMotions();
}

// ---- moving pictures: a picture of more than one frame (an animated GIF; a WebP, or any other Qt's plugins here
// read as one) played in its node (EUI_IMAGE_PLAYING) ---------------------------------------------------------------
//
// Each is read a frame ahead by the layer's decoding threads (after any picture waiting to be shown), scaled there to
// the pixels it is drawn at, so the drawing thread only puts it in its place: the node's own square under raster, its
// one texture under quick. Kept of it are the frame drawn, the next one, its encoded bytes (a file's are read from the
// file) and its reader's own canvas (GIF and WebP draw each frame over the one before). One clock wakes for the frame
// due soonest, and what is due with it is drawn in the same paint; it stands still while none plays. A picture plays
// only while it is seen, as a motion does (seenMoving). One at rest, told to stop, out of sight, or played through,
// keeps the frame it shows alone: its reader goes, and going on, it is read again as far as that frame.

// whether what is read from `from` has more than one frame to play
bool framesIn(QIODevice &from) {
  QImageReader r(&from);
  return r.supportsAnimation() && r.imageCount() > 1;
}
bool bytesMove(const QByteArray &bytes) {
  QBuffer from;
  from.setData(bytes);
  return from.open(QIODevice::ReadOnly) && framesIn(from);
}
bool fileMoves(const QString &path) {
  QFile from(path);
  return from.open(QIODevice::ReadOnly) && framesIn(from);
}

struct FilmFrame {
  QImage image;
  int at = 0;             // which frame it is
  double delay = 0;       // how long it is shown, ms
  bool wrapped = false;   // the first again, after the last
};

// what reads a film's frames, one after another: by one thread at a time (Film::reading)
class FilmReader {
public:
  std::atomic<bool> gone{false};   // its film let go of it: what it is reading is wanted no more
  // (`file` its path, or `bytes` where that is empty)
  FilmReader(const QString &file, const QByteArray &bytes) : file(file), bytes(bytes) {}

  // frame `want` at `size` pixels, `ratio` of them to one of the window's; past the last, the first again where the file
  // asks for another turn after the `turns` it has had; none where it is played through or cannot be read
  std::optional<FilmFrame> read(int want, int turns, QSize size, double ratio) {
    FilmFrame f;
    if ((!reader || want < next) && !open()) return std::nullopt;
    if (!to(want, size, f.image)) {
      // (one that has a frame alone after all has nothing to go round)
      if (gone || want < 2 || (loops >= 0 && turns >= loops)) return std::nullopt;
      want = 0;
      f.wrapped = true;
      if (!open() || !to(0, size, f.image)) return std::nullopt;
    }
    f.at = want;
    // (as browsers have it: a delay too short to have been meant is a tenth of a second)
    const int ms = reader->nextImageDelay();
    f.delay = ms < 20 ? 100 : ms;
    f.image = f.image.convertToFormat(f.image.hasAlphaChannel() ? QImage::Format_ARGB32_Premultiplied : QImage::Format_RGB32);
    f.image.setDevicePixelRatio(ratio);
    return f;
  }

private:
  const QString file;
  QByteArray bytes;
  std::unique_ptr<QIODevice> from;
  std::unique_ptr<QImageReader> reader;   // (let go before what it reads from)
  int next = 0;                           // the frame it reads next
  int loops = 0;                          // how many turns more than one the file asks for, below 0 for no end

  bool open() {
    reader.reset();
    if (!from) {
      if (file.isEmpty()) from = std::make_unique<QBuffer>(&bytes);
      else from = std::make_unique<QFile>(file);
      if (!from->open(QIODevice::ReadOnly)) {
        from.reset();
        return false;
      }
    }
    if (!from->seek(0)) return false;
    reader = std::make_unique<QImageReader>(from.get());
    loops = reader->loopCount();
    next = 0;
    return true;
  }
  // read on as far as frame `want`, that one alone scaled
  bool to(int want, QSize size, QImage &into) {
    for (; next <= want; next++) {
      if (gone) return false;
      reader->setScaledSize(next == want ? size : QSize());
      if (!reader->read(&into)) return false;
    }
    return true;
  }
};

// a node's moving picture
struct Film {
  uint64_t id = 0;
  QString name;
  bool file = false;
  QByteArray bytes;
  QSize natural;
  std::shared_ptr<FilmReader> reader;
  bool reading = false;   // a frame on its way from it
  bool running = false;
  bool ended = false;     // played through as often as it asks (or no more of it can be read): it stays as it is
  int at = 0, turns = 0;  // the frame drawn, and how many times it has gone round
  QSize size;             // the pixels that frame was scaled to; none while it is the first, whole, as a still picture's
  double delay = 0;
  std::optional<FilmFrame> next;
  double due = 0;         // when the next is drawn
};
QHash<uint64_t, std::shared_ptr<Film>> films;   // by their nodes
QTimer *filmClock = nullptr;
uint64_t filmFrames = 0;   // the frames drawn after another, in all (eui_image_moving)
bool filming() { return !films.isEmpty(); }

QThreadPool *decoders() {
  static QThreadPool *pool = nullptr;
  if (!pool) {
    pool = new QThreadPool;
    pool->setMaxThreadCount(2);
    pool->setExpiryTimeout(30000);
    onQuit([] {
      for (const auto &f : std::as_const(films))
        if (f->reader) f->reader->gone = true;
      pool->clear();
      pool->waitForDone();
      films.clear();
    });
  }
  return pool;
}

// the screen's pixels to each of the window's node `id` is in
double ratioAt(uint64_t id) {
  if (Win *w = winOf(id); w && w->surface) return w->surface->ratio();
  for (uint64_t at = id; Node *n = node(at); at = n->parent)
    if (Surface *s = n->popup ? popupSurfaces.value(at) : nullptr) return s->ratio();
  Node *n = node(id);
  return n ? n->widget->devicePixelRatioF() : 1.0;
}
// the pixels a moving picture's frames are made at: its own box's on the screen, as both renderers scale a picture to,
// or its own (pictureAt)
QSize drawnPixels(uint64_t id) {
  Node *n = node(id);
  if (!n) return QSize();
  const QSize want = (n->ownF.size() * ratioAt(id)).toSize();
  const auto f = films.value(id);
  return f && !f->natural.isEmpty() ? pictureAt(want, f->natural, n->smooth) : want;
}

// what the films hold, in kB: the frame each shows and the next, their readers' canvases, and the encoded bytes of
// those the cache no longer has; and the cache kept to what they leave of the pictures' budget (a quarter of it at least)
double filmsHold() {
  double bytes = 0;
  auto pixels = [](QSize s) { return s.isEmpty() ? 0.0 : 4.0 * s.width() * s.height(); };
  for (const auto &f : std::as_const(films)) {
    bytes += f->running ? 2 * pixels(drawnPixels(f->id)) : pixels(f->size);
    if (f->reader) bytes += pixels(f->natural);
    if (!images.contains(f->name)) bytes += double(f->bytes.size());
  }
  return bytes / 1024;
}
void roomForPictures() {
  images.setMaxCost(qsizetype(std::max(pictureBudget / 4, pictureBudget - filmsHold())));
}

void restFilm(Film &f) {
  if (f.reader) f.reader->gone = true;
  f.reader.reset();
  f.reading = f.running = false;
  f.next.reset();
}

void filmRead(uint64_t id, const std::shared_ptr<FilmReader> &reader, std::optional<FilmFrame> frame);

// frame `want` of a film asked of the decoding threads, at the size it is drawn at now
void readFilm(Film &f, int want) {
  const QSize size = drawnPixels(f.id);
  if (f.reading || size.isEmpty()) return;
  if (!f.reader) f.reader = std::make_shared<FilmReader>(f.file ? f.name : QString(), f.bytes);
  f.reading = true;
  decoders()->start([id = f.id, reader = f.reader, want, turns = f.turns, size, ratio = ratioAt(f.id)] {
    std::optional<FilmFrame> frame = reader->read(want, turns, size, ratio);
    QMetaObject::invokeMethod(app, [id, reader, frame] { filmRead(id, reader, frame); }, Qt::QueuedConnection);
  }, -1);   // (behind the pictures not shown yet)
}

// a frame put in its node, drawn as its picture is: its own square repainted, or its texture made anew
void showFrame(Film &f, FilmFrame &frame) {
  Node *n = node(f.id);
  if (!n) return;
  f.at = frame.at;
  if (frame.wrapped) f.turns++;
  f.size = frame.image.size();
  f.delay = frame.delay;
  // (as it was made: not looked through for a pixel seen through, nor converted)
  n->pixmap = QPixmap::fromImage(frame.image, Qt::NoOpaqueDetection);
  frame.image = QImage();
  static_cast<EuiImage *>(n->widget)->scaled = n->pixmap;
  if (auto *e = static_cast<EuiEffect *>(n->widget->graphicsEffect())) e->stale = true;
  staleAbove(*n);
  n->widget->update();
  viewTouched(f.id);
}

// the clock set for the frame due soonest, or stopped where none is waiting (one still being read sets it as it comes)
void filmTick();
void paceFilms() {
  double soonest = -1;
  for (const auto &f : std::as_const(films))
    if (f->running && f->next && (soonest < 0 || f->due < soonest)) soonest = f->due;
  if (soonest < 0) {
    if (filmClock) filmClock->stop();
    return;
  }
  if (!filmClock) {
    filmClock = new QTimer(app);
    filmClock->setObjectName("pictures");
    filmClock->setTimerType(Qt::PreciseTimer);
    filmClock->setSingleShot(true);
    QObject::connect(filmClock, &QTimer::timeout, [] { filmTick(); });
  }
  filmClock->start(int(std::ceil(std::max(0.0, soonest - nowMs()))));
}

// every frame due drawn, those due within a few ms with it, and the one after each asked for. One that came late is
// followed from when it was drawn: no frame is passed over, nor two hurried to make up for it
void filmTick() {
  giveBack(false);
  const double now = nowMs();
  for (const auto &f : std::as_const(films)) {
    if (!f->running || !f->next || f->due > now + 4) continue;
    Node *n = node(f->id);
    if (!n || !seenMoving(*n)) {   // (seen no longer, by something that moved no widget)
      restFilm(*f);
      continue;
    }
    FilmFrame frame = std::move(*f->next);
    f->next.reset();
    showFrame(*f, frame);
    filmFrames++;
    f->due = std::max(f->due + f->delay, now);
    readFilm(*f, f->at + 1);
  }
  paceFilms();
}

// a frame read: the one drawn already, read again at its size now as the film starts or its box changed, drawn at once;
// the next kept until it is due. None: the film is over, and stays as it is
void filmRead(uint64_t id, const std::shared_ptr<FilmReader> &reader, std::optional<FilmFrame> frame) {
  const std::shared_ptr<Film> f = films.value(id);
  if (!f || f->reader != reader) return;   // (let go of meanwhile)
  f->reading = false;
  if (!frame) {
    f->ended = true;
    restFilm(*f);
  } else if (f->running && (frame->wrapped || frame->at != f->at)) f->next = std::move(frame);
  else {
    showFrame(*f, *frame);
    if (f->running) {
      f->due = nowMs() + f->delay;
      readFilm(*f, f->at + 1);
    } else {
      restFilm(*f);
      if (f->size != drawnPixels(id)) readFilm(*f, f->at);   // (its box changed again meanwhile)
    }
  }
  paceFilms();
}

// each film played while its node is told to and seen, and resting while not; one resting in sight whose box changed has
// its frame read again at the new size
void refreshFilms() {
  bool rested = false;
  for (const auto &f : std::as_const(films)) {
    Node *n = node(f->id);
    if (!n) continue;
    const bool seen = seenMoving(*n);
    if (n->playing && !f->ended && seen) {
      f->running = true;
      if (!f->reading && !f->next) readFilm(*f, f->at);
      continue;
    }
    if (f->running) {
      restFilm(*f);
      rested = true;
    }
    if (seen && !f->size.isEmpty() && f->size != drawnPixels(f->id)) readFilm(*f, f->at);
  }
  if (rested) giveBack(true);
  roomForPictures();
  paceFilms();
}

// a node's picture has changed: the film of the one before let go of, and one made where this one moves (`moves`; its
// bytes, or a file's `name`), told where that changed (EUI_PICTURE_MOVES). The last thing done as a picture is given:
// what hears it may let the node go
void filmOf(uint64_t id, const QString &name, bool moves, const QByteArray &bytes) {
  Node *n = node(id);
  if (!n) return;
  if (const std::shared_ptr<Film> was = films.take(id)) {
    restFilm(*was);
    roomForPictures();
    paceFilms();
  }
  if (moves) {
    auto f = std::make_shared<Film>();
    f->id = id;
    f->name = name;
    f->file = bytes.isEmpty();
    f->bytes = bytes;
    f->natural = n->pixmap.size();
    films.insert(id, f);
    motionsLater();   // (played once it is known to be seen)
  }
  if (n->moves == moves) return;
  n->moves = moves;
  if (n->listens & (uint64_t(1) << EUI_PICTURE_MOVES)) emitEvent(id, EUI_PICTURE_MOVES, moves ? 1 : 0, 0);
}

// ---- moving pictures in words: a run's picture (a custom emoji) with more than one frame ---------------------------
//
// The words are painted once, the place of such a picture left empty, and the picture is a node of the layer's own over
// it, in the words' node: a moving picture as any other is (above), so a frame is its own square's and the paragraph is
// never laid out again for it, nor painted but, under raster, the line under that square. The nodes are made once the words are told to play
// (EUI_IMAGE_PLAYING; told from the start not to, the words paint the first frame as they do a still picture), put where
// the words were laid as the loop comes round after each layout, and kept for the same picture as the words are given
// again (an answer streaming in). A reader and the pointer go past them, to the words.
struct WordPicture {
  uint64_t shown = 0;
  QString name;
};
struct WordPictures {
  std::vector<WordPicture> made;
  bool stale = false;
};
QHash<uint64_t, WordPictures> wordPictures;   // by the words' nodes, each that has or had a picture in a run
bool wordPicturesAsked = false, wordPicturesSetting = false;

// the node that plays the picture `name`, or 0 where it does not move (`still`) or is not here yet
uint64_t wordPictureOf(const QString &name, bool &still) {
  const Picture *held = images.object(name);
  if (!held && !QFileInfo(name).isFile()) return 0;
  still = !(held ? held->moves : fileMoves(name));
  if (still) return 0;
  const uint64_t c = eui_node_new(EUI_IMAGE);
  eui_set_i32(c, EUI_READER_HIDDEN, 1);
  eui_set_i32(c, EUI_PASS, 1);
  eui_set_str(c, EUI_IMAGE_P, name.toUtf8().constData());
  if (Node *n = node(c); n && n->moves) return c;
  eui_node_free(c);
  still = true;
  return 0;
}

// the pictures that move among the words of `id` made, put where they are laid, and let go of where they are no more
void setWordPictures(uint64_t id) {
  Node *n = node(id);
  const auto found = wordPictures.constFind(id);
  if (!n || found == wordPictures.constEnd()) return;
  std::vector<WordPicture> were = found->made, now;
  bool any = false, repaint = false;
  std::vector<uint64_t> by(n->runs.size(), 0);
  for (size_t k = 0; k < n->runs.size(); k++) {
    Run &r = n->runs[k];
    if (r.image.isEmpty()) continue;
    any = true;
    const auto had = std::find_if(were.begin(), were.end(), [&](const WordPicture &w) { return w.name == r.image; });
    if (had != were.end()) {
      by[k] = had->shown;
      were.erase(had);
    } else if (n->playing && n->parent && !r.still) by[k] = wordPictureOf(r.image, r.still);
    if (r.apart != (by[k] != 0)) {
      r.apart = by[k] != 0;
      repaint = true;
    }
    if (by[k]) now.push_back({by[k], r.image});
  }
  for (const WordPicture &w : were) eui_node_free(w.shown);
  if (any) wordPictures[id].made = now;
  else wordPictures.remove(id);
  if (!now.empty()) {
    auto *t = static_cast<EuiText *>(n->widget);
    t->ensure();
    const double unit = 1 / t->fine / zoom;
    t->eachPicture(*n, [&](int k, QRectF square) {
      const uint64_t c = by[k];
      Node *shown = node(c);
      if (!shown) return;
      // (by the picture's own shape: what it draws is a frame already scaled)
      const auto film = films.value(c);
      const QRectF at = fittedIn(square, film ? film->natural : shown->pixmap.size());
      auto set = [&](double was, int prop, double v) { if (std::abs(was - v) > 1e-6) eui_set_f64(c, prop, v); };
      set(shown->x, EUI_X, at.x() * unit);
      set(shown->y, EUI_Y, at.y() * unit);
      set(shown->w, EUI_WIDTH, at.width() * unit);
      set(shown->h, EUI_HEIGHT, at.height() * unit);
      if (shown->parent != id) eui_append(id, c);
      if (shown->playing != n->playing) eui_set_i32(c, EUI_IMAGE_PLAYING, n->playing ? 1 : 0);
    });
  } else if (!were.empty()) applyEffect(id);   // (a leaf again)
  if (repaint) {
    n->widget->update();
    viewTouched(id);
  }
}

// the pictures of the words of `id` seen to once the loop comes round: nothing for words with none
void wordPicturesStale(uint64_t id) {
  if (wordPicturesSetting || wordPictures.isEmpty()) return;
  const auto i = wordPictures.find(id);
  if (i == wordPictures.end()) return;
  i->stale = true;
  if (wordPicturesAsked) return;
  wordPicturesAsked = true;
  QTimer::singleShot(0, app, [] {
    wordPicturesAsked = false;
    QList<uint64_t> stale;
    for (auto i = wordPictures.begin(); i != wordPictures.end(); ++i)
      if (i->stale) {
        i->stale = false;
        stale.append(i.key());
      }
    wordPicturesSetting = true;
    for (uint64_t id : stale) setWordPictures(id);
    wordPicturesSetting = false;
  });
}

// a picture that words may show has come: they are painted again with it, and it plays where it moves
void wordPictureCame(const QString &name) {
  for (uint64_t id : wordPictures.keys()) {
    Node *n = node(id);
    if (!n || std::none_of(n->runs.begin(), n->runs.end(), [&](const Run &r) { return r.image == name; })) continue;
    n->widget->update();
    viewTouched(id);
    wordPicturesStale(id);
  }
}

// the words' node let go of, the nodes of its pictures with it
void wordPicturesFreed(uint64_t id) {
  if (wordPictures.isEmpty()) return;
  for (const WordPicture &w : wordPictures.take(id).made) eui_node_free(w.shown);
}

// a switch: its own role from Qt 6.11; before it a check box, which says the same checked state (EUI_SEMANTIC_STATE)
#if QT_VERSION >= QT_VERSION_CHECK(6, 11, 0)
constexpr QAccessible::Role switchRole = QAccessible::Switch;
#else
constexpr QAccessible::Role switchRole = QAccessible::CheckBox;
#endif

QAccessible::Role roleOf(const QString &name) {
  static const QHash<QString, QAccessible::Role> roles = {
      {"button", QAccessible::Button}, {"heading", QAccessible::Heading}, {"link", QAccessible::Link},
      {"img", QAccessible::Graphic}, {"image", QAccessible::Graphic}, {"list", QAccessible::List},
      {"listitem", QAccessible::ListItem}, {"checkbox", QAccessible::CheckBox}, {"switch", switchRole},
      {"textbox", QAccessible::EditableText}, {"dialog", QAccessible::Dialog}, {"alertdialog", QAccessible::AlertMessage},
      {"group", QAccessible::Grouping}, {"progressbar", QAccessible::ProgressBar}, {"tab", QAccessible::PageTab},
      {"tablist", QAccessible::PageTabList}, {"tabpanel", QAccessible::Pane}, {"menu", QAccessible::PopupMenu},
      {"menubar", QAccessible::MenuBar}, {"menuitem", QAccessible::MenuItem}, {"grid", QAccessible::Table},
      {"table", QAccessible::Table}, {"row", QAccessible::Row}, {"cell", QAccessible::Cell},
      {"gridcell", QAccessible::Cell}, {"columnheader", QAccessible::ColumnHeader}, {"rowheader", QAccessible::RowHeader},
      {"slider", QAccessible::Slider}, {"radio", QAccessible::RadioButton}, {"radiogroup", QAccessible::Grouping},
      {"combobox", QAccessible::ComboBox}, {"option", QAccessible::ListItem}, {"listbox", QAccessible::List},
      {"tree", QAccessible::Tree}, {"treeitem", QAccessible::TreeItem}, {"toolbar", QAccessible::ToolBar},
      {"tooltip", QAccessible::ToolTip}, {"status", QAccessible::StatusBar}, {"alert", QAccessible::AlertMessage},
      {"separator", QAccessible::Separator}, {"spinbutton", QAccessible::SpinBox}, {"searchbox", QAccessible::EditableText},
      {"article", QAccessible::Section}, {"region", QAccessible::Section}, {"navigation", QAccessible::Section},
      {"main", QAccessible::Section}, {"log", QAccessible::Section}, {"note", QAccessible::Note},
      {"figure", QAccessible::Graphic}, {"paragraph", QAccessible::Paragraph}, {"form", QAccessible::Form}};
  return roles.value(name, QAccessible::NoRole);
}

// a node's state for AT-SPI (EUI_SEMANTIC_STATE): "checked=1 expanded=0 selected=1 disabled=1 busy=1 value=3 min=0 max=10"
QHash<uint64_t, QHash<QString, double>> semantics;

// the layer's own interfaces (a node's, a window's), as made: what `accessibleAfresh` keeps
QSet<const QAccessibleInterface *> ownAccessibles;

// how many nodes are passed over by a screen reader (EUI_READER_HIDDEN): with none, a node's children are its widget's
int hiddenCount = 0;
// whether `c` is a node's interface whose node a reader passes over, with all it holds
bool hiddenFromReader(const QAccessibleInterface *c) {
  if (!hiddenCount || !c || !c->object()) return false;
  Node *k = node(idOf(c->object()));
  return k && k->readerHidden;
}

// what shows each node's name and its description on the screen (EUI_LABELLED_BY, EUI_DESCRIBED_BY), by their ids
QHash<uint64_t, uint64_t> labelsOf, describersOf;

// the relations of a node's widget `o` (everyui_qt_atspi.h): what labels it and what describes it, and what it labels and
// describes, each by AT-SPI's relation type (1 label-for, 2 labelled-by, 17 description-for, 18 described-by)
QList<QPair<uint32_t, QObject *>> relationsOf(QObject *o) {
  QList<QPair<uint32_t, QObject *>> all;
  const uint64_t id = idOf(o);
  auto add = [&](uint32_t type, uint64_t other) {
    if (Node *n = node(other)) all.append({type, n->widget});
  };
  if (labelsOf.contains(id)) add(2, labelsOf.value(id));
  if (describersOf.contains(id)) add(18, describersOf.value(id));
  for (auto i = labelsOf.cbegin(); i != labelsOf.cend(); ++i)
    if (i.value() == id) add(1, i.key());
  for (auto i = describersOf.cbegin(); i != describersOf.cend(); ++i)
    if (i.value() == id) add(17, i.key());
  return all;
}
bool owned(QObject *o) { return node(idOf(o)) != nullptr; }

// a table's roles, and its cells', by ARIA's names
const QSet<QString> tableRoles = {"table", "grid", "treegrid"};
const QSet<QString> cellRoles = {"cell", "gridcell", "columnheader", "rowheader"};

// a table's rows, each its cells, as a browser finds an ARIA table's: the rows under it (not those of a table inside it),
// the cells under each row (not those of a row or a table inside it), and nothing not shown
std::vector<std::vector<Node *>> rowsOf(Node *table) {
  std::vector<std::vector<Node *>> rows;
  std::function<void(Node *, bool)> walk = [&](Node *n, bool inRow) {
    for (uint64_t c : n->children) {
      Node *k = node(c);
      if (!k || !k->visible || tableRoles.contains(k->role)) continue;
      if (k->role == "row") {
        if (inRow) continue;
        rows.emplace_back();
        walk(k, true);
      } else if (inRow && cellRoles.contains(k->role)) {
        rows.back().push_back(k);
      } else {
        walk(k, inRow);
      }
    }
  };
  walk(table, false);
  return rows;
}

// a node to AT-SPI: its role, name, description, state and value as the program gave them, else what its kind is; a
// table's rows and cells, where it is a table or a cell of one; and what EveryUI says beyond Qt's adaptor (EuiSpiNode)
class EuiAccessible : public QAccessibleWidget, public QAccessibleValueInterface, public QAccessibleTableInterface,
                      public QAccessibleTableCellInterface, public EuiSpiNode {
public:
  explicit EuiAccessible(QWidget *w) : QAccessibleWidget(w) { ownAccessibles.insert(this); }
  ~EuiAccessible() override { ownAccessibles.remove(this); }
  Node *self() const { return node(idOf(object())); }
  // where it is on the screen: its own box (not its widget's, which stands on whole pixels and is grown to hold what of
  // its children spills out of it); under the quick renderer its item's, through every transform it is under, in the
  // window on the screen (DESIGN.md: "Accessibility on Quick")
  QRect rect() const override { return exactRect().toAlignedRect(); }
  QRectF exactRect() const override {
    const uint64_t id = idOf(object());
    Node *k = node(id);
    if (!k) return QAccessibleWidget::rect();
    if (View *v = view ? viewOf(id) : nullptr)
      if (QWindow *q = v->onScreen()) {
        const QRectF r = v->extent(id);
        if (!r.isNull()) return r.translated(q->mapToGlobal(QPoint(0, 0)));
      }
    if (k->ownF.isEmpty()) return QAccessibleWidget::rect();
    // turned and scaled about its middle, and with every box it is in, as raster paints it (its widget never turns)
    auto boxOf = [](const Node &a) { return a.ownF.translated(a.widget->mapToGlobal(QPoint(0, 0))); };
    QTransform t;
    for (Node *a = k; a; a = node(a->parent)) {
      const double turn = rotationNow(*a);
      const QPointF s = scaleNow(*a);
      if (turn == 0 && s == QPointF(1, 1)) continue;
      const QPointF c = boxOf(*a).center();
      t = t * QTransform().translate(c.x(), c.y()).rotateRadians(turn).scale(s.x(), s.y()).translate(-c.x(), -c.y());
    }
    return t.mapRect(boxOf(*k));
  }
  QWindow *window() const override {
    View *v = view ? viewOf(idOf(object())) : nullptr;
    QWindow *q = v ? v->onScreen() : nullptr;
    return q ? q : QAccessibleWidget::window();
  }
  // an embed's guest under the quick renderer, an item of the window's where raster's is a widget of its node's: its
  // last child
  QAccessibleInterface *guest() const {
    const uint64_t id = idOf(object());
    View *v = view ? viewOf(id) : nullptr;
    QQuickItem *g = v ? v->guest(id) : nullptr;
    return g ? QAccessible::queryAccessibleInterface(g) : nullptr;
  }
  // its children: its widget's, but for a node a reader passes over (EUI_READER_HIDDEN, what a dialog covers), then its
  // guest's item
  QList<QAccessibleInterface *> shownChildren() const {
    QList<QAccessibleInterface *> all;
    const int n = QAccessibleWidget::childCount();
    for (int i = 0; i < n; i++)
      if (QAccessibleInterface *c = QAccessibleWidget::child(i); c && !hiddenFromReader(c)) all.append(c);
    if (QAccessibleInterface *g = guest()) all.append(g);
    return all;
  }
  int childCount() const override {
    if (hiddenCount) return int(shownChildren().size());
    return QAccessibleWidget::childCount() + (guest() ? 1 : 0);
  }
  QAccessibleInterface *child(int i) const override {
    if (hiddenCount) return shownChildren().value(i);
    return i == QAccessibleWidget::childCount() ? guest() : QAccessibleWidget::child(i);
  }
  int indexOfChild(const QAccessibleInterface *c) const override {
    if (hiddenCount) return int(shownChildren().indexOf(const_cast<QAccessibleInterface *>(c)));
    if (c && c == guest()) return QAccessibleWidget::childCount();
    return QAccessibleWidget::indexOfChild(c);
  }
  QHash<QString, double> said() const { return semantics.value(idOf(object())); }
  QAccessible::Role role() const override {
    Node *k = self();
    if (!k) return QAccessible::Client;
    QAccessible::Role r = roleOf(k->role);
    if (r != QAccessible::NoRole) return r;
    return k->kind == EUI_TEXT ? QAccessible::StaticText : k->kind == EUI_IMAGE ? QAccessible::Graphic : QAccessible::Pane;
  }
  QAccessible::State state() const override {
    QAccessible::State s = QAccessibleWidget::state();
    Node *k = self();
    if (!k) return s;
    auto v = said();
    if (v.contains("checked")) { s.checkable = true; s.checked = v["checked"] != 0; }
    if (v.contains("expanded")) { s.expandable = true; s.expanded = v["expanded"] != 0; s.collapsed = v["expanded"] == 0; }
    if (v.contains("selected")) { s.selectable = true; s.selected = v["selected"] != 0; }
    if (v.value("disabled") != 0) s.disabled = true;
    if (v.value("busy") != 0) s.busy = true;
    if (v.value("invalid") != 0) s.invalid = true;
    if (v.value("focused") != 0) { s.focusable = true; s.focused = true; }
    if (k->listens & (uint64_t(1) << EUI_CLICK)) s.focusable = true;
    // passed over, or in what is: not shown to a reader
    if (hiddenCount)
      for (Node *a = k; a; a = node(a->parent))
        if (a->readerHidden) {
          s.invisible = true;
          break;
        }
    return s;
  }
  QString text(QAccessible::Text t) const override {
    Node *k = self();
    if (!k) return QAccessibleWidget::text(t);
    if (t == QAccessible::Description) return k->description;
    if (t != QAccessible::Name) return QAccessibleWidget::text(t);
    if (!k->label.isEmpty()) return k->label;
    if (k->kind == EUI_TEXT) return wordsOf(*k);
    // a control named by what it says (a button, a link, a tab, an item): its words, as ARIA computes the name
    static const QSet<QString> fromContent = {"button", "link", "tab", "menuitem", "listitem", "row", "cell", "gridcell",
                                              "checkbox", "radio", "switch", "heading", "option", "treeitem", "columnheader"};
    return fromContent.contains(k->role) ? words(*k).trimmed() : QString();
  }
  static QString wordsOf(const Node &k) {
    if (k.runs.empty()) return k.text;
    QString all;
    for (const Run &r : k.runs) all += r.text;
    return all;
  }
  static QString words(const Node &k) {
    if (k.kind == EUI_TEXT) return wordsOf(k);
    QString all;
    for (uint64_t c : k.children)
      if (Node *child = node(c); child && child->visible) {
        QString w = words(*child);
        if (!w.isEmpty()) all += (all.isEmpty() ? "" : " ") + w;
      }
    return all;
  }
  QStringList actionNames() const override {
    Node *k = self();
    return k && (k->listens & (uint64_t(1) << EUI_CLICK)) ? QStringList{pressAction()} : QStringList{};
  }
  void doAction(const QString &action) override {
    uint64_t id = idOf(object());
    Node *k = node(id);
    if (!k || action != pressAction()) return;
    QPointF c = placed(k->widget, QPointF(k->widget->width() / 2.0, k->widget->height() / 2.0));
    QString t = "0 " + QString::number(++serial);
    emitEvent(id, EUI_CLICK, c.x(), c.y(), &t);
  }
  void *interface_cast(QAccessible::InterfaceType t) override {
    if (t == QAccessible::ValueInterface && said().contains("value")) return static_cast<QAccessibleValueInterface *>(this);
    if (t == QAccessible::TableInterface && isTable()) return static_cast<QAccessibleTableInterface *>(this);
    if (t == QAccessible::TableCellInterface && place().table) return static_cast<QAccessibleTableCellInterface *>(this);
    if (t == spiNodeType) return static_cast<EuiSpiNode *>(this);
    return QAccessibleWidget::interface_cast(t);
  }
  // what EveryUI says beyond Qt's adaptor: a heading's level
  QHash<QString, QString> spiAttributes() const override {
    Node *k = self();
    QHash<QString, QString> all;
    if (k && k->role == "heading" && k->headingLevel > 0) all.insert("level", QString::number(k->headingLevel));
    return all;
  }
  bool ownTable() const override { return isTable(); }

  // ---- a table (DESIGN.md: "Accessibility on Quick"): its rows and cells as a browser finds an ARIA table's, each
  // cell one row and one column; a row chosen (its `selected`) chooses its cells, and nothing is chosen from a reader
  bool isTable() const {
    Node *k = self();
    return k && tableRoles.contains(k->role);
  }
  std::vector<std::vector<Node *>> rows() const {
    Node *k = self();
    return k ? rowsOf(k) : std::vector<std::vector<Node *>>();
  }
  static QAccessibleInterface *of(Node *n) { return n ? QAccessible::queryAccessibleInterface(n->widget) : nullptr; }
  static bool chosen(Node *n) { return n && semantics.value(idOf(n->widget)).value("selected") != 0; }
  QAccessibleInterface *caption() const override { return nullptr; }
  QAccessibleInterface *summary() const override { return nullptr; }
  QAccessibleInterface *cellAt(int row, int column) const override {
    const auto all = rows();
    return row >= 0 && column >= 0 && size_t(row) < all.size() && size_t(column) < all[row].size()
               ? of(all[row][column]) : nullptr;
  }
  int rowCount() const override { return int(rows().size()); }
  int columnCount() const override {
    size_t most = 0;
    for (const auto &r : rows()) most = std::max(most, r.size());
    return int(most);
  }
  QList<int> selectedRows() const override {
    QList<int> all;
    const auto r = rows();
    for (size_t i = 0; i < r.size(); i++)
      if (!r[i].empty() && chosen(node(r[i].front()->parent))) all.append(int(i));
    return all;
  }
  int selectedRowCount() const override { return int(selectedRows().size()); }
  bool isRowSelected(int row) const override { return selectedRows().contains(row); }
  QList<QAccessibleInterface *> selectedCells() const override {
    QList<QAccessibleInterface *> all;
    const auto r = rows();
    for (int i : selectedRows())
      for (Node *c : r[i]) all.append(of(c));
    return all;
  }
  int selectedCellCount() const override { return int(selectedCells().size()); }
  QList<int> selectedColumns() const override { return {}; }
  int selectedColumnCount() const override { return 0; }
  bool isColumnSelected(int) const override { return false; }
  // (the header cell's words: a column's, a row's)
  QString columnDescription(int column) const override {
    for (const auto &r : rows())
      if (size_t(column) < r.size() && r[column]->role == "columnheader") return of(r[column])->text(QAccessible::Name);
    return QString();
  }
  QString rowDescription(int row) const override {
    const auto all = rows();
    if (row >= 0 && size_t(row) < all.size())
      for (Node *c : all[row])
        if (c->role == "rowheader") return of(c)->text(QAccessible::Name);
    return QString();
  }
  bool selectRow(int) override { return false; }
  bool selectColumn(int) override { return false; }
  bool unselectRow(int) override { return false; }
  bool unselectColumn(int) override { return false; }
  void modelChange(QAccessibleTableModelChangeEvent *) override {}

  // ---- a cell of a table: its row and column in the nearest table it is in, and that table's rows
  struct Place {
    Node *table = nullptr;
    int row = -1, column = -1;
    std::vector<std::vector<Node *>> rows;
  };
  Place place() const {
    Place p;
    Node *k = self();
    if (!k || !cellRoles.contains(k->role)) return p;
    Node *t = node(k->parent);
    while (t && !tableRoles.contains(t->role)) t = node(t->parent);
    if (!t) return p;
    p.rows = rowsOf(t);
    for (size_t r = 0; r < p.rows.size(); r++)
      for (size_t c = 0; c < p.rows[r].size(); c++)
        if (p.rows[r][c] == k) {
          p.table = t;
          p.row = int(r);
          p.column = int(c);
        }
    return p;
  }
  bool isSelected() const override {
    Node *k = self();
    return chosen(k) || (k && chosen(node(k->parent)));
  }
  // the header cells of its column (in other rows) and of its row (in other columns)
  QList<QAccessibleInterface *> columnHeaderCells() const override {
    QList<QAccessibleInterface *> all;
    const Place p = place();
    for (size_t r = 0; r < p.rows.size(); r++)
      if (int(r) != p.row && size_t(p.column) < p.rows[r].size() && p.rows[r][p.column]->role == "columnheader")
        all.append(of(p.rows[r][p.column]));
    return all;
  }
  QList<QAccessibleInterface *> rowHeaderCells() const override {
    QList<QAccessibleInterface *> all;
    const Place p = place();
    if (p.table)
      for (size_t c = 0; c < p.rows[p.row].size(); c++)
        if (int(c) != p.column && p.rows[p.row][c]->role == "rowheader") all.append(of(p.rows[p.row][c]));
    return all;
  }
  int columnIndex() const override { return place().column; }
  int rowIndex() const override { return place().row; }
  int columnExtent() const override { return 1; }
  int rowExtent() const override { return 1; }
  QAccessibleInterface *table() const override { return of(place().table); }
  QVariant currentValue() const override { return said().value("value"); }
  void setCurrentValue(const QVariant &) override {}
  QVariant maximumValue() const override { return said().value("max", 100); }
  QVariant minimumValue() const override { return said().value("min", 0); }
  QVariant minimumStepSize() const override { return 1; }
};

// what eui_announce says before Qt 6.8, which has no announcement: an alert of its own
QPointer<QWidget> announcer;   // (let go with the window it is in)

// ---- accessibility under the quick renderer (DESIGN.md: "Accessibility on Quick") ---------------------------------
// The window's model (raster's widgets, never on the screen) is what a screen reader reads under either renderer: the
// same tree, the same objects, the same events (a field's caret and text, the focus, a state changed, an announcement).
// What differs is where it is: each window of the model's says it is the window on the screen that draws it (its place,
// its size, whether it is shown), each node its item's box in that window, and the app's windows are the models alone,
// never the Quick windows beside them, which hold nothing of their own for a reader.

// the window on the screen drawing a top level of raster's (its model, under the quick renderer), null under raster
QWindow *onScreenOf(const QWidget *top) {
  View *v = view ? viewAt(top) : nullptr;
  return v ? v->onScreen() : nullptr;
}

// the model a window on the screen draws (the quick renderer's), null for any other window
QWidget *modelOf(const QWindow *q) {
  if (!view || !q) return nullptr;
  for (Win *w : wins)
    if (w->view && w->view->onScreen() == q) return w->top;
  for (auto i = popupViews.cbegin(); i != popupViews.cend(); ++i)
    if (i.value() && i.value()->onScreen() == q)
      if (Node *n = node(i.key())) return n->widget;
  return nullptr;
}

// a window of the app's (its model's top level under quick): where it is, and whether it is shown, as the window on the
// screen is
class EuiWindowAccessible : public QAccessibleWidget {
public:
  EuiWindowAccessible(QWidget *top, QAccessible::Role role) : QAccessibleWidget(top, role) {
    ownAccessibles.insert(this);
  }
  ~EuiWindowAccessible() override { ownAccessibles.remove(this); }
  QWindow *window() const override {
    QWindow *q = onScreenOf(widget());
    return q ? q : QAccessibleWidget::window();
  }
  QRect rect() const override {
    QWindow *q = onScreenOf(widget());
    return q ? QRect(q->mapToGlobal(QPoint(0, 0)), q->size()) : QAccessibleWidget::rect();
  }
  QAccessible::State state() const override {
    QAccessible::State s = QAccessibleWidget::state();
    if (QWindow *q = onScreenOf(widget())) {
      s.invisible = !q->isVisible();
      s.active = q->isActive();
    }
    return s;
  }
};

// the app: its windows shown, the quick renderer's models in place of the windows drawing them (shown as those are);
// never a window no one sees (Qt WebEngine's offscreen window under raster, which holds a second copy of a guest's page)
class EuiApplicationAccessible : public QAccessibleApplication {
public:
  QList<QObject *> windows() const {
    QList<QObject *> all;
    for (QWindow *w : QGuiApplication::topLevelWindows()) {
      if (w->type() == Qt::Popup || modelOf(w)) continue;
      QAccessibleInterface *r = w->accessibleRoot();
      if (!r || !r->object()) continue;
      QWindow *q = r->object()->isWidgetType() ? onScreenOf(static_cast<QWidget *>(r->object())) : nullptr;
      if ((q ? q : w)->isVisible()) all.append(r->object());
    }
    return all;
  }
  int childCount() const override { return int(windows().size()); }
  QAccessibleInterface *child(int i) const override {
    const QList<QObject *> all = windows();
    return i >= 0 && i < all.size() ? QAccessible::queryAccessibleInterface(all.at(i)) : nullptr;
  }
  int indexOfChild(const QAccessibleInterface *c) const override {
    return c ? int(windows().indexOf(c->object())) : -1;
  }
  QAccessibleInterface *focusChild() const override {
    QWindow *f = QGuiApplication::focusWindow();
    if (QWidget *m = modelOf(f)) return QAccessible::queryAccessibleInterface(m);
    return QAccessibleApplication::focusChild();
  }
};

// the item an embed's guest hangs in under the quick renderer, a child of the embed's node, in the place of its web view
// (a WebEngineView) as raster's web view is a child widget of the node's: the guest's page's document under it, as under
// raster, where Qt WebEngine Quick's view would be a level of its own with no place (DESIGN.md: "Accessibility on
// Quick"; the document's parent is told as this, everyui_qt_atspi.cpp)
class EuiGuestAccessible : public QAccessibleObject {
public:
  explicit EuiGuestAccessible(QQuickItem *host) : QAccessibleObject(host) {}
  QQuickItem *host() const { return static_cast<QQuickItem *>(object()); }
  QList<QAccessibleInterface *> kids() const {
    QList<QAccessibleInterface *> all;
    for (QQuickItem *c : host()->childItems())
      if (QAccessibleInterface *view = QAccessible::queryAccessibleInterface(c))
        for (int i = 0; i < view->childCount(); i++)
          if (QAccessibleInterface *k = view->child(i)) all.append(k);
    return all;
  }
  QAccessibleInterface *parent() const override {
    Node *n = node(object()->property("euiEmbedHost").toULongLong());
    return n ? QAccessible::queryAccessibleInterface(n->widget) : nullptr;
  }
  int childCount() const override { return int(kids().size()); }
  QAccessibleInterface *child(int i) const override {
    const QList<QAccessibleInterface *> all = kids();
    return i >= 0 && i < all.size() ? all.at(i) : nullptr;
  }
  int indexOfChild(const QAccessibleInterface *c) const override { return int(kids().indexOf(c)); }
  QAccessibleInterface *focusChild() const override {
    for (QAccessibleInterface *c : kids())
      if (QAccessibleInterface *f = c->focusChild()) return f;
    return nullptr;
  }
  QWindow *window() const override { return host()->window(); }
  QAccessibleInterface *childAt(int x, int y) const override {
    for (QAccessibleInterface *c : kids())
      if (c->rect().contains(x, y)) return c;
    return nullptr;
  }
  QRect rect() const override {
    QQuickItem *h = host();
    if (!h->window()) return QRect();
    return h->mapRectToScene(QRectF(0, 0, h->width(), h->height()))
        .translated(h->window()->mapToGlobal(QPoint(0, 0))).toAlignedRect();
  }
  QString text(QAccessible::Text) const override { return QString(); }
  QAccessible::Role role() const override { return QAccessible::Client; }
  QAccessible::State state() const override {
    QAccessible::State s;
    s.invisible = !host()->isVisible();
    return s;
  }
};

QAccessibleInterface *accessibleFactory(const QString &, QObject *o) {
  // (by what it is, not by a cast: Scala Native compiles the layer without RTTI)
  if (o && o == qApp) return new EuiApplicationAccessible;
  for (Win *w : wins)
    if (o == w->top) return new EuiWindowAccessible(w->top, QAccessible::Window);
  if (o && o == announcer) return new QAccessibleWidget(announcer, QAccessible::AlertMessage);
  if (o && !o->isWidgetType() && o->property("euiEmbedHost").isValid())
    return new EuiGuestAccessible(static_cast<QQuickItem *>(o));
  Node *n = node(idOf(o));
  if (n && (n->kind == EUI_BOX || n->kind == EUI_TEXT || n->kind == EUI_IMAGE))
    return new EuiAccessible(static_cast<QWidget *>(o));
  return nullptr;
}

// an object's interface made afresh where one was made before it was the layer's (a widget asked of by Qt as it was
// made, before its node or window was known: Qt's plain QAccessibleWidget, kept for good otherwise)
void accessibleAfresh(QObject *o) {
  if (!QAccessible::isActive()) return;
  QAccessibleInterface *i = QAccessible::queryAccessibleInterface(o);
  if (i && !ownAccessibles.contains(i)) QAccessible::deleteAccessibleInterface(QAccessible::uniqueId(i));
}

// ---- input: heard once, at the application, then walked up the nodes as a browser's events bubble --------------

// a key by the web's name; the keyboard's own Back and Forward as the browser's. Alt+Left is ArrowLeft with Alt held: that
// it is Back is the program's to say (everyui.app.History, which leaves it to a field or an embed that has the key)
QString webKey(QKeyEvent *e) {
  switch (e->key()) {
    case Qt::Key_Return: case Qt::Key_Enter: return "Enter";
    case Qt::Key_Up: return "ArrowUp";
    case Qt::Key_Down: return "ArrowDown";
    case Qt::Key_Left: return "ArrowLeft";
    case Qt::Key_Right: return "ArrowRight";
    case Qt::Key_Tab: case Qt::Key_Backtab: return "Tab";
    case Qt::Key_Backspace: return "Backspace";
    case Qt::Key_Space: return " ";
    case Qt::Key_PageUp: return "PageUp";
    case Qt::Key_PageDown: return "PageDown";
    case Qt::Key_Menu: return "ContextMenu";
    case Qt::Key_Escape: return "Escape";
    case Qt::Key_Home: return "Home";
    case Qt::Key_End: return "End";
    case Qt::Key_Delete: return "Delete";
    case Qt::Key_Insert: return "Insert";
    case Qt::Key_Shift: return "Shift";
    case Qt::Key_Control: return "Control";
    case Qt::Key_Alt: return "Alt";
    case Qt::Key_Meta: return "Meta";
    case Qt::Key_MediaPlay: return "MediaPlay";
    case Qt::Key_MediaPause: return "MediaPause";
    case Qt::Key_MediaTogglePlayPause: return "MediaPlayPause";
    case Qt::Key_Back: return "BrowserBack";
    case Qt::Key_Forward: return "BrowserForward";
    default: break;
  }
  if (e->key() >= Qt::Key_F1 && e->key() <= Qt::Key_F24) return "F" + QString::number(e->key() - Qt::Key_F1 + 1);
  // a letter with Control, Alt or Meta held is named by the letter, as the browser names it
  if ((e->modifiers() & (Qt::ControlModifier | Qt::AltModifier | Qt::MetaModifier)) && e->key() >= Qt::Key_A && e->key() <= Qt::Key_Z)
    return QString(QChar(((e->modifiers() & Qt::ShiftModifier) ? 'A' : 'a') + (e->key() - Qt::Key_A)));
  if (!e->text().isEmpty() && e->text()[0].isPrint()) return e->text();
  return QKeySequence(e->key()).toString();
}

// what Option makes of a letter or a digit on a Mac, told with the key (Host.optionOf): the key without it, its low 16
// bits the character it types, 0 for an accent waiting for the next key; 0 for any other key, and off a Mac, where Alt
// types nothing. A letter is Qt's name for the key, which is the person's layout's; a digit goes by its place, since a
// French one's key is "&"
double optionKey(QKeyEvent *e) {
#if defined(Q_OS_MACOS)
  const Qt::KeyboardModifiers m = e->modifiers();
  if (!(m & Qt::AltModifier) || (m & (Qt::ControlModifier | Qt::MetaModifier))) return 0;
  int plain = 0;
  switch (e->nativeVirtualKey()) {   // kVK_ANSI_1 to kVK_ANSI_0
    case 18: plain = '1'; break;
    case 19: plain = '2'; break;
    case 20: plain = '3'; break;
    case 21: plain = '4'; break;
    case 23: plain = '5'; break;
    case 22: plain = '6'; break;
    case 26: plain = '7'; break;
    case 28: plain = '8'; break;
    case 25: plain = '9'; break;
    case 29: plain = '0'; break;
    default:
      if (e->key() >= Qt::Key_A && e->key() <= Qt::Key_Z) plain = 'a' + (e->key() - Qt::Key_A);
  }
  if (!plain) return 0;
  const QString typed = e->text();
  return double(plain) * 65536.0 + (typed.isEmpty() ? 0.0 : double(typed[0].unicode()));
#else
  Q_UNUSED(e);
  return 0;
#endif
}

double modifierBits(Qt::KeyboardModifiers m, bool repeat) {
  int b = 0;
  if (m & Qt::ControlModifier) b |= 1;
  if (m & Qt::MetaModifier) b |= 2;
  if (m & Qt::AltModifier) b |= 4;
  if (m & Qt::ShiftModifier) b |= 8;
  if (repeat) b |= 16;
  return b;
}

// whether a widget is an editor, or the viewport of a box of lines
bool inEditor(QWidget *w) {
  if (!w) return false;
  if (qobject_cast<QLineEdit *>(w) || qobject_cast<QPlainTextEdit *>(w)) return true;
  return qobject_cast<QPlainTextEdit *>(w->parentWidget()) != nullptr;
}

// whether a widget is an embed's web view or in one (its picture's widget, which Qt WebEngine makes under it): the
// pointer and the wheel there are the guest's, as a page's in a browser
bool inEmbed(QWidget *w) {
  for (QWidget *p = w; p; p = p->parentWidget())
    if (p->property("euiEmbed").isValid()) return true;
  return false;
}

// whether a widget is in one of the app's windows: the main one, or a popup of its own (eui_popup)
bool ours(QWidget *w) {
  QWidget *top = w->window();
  if (isTop(top)) return true;
  Node *n = node(idOf(top));
  return n && n->popup;
}

// a point in `w` where the program places it: in the root's coordinates, or in a popup's own
QPointF placed(QWidget *w, QPointF p) {
  QWidget *top = w->window();
  Win *in = winAt(top);
  if (!in) return w->mapTo(top, p);
  Node *r = node(in->root);
  if (!r) return p;
  if (w == r->widget || r->widget->isAncestorOf(w)) return w->mapTo(r->widget, p);
  // (the window itself, or what is in it beside its root, a root on its way in or out: through the window they share.
  // Straight to the root Qt says "parent must be in parent hierarchy" and takes the window's own place in as well)
  const QPointF at = w == top ? p : w->mapTo(top, p);
  return top->isAncestorOf(r->widget) ? r->widget->mapFrom(top, at) : at;
}

std::vector<uint64_t> chainOf(QWidget *w) {
  std::vector<uint64_t> chain;
  for (; w && !isTop(w) && w != limbo; w = w->parentWidget())
    if (uint64_t id = idOf(w)) chain.push_back(id);
  return chain;
}

bool listens(uint64_t id, int event) {
  Node *n = node(id);
  return n && (n->listens & (uint64_t(1) << event));
}

// the widget under `global` were `w` not there (nor what it holds)
// the widget drawn at `p` in `parent`, through each turned or scaled node's transform (EuiEffect turns it about its
// own box's middle): the topmost child whose drawn shape holds it, then within that child; `parent` where none does
QWidget *drawnAt(QWidget *parent, QPointF p) {
  const QObjectList &kids = parent->children();
  for (qsizetype i = kids.size() - 1; i >= 0; i--) {
    auto *c = qobject_cast<QWidget *>(kids[i]);
    if (!c || !c->isVisible() || c->isWindow() || c->testAttribute(Qt::WA_TransparentForMouseEvents)) continue;
    QPointF q = p - QPointF(c->pos());
    if (Node *n = node(idOf(c)); n && turned.contains(idOf(c))) {
      QPointF mid = n->ownF.center();
      QPointF k = scaleOf(*n);
      QTransform t;
      t.translate(mid.x(), mid.y());
      t.rotate(rotationOf(*n) * 180.0 / M_PI);
      t.scale(k.x(), k.y());
      t.translate(-mid.x(), -mid.y());
      q = t.inverted().map(q);
    }
    if (QRectF(c->rect()).contains(q)) return drawnAt(c, q);
  }
  return parent;
}

// whether the pointer at `global` goes through `w` to what is under it: a box that passes it between its children
// (Gestures.passBetween), or a box's widget grown to hold what spills from it, where the pointer is past its own box
bool passes(QWidget *w, QPointF global) {
  if (w->property("euiBetween").toBool()) return true;
  Node *n = node(idOf(w));
  return n && n->kind == EUI_BOX && !n->top && !n->popup &&
         !QRect(QPoint(n->sx, n->sy), n->own.size()).contains(w->mapFromGlobal(global).toPoint());
}

QWidget *beneath(QWidget *w, QPointF global) {
  std::vector<QWidget *> through;
  QWidget *under = w;
  while (under && passes(under, global) && through.size() < 32) {   // (each it passes through, set aside a moment)
    under->setAttribute(Qt::WA_TransparentForMouseEvents, true);
    through.push_back(under);
    under = under->window()->childAt(under->window()->mapFromGlobal(global).toPoint());
  }
  for (QWidget *t : through) t->setAttribute(Qt::WA_TransparentForMouseEvents, false);
  return under == w ? nullptr : under;
}

// the desktop's scheme, "dark" or "light": Qt's own from 6.5; before it, as the application's palette is, words
// lighter than the window under them being dark
QString schemeName() {
#if QT_VERSION >= QT_VERSION_CHECK(6, 5, 0)
  return QGuiApplication::styleHints()->colorScheme() == Qt::ColorScheme::Dark ? "dark" : "light";
#else
  QPalette p = QGuiApplication::palette();
  return p.color(QPalette::WindowText).lightness() > p.color(QPalette::Window).lightness() ? "dark" : "light";
#endif
}

// the scheme told as it changes (EUI_SCHEME): by Qt's colorSchemeChanged from 6.5, before it by the application's
// palette changing (Input)
void tellScheme() {
  QString name = schemeName();
  emitEvent(0, EUI_SCHEME, 0, 0, &name);
}

// ---- words selected with the pointer (Component.selectable) ------------------------------------------------------
//
// As a browser selects a page's words: a drag from words that can be selected selects them, across lines and on into
// the next such words in the tree's order (a chat's messages: VirtualList puts its rows in the order they read as one
// is pressed); a double click selects a word and a third click the node's words, a drag after either going on by
// them; Shift with a click carries the selection on to it. Words can be selected where the nearest node over them (or
// they themselves) that says either is selectable (EUI_SELECTABLE) rather than one that hears a click (a button keeps
// its words its own), as CSS's user-select is inherited. A press elsewhere lets the selection go, but for one on what
// hears a click, which leaves it, as a browser's unselectable button does (the window's root, heard for a click
// anywhere, being no button, as a page's body is none); so do a link pressed, a finger's tap, a field taking the focus
// and words chosen in a field. The selection is lit behind the letters, and read by the program (EUI_WORDS_TEXT,
// EUI_WORDS_COPY), which copies it, unless the field with the focus has words of its own chosen (EUI_SELECTED).

struct Spot {
  uint64_t node = 0;
  int at = 0;   // a place among the node's words as they are laid out
};
struct Selecting {
  Spot anchor, focus;
  Spot from, to;              // the word, or the node's words, a double or third click chose: a drag from it keeps it
  int unit = 0;               // what a drag goes on by: 0 letters, 1 words, 2 nodes' words
  bool dragging = false;
  double doubled = -1e9;      // when the last double click was, and where, for a third
  QPointF doubledAt;
  uint64_t anchorKnown = 0, focusKnown = 0;   // the anchor's and the focus's words as they were: changed, it goes
  QString anchorWords, focusWords;
  bool relighting = false;
} words;
QSet<uint64_t> lit;   // the text nodes drawn with some of the selection
// the root of the window the selection is in: one window's words at a time, as one page's are in a browser
uint64_t wordsRoot = 0;

// the words of a text node as they are laid out (keepWhole's joiners in them, a picture's place a space)
QString laidText(uint64_t id) {
  Node *n = node(id);
  if (!n || n->kind != EUI_TEXT) return QString();
  auto *t = static_cast<EuiText *>(n->widget);
  t->ensure();
  return t->layout.text();
}

// what node `id` says of its own: words that can be selected (1), something that hears a click (0), or neither (-1); the
// window's root, heard for a click anywhere in it, is no button, as a page's body that hears one is none
int says(uint64_t id, const Node &n) {
  if (n.selectable) return 1;
  return !n.top && (n.listens & (uint64_t(1) << EUI_CLICK)) ? 0 : -1;
}

// what a press on `id` meets, as the nearest node over it (or it) that says
int selectability(uint64_t id) {
  for (uint64_t at = id; at;) {
    Node *n = node(at);
    if (!n) return -1;
    if (int said = says(at, *n); said >= 0) return said;
    at = n->parent;
  }
  return -1;
}

// whether node `id` is in the window: the root, or held by what is
bool attached(uint64_t id) {
  for (uint64_t at = id; at; at = node(at) ? node(at)->parent : 0)
    if (at == wordsRoot) return true;
  return false;
}

// the text nodes under `id` (`over` what the nodes over it say) whose words can be selected, shown, in the tree's order
void wordsUnder(uint64_t id, int over, std::vector<uint64_t> &out) {
  Node *n = node(id);
  if (!n || !shown(*n)) return;
  int said = says(id, *n), here = said >= 0 ? said : over;
  if (n->kind == EUI_TEXT) {
    if (here == 1 && (!n->text.isEmpty() || !n->runs.empty())) out.push_back(id);
    return;
  }
  for (uint64_t c : n->children) wordsUnder(c, here, out);
}

std::vector<uint64_t> selectableOrder() {
  std::vector<uint64_t> out;
  if (node(wordsRoot)) wordsUnder(wordsRoot, -1, out);
  return out;
}

int indexIn(const std::vector<uint64_t> &order, uint64_t id) {
  auto at = std::find(order.begin(), order.end(), id);
  return at == order.end() ? -1 : int(at - order.begin());
}

bool before(const std::vector<uint64_t> &order, const Spot &a, const Spot &b) {
  int i = indexIn(order, a.node), j = indexIn(order, b.node);
  return i < j || (i == j && a.at < b.at);
}

// a node's own box in the root's coordinates
QRectF boxOf(const Node &n) { return QRectF(placed(n.widget, n.ownF.topLeft()), n.ownF.size()); }

// the place among a text node's words nearest the root's point `p`: between two letters, or (`on`) the letter under it;
// on the line across from it, the first above it, and past the last line its end
int wordsAt(uint64_t id, QPointF p, bool on) {
  Node *n = node(id);
  auto *t = static_cast<EuiText *>(n->widget);
  t->ensure();
  QPointF q = (p - boxOf(*n).topLeft()) * t->fine;
  for (int i = 0; i < t->layout.lineCount(); i++) {
    QTextLine line = t->layout.lineAt(i);
    if (q.y() < line.y() + line.height())
      return line.xToCursor(q.x() - t->lineShift(*n, line), on ? QTextLine::CursorOnCharacter : QTextLine::CursorBetweenCharacters);
  }
  return int(t->layout.text().size());
}

// where among the words `order` holds the root's point `p` falls: in the words under it, else in the last of them it is not before (above it, or
// across from it and before its start), at the place nearest it there, or at its end where it is below it; at the
// first one's start where it is before them all
Spot spotAt(const std::vector<uint64_t> &order, QPointF p, bool on) {
  Spot s;
  // the words under it first, whatever the order: a list puts its rows in reading order only once a press is heard
  for (auto at = order.rbegin(); at != order.rend(); ++at)
    if (boxOf(*node(*at)).contains(p)) return {*at, wordsAt(*at, p, on)};
  for (uint64_t id : order) {
    QRectF b = boxOf(*node(id));
    if (p.y() < b.top() || (p.y() < b.bottom() && p.x() < b.left())) continue;
    s = {id, p.y() >= b.bottom() ? int(laidText(id).size()) : wordsAt(id, p, on)};
  }
  if (!s.node && !order.empty()) s = {order.front(), 0};
  return s;
}

// the word, or the space between words, that the letter at `at` is in
std::pair<int, int> wordAround(const QString &text, int at) {
  if (text.isEmpty()) return {0, 0};
  at = std::clamp(at, 0, int(text.size()) - 1);
  QTextBoundaryFinder f(QTextBoundaryFinder::Word, text);
  f.setPosition(at + 1);
  int start = std::max(0, int(f.toPreviousBoundary()));
  f.setPosition(at);
  int end = int(f.toNextBoundary());
  return {start, end < 0 ? int(text.size()) : end};
}

// the selection drawn: each text node from the anchor to the focus, in the order the words are, lit as far as the
// selection holds it; none where the two are one place, or either has left the window, or (`touched`: words changed)
// the words it starts or ends in are no longer those it was made in
void relight(bool touched = false) {
  QSet<uint64_t> now;
  auto changed = [touched](const Spot &s, uint64_t &known, QString &was) {
    QString laid = laidText(s.node);
    bool other = touched && known == s.node && was != laid;
    known = s.node;
    was = laid;
    return other;
  };
  if (words.anchor.node && words.focus.node) {
    bool anchorChanged = changed(words.anchor, words.anchorKnown, words.anchorWords);
    bool focusChanged = changed(words.focus, words.focusKnown, words.focusWords);
    if (anchorChanged || focusChanged || !attached(words.anchor.node) || !attached(words.focus.node)) {
      words.anchor = words.focus = Spot();
      words.dragging = false;
    }
  }
  if (words.anchor.node && words.focus.node) {
    std::vector<uint64_t> order = selectableOrder();
    int a = indexIn(order, words.anchor.node), f = indexIn(order, words.focus.node);
    if (a >= 0 && f >= 0) {
      Spot start = words.anchor, end = words.focus;
      if (f < a || (f == a && end.at < start.at)) {
        std::swap(start, end);
        std::swap(a, f);
      }
      for (int i = a; i <= f; i++) {
        uint64_t id = order[size_t(i)];
        int length = int(laidText(id).size());
        int from = i == a ? std::clamp(start.at, 0, length) : 0, to = i == f ? std::clamp(end.at, 0, length) : length;
        if (to <= from) continue;
        Node *n = node(id);
        if (n->litFrom != from || n->litTo != to) {
          n->litFrom = from;
          n->litTo = to;
          n->widget->update();
          viewTouched(id);
        }
        now.insert(id);
      }
    }
  }
  for (uint64_t id : lit)
    if (!now.contains(id))
      if (Node *n = node(id)) {
        n->litFrom = n->litTo = 0;
        n->widget->update();
        viewTouched(id);
      }
  lit = now;
}

void letWordsGo() {
  words.anchor = words.focus = Spot();
  words.dragging = false;
  words.unit = 0;
  relight();
}

// a node's words changed or were laid out again: the selection drawn again soon, once for all that changed at once
void wordsTouched(uint64_t id) {
  if (words.relighting || !(lit.contains(id) || id == words.anchor.node || id == words.focus.node)) return;
  words.relighting = true;
  QTimer::singleShot(0, [] {
    words.relighting = false;
    relight(true);
  });
}

// a node let go: a selection that starts or ends in it goes with it
void wordsFreed(uint64_t id) {
  lit.remove(id);
  if (id == words.anchor.node || id == words.focus.node) letWordsGo();
}

// a press of the primary button on `target`, at the root's point `p`, its `clicks` (2 a double click, 3 a third):
// words selected from there, or carried on to there (`shift`), a word chosen or the node's words; else the selection
// let go, or left (`finger`: a finger's tap, which selects nothing)
void wordsPressed(QWidget *target, QPointF p, int clicks, bool shift, bool finger) {
  Win *in = winAt(target);
  if (!in || in->top != target->window()) return;
  // a press in another window lets the words selected in the last go
  if (wordsRoot != in->root) {
    if (words.anchor.node) letWordsGo();
    wordsRoot = in->root;
  }
  if (inEditor(target)) {
    letWordsGo();
    return;
  }
  uint64_t id = idOf(target);
  int on = selectability(id);
  Node *n = node(id);
  // a link in the words is a click: the selection goes, as a browser's does; and a finger's tap selects nothing
  if (on == 1 && (finger || (n && n->kind == EUI_TEXT && !n->runs.empty() &&
                             !static_cast<EuiText *>(target)->linkAt(p - placed(target, QPointF(0, 0))).isEmpty())))
    on = -1;
  if (on < 0) letWordsGo();
  if (on != 1) return;
  std::vector<uint64_t> order = selectableOrder();
  if (order.empty()) return;
  emitEvent(0, EUI_WORDS_PRESSED, p.x(), p.y());
  Spot s = spotAt(order, p, clicks >= 2);
  if (clicks == 2) {
    auto w = wordAround(laidText(s.node), s.at);
    words.from = {s.node, w.first};
    words.to = {s.node, w.second};
    words.unit = 1;
    words.doubled = nowMs();
    words.doubledAt = p;
  } else if (clicks == 3) {
    words.from = {s.node, 0};
    words.to = {s.node, int(laidText(s.node).size())};
    words.unit = 2;
    words.doubled = -1e9;
  } else {
    words.unit = 0;
    if (!shift || !words.anchor.node || indexIn(order, words.anchor.node) < 0) words.anchor = s;
    words.focus = s;
  }
  if (words.unit) {
    words.anchor = words.from;
    words.focus = words.to;
  }
  words.dragging = true;
  relight();
}

// the primary button moved held to the root's point `p`: the focus carried there, by letters, words or nodes' words
void wordsDragged(QPointF p) {
  std::vector<uint64_t> order = selectableOrder();
  if (order.empty()) return;
  Spot s = spotAt(order, p, words.unit != 0);
  if (!words.unit) words.focus = s;
  else if (indexIn(order, words.from.node) >= 0) {
    QString text = laidText(s.node);
    auto w = wordAround(text, s.at);
    Spot start = words.unit == 1 ? Spot{s.node, w.first} : Spot{s.node, 0};
    Spot end = words.unit == 1 ? Spot{s.node, w.second} : Spot{s.node, int(text.size())};
    if (before(order, start, words.from)) {
      words.anchor = words.to;
      words.focus = start;
    } else if (before(order, words.to, end)) {
      words.anchor = words.from;
      words.focus = end;
    } else {
      words.anchor = words.from;
      words.focus = words.to;
    }
  }
  relight();
}

// the I-beam over words that can be selected, where the app gave them no pointer's shape of its own
void beamOver(QWidget *w) {
  Node *n = node(idOf(w));
  if (!n || n->kind != EUI_TEXT) return;
  bool beam = selectability(idOf(w)) == 1;
  if (beam && !w->testAttribute(Qt::WA_SetCursor)) {
    w->setCursor(Qt::IBeamCursor);
    w->setProperty("euiBeam", true);
  } else if (!beam && w->property("euiBeam").toBool()) {
    w->unsetCursor();
    w->setProperty("euiBeam", false);
  }
}

// the selected words of a text node, piece by piece as it was given them: each piece's words as they read (keepWhole's
// joiners gone, a picture its words, a custom emoji's :name:) and the run it is in, none for words with no runs
void selectedPieces(const Node &n, const std::function<void(const QString &, const Run *)> &f) {
  auto cut = [&](const QString &laid, int start, const Run *r, const QString *picture) {
    int a = std::max(n.litFrom, start), b = std::min(n.litTo, start + int(laid.size()));
    if (b <= a) return;
    QString piece = picture ? *picture : laid.mid(a - start, b - a);
    piece.remove(r ? joinerOf(n, *r) : joinerOf(n));
    if (!piece.isEmpty()) f(piece, r);
  };
  if (n.runs.empty()) cut(n.elided ? n.cutText : keepWhole(n), 0, nullptr, nullptr);   // (as laid out: cut, where the layer cut them)
  int at = 0;
  for (const Run &r : n.runs) {
    QString laid = r.image.isEmpty() ? keepWhole(n, r) : QString(QChar(0x2002));
    cut(laid, at, &r, r.image.isEmpty() ? nullptr : &r.text);
    at += int(laid.size());
  }
}

// the selection as text: each node's selected words, a line apart
QString selectedWords() {
  QString out;
  if (lit.isEmpty()) return out;
  bool first = true;
  for (uint64_t id : selectableOrder())
    if (lit.contains(id)) {
      if (!first) out += '\n';
      first = false;
      selectedPieces(*node(id), [&](const QString &piece, const Run *) { out += piece; });
    }
  return out;
}

const QChar recordEnd(0x1e), fieldEnd(0x1f);

// the nodes under `id`, which holds none of the selection, that say how they copy: the first such on each way down
void leftOut(uint64_t id, QString &out) {
  Node *n = node(id);
  if (!n || !shown(*n)) return;
  if (!n->copyAs.isEmpty()) {
    out += QString("x") + fieldEnd + n->copyAs + recordEnd;
    return;
  }
  for (uint64_t c : n->children) leftOut(c, out);
}

// the selection's outline under `id`, for the program to copy it as Markdown copies (WordsCopy): each node holding
// some of it, with what it is when copied (EUI_COPY_AS) and what it holds, and in words the words selected, run by
// run, with their marks (b bold, i slanted, s struck, c code) and their link; beside them, the nodes that say how they
// copy and hold none of it, left out (a list's items before the first selected, from which it is numbered). Records
// end with 0x1e and their fields with 0x1f: "o tag" opens a node, "c" closes it, "w words marks link" are words, and
// "x tag" is a node left out. Whether `id` holds any of it.
bool outline(uint64_t id, QString &out) {
  Node *n = node(id);
  if (!n || !shown(*n)) return false;
  if (n->kind == EUI_TEXT) {
    if (!lit.contains(id)) return false;
    out += QString("o") + fieldEnd + n->copyAs + recordEnd;
    selectedPieces(*n, [&](const QString &piece, const Run *r) {
      QString marks;
      if (r && r->weight >= 600) marks += 'b';
      if (r && (r->flags & 1)) marks += 'i';
      if (r && (r->flags & 4)) marks += 's';
      if (r && r->family.contains("mono", Qt::CaseInsensitive)) marks += 'c';
      out += QString("w") + fieldEnd + piece + fieldEnd + marks + fieldEnd + (r ? r->href : QString()) + recordEnd;
    });
    out += QString("c") + recordEnd;
    return true;
  }
  std::vector<QString> held(n->children.size());
  bool any = false;
  for (size_t i = 0; i < n->children.size(); i++) any = outline(n->children[i], held[i]) || any;
  if (!any) return false;
  out += QString("o") + fieldEnd + n->copyAs + recordEnd;
  for (size_t i = 0; i < n->children.size(); i++) {
    if (!held[i].isEmpty()) out += held[i];
    else leftOut(n->children[i], out);
  }
  out += QString("c") + recordEnd;
  return true;
}


// the root of the window a key or a button that is a key came to (0 for a popup's, which is the first window's)
uint64_t keyedRoot(QWidget *w) {
  Win *in = winAt(w);
  return in ? in->root : 0;
}

// whether the app draws a tip of its own (`everyui.tooltip.Tooltip`), Qt's own plain tips held back meanwhile
static bool plainTipsHeld = false;

class Input : public QObject {
public:
  QString linkPressed;   // the link a press of the primary button went down on, which its release follows
  const QEvent *last = nullptr;
  ulong lastTime = 0;
  QEvent::Type lastType = QEvent::None;
  // where the pointer's own events (a move, a press, a release) last put it, on the screen, and whether any has: what
  // an enter is compared with, to tell the pointer coming onto a widget from a widget shown or moved under a still one
  // (`Pointer.moved`); kept until the pointer has gone a pixel from it, so a pointer crept along moves at last
  QPointF cursorAt;
  bool cursorKnown = false;
  void cursorMoved(const QPointF &g) {
    if (!cursorKnown || cursorStirred(g)) cursorAt = g;
    cursorKnown = true;
  }
  bool cursorStirred(const QPointF &g) const {
    return cursorKnown && (qAbs(g.x() - cursorAt.x()) >= 1.0 || qAbs(g.y() - cursorAt.y()) >= 1.0);
  }

  // a finger on a box of lines (`fingerOn`): its editor, where it went down and was last, the way its drag settled (0 not
  // yet, 1 down, 2 across), whether its words have the drag, and the part of a line moved and not yet scrolled
  struct Finger {
    QPointer<QPlainTextEdit> area;
    QPointF from, last;
    int axis = 0;
    bool words = false;
    double rest = 0;
  } finger;
  bool replaying = false;   // a tap's press handed to its editor (`fingerOn`)
  // an editor that keeps the focus under its own context menu, or while its window is not the system's focus
  QPointer<QWidget> underMenu;
  QSet<uint64_t> hovering;   // the quick renderer's guests the pointer has moved over since it last left them
  // the last turn of the wheel handed to each of the quick renderer's guests: where in its embed's node, and with what
  // held, for what its page leaves of it (`guestLeft`)
  struct Turn {
    QPointF at, global;
    Qt::KeyboardModifiers modifiers;
  };
  QHash<uint64_t, Turn> turns;
  // what of a turn was under a whole pixel, kept for the next where it goes on in whole pixels: what a guest's page left
  // (`guestLeft`), and a box of lines' sideways scroll (`wheel`), each by its node
  QHash<uint64_t, QPointF> guestCarried;
  QHash<uint64_t, double> acrossCarried;

  // a person's event that came to the node of an embed whose guest is an item of the quick renderer's (its widget is
  // what lies on top there, or has the focus), handed to the guest through the window's items, at the window's point
  void toGuest(QWidget *w, QEvent *e) {
    const uint64_t id = idOf(w);
    View *v = view ? viewOf(id) : nullptr;
    if (!v) return;
    QWidget *top = w->window();
    switch (e->type()) {
      case QEvent::MouseButtonPress:
      case QEvent::MouseButtonRelease:
      case QEvent::MouseButtonDblClick:
      case QEvent::MouseMove: {
        auto *m = static_cast<QMouseEvent *>(e);
        const QPointF at = w->mapTo(top, m->position());
        QMouseEvent copy(m->type(), at, at, m->globalPosition(), m->button(), m->buttons(), m->modifiers(),
                         m->pointingDevice());
        copy.setTimestamp(m->timestamp());
        v->deliver(&copy);
        // the first move over it since the pointer came (or came back): Qt Quick tells the guest's item only that it
        // is entered (HoverEnter), which Qt WebEngine does not hand its page, so the page heard nothing of the pointer
        // until it moved again; the same move again is a move over it
        if (m->type() == QEvent::MouseMove && m->buttons() == Qt::NoButton && !hovering.contains(id)) {
          QMouseEvent again(m->type(), at, at, m->globalPosition(), Qt::NoButton, Qt::NoButton, m->modifiers(),
                            m->pointingDevice());
          again.setTimestamp(m->timestamp() + 1);
          v->deliver(&again);
        }
        if (m->type() == QEvent::MouseMove) hovering.insert(id);
        break;
      }
      case QEvent::Wheel: {
        auto *m = static_cast<QWheelEvent *>(e);
        auto copy = forGuest(m, w->mapTo(top, m->position()));
        turns.insert(id, {m->position(), m->globalPosition(), m->modifiers()});
        v->deliver(copy.get());
        primed();
        break;
      }
      case QEvent::KeyPress:
      case QEvent::KeyRelease: {
        auto *k = static_cast<QKeyEvent *>(e);
        QKeyEvent copy(k->type(), k->key(), k->modifiers(), k->nativeScanCode(), k->nativeVirtualKey(),
                       k->nativeModifiers(), k->text(), k->isAutoRepeat(), ushort(k->count()));
        copy.setTimestamp(k->timestamp());
        v->deliver(&copy);
        break;
      }
      default:
        break;
    }
  }

  // a key the quick renderer's guest left unhandled, which Qt WebEngine gives back to the item it hangs in: the app's,
  // told with its window's root, as raster's comes back to the embed's box (Monaco's unused Alt+Left steps back)
  bool unhandled(QObject *o, QEvent *e) {
    if (e->type() != QEvent::KeyPress && e->type() != QEvent::KeyRelease) return false;
    const QVariant host = o->property("euiEmbedHost");
    if (!host.isValid()) return false;
    auto *k = static_cast<QKeyEvent *>(e);
    Win *in = winOf(host.toULongLong());
    QString name = webKey(k);
    return emitEvent(in ? in->root : 0, e->type() == QEvent::KeyPress ? EUI_KEY_DOWN : EUI_KEY_UP,
                     modifierBits(k->modifiers(), k->isAutoRepeat()), optionKey(k), &name);
  }

  bool seen(QInputEvent *e) {   // the same event offered again to a parent
    if (e == last && e->timestamp() == lastTime && e->type() == lastType) return true;
    last = e;
    lastTime = e->timestamp();
    lastType = e->type();
    return false;
  }

  bool eventFilter(QObject *o, QEvent *e) override {
    if (e->isInputEvent()) looks++;   // what the layer draws of its own may follow it (a selection lit)
    // (the platform's own plain tip held back while the app draws a tip of its own: eui_plain_tips)
    if (e->type() == QEvent::ToolTip && plainTipsHeld) return true;
#if QT_VERSION < QT_VERSION_CHECK(6, 5, 0)
    if (o == app && e->type() == QEvent::ApplicationPaletteChange) tellScheme();
#endif
    if (!o->isWidgetType()) return unhandled(o, e);
    auto *w = static_cast<QWidget *>(o);
    switch (e->type()) {
      case QEvent::KeyPress:
      case QEvent::KeyRelease: {
        auto *k = static_cast<QKeyEvent *>(e);
        if (!ours(w) || seen(k)) return false;
        QString name = webKey(k);
        // a key in an embed's web view is told with the embed's node (Platform.keyEmbed)
        uint64_t embed = 0;
        for (QWidget *p = w; p && !embed; p = p->parentWidget())
          if (p->property("euiEmbed").isValid()) embed = idOf(p->parentWidget());
        // the quick renderer's guest: its embed's node has the keys while it has the focus, and what the program leaves
        // of them is the guest's (DESIGN.md: "Embeds on Quick")
        const bool guest = !embed && w->property("euiGuest").isValid();
        if (guest) embed = idOf(w);
        // and any other with its window's root, the window it came to (a popup's: 0)
        if (!embed) embed = keyedRoot(w);
        const bool taken = emitEvent(embed, e->type() == QEvent::KeyPress ? EUI_KEY_DOWN : EUI_KEY_UP, modifierBits(k->modifiers(), k->isAutoRepeat()), optionKey(k), &name);
        if (!taken && guest) toGuest(w, e);
        return taken || guest;
      }
      case QEvent::MouseButtonPress:
      case QEvent::MouseButtonDblClick:
      case QEvent::MouseButtonRelease:
      case QEvent::MouseMove: {
        auto *m = static_cast<QMouseEvent *>(e);
        // (where the pointer is, which the enters after it are compared with: Qt says those before the move itself)
        cursorMoved(m->globalPosition());
        // (the quick window's move where a drag was let go: for its enter and leave alone, made before it reached here)
        if (releaseMove && m->type() == QEvent::MouseMove) return true;
        if (!ours(w) || seen(m)) return false;
        if (replaying) return false;   // a finger's tap handed to its editor, already told to the program (`fingerOn`)
        // a mouse's back and forward buttons are keys, BrowserBack and BrowserForward, and no press on what is under it
        if (passes(w, m->globalPosition())) {   // a box the pointer goes through here: what is under it hears it
          if (QWidget *under = beneath(w, m->globalPosition())) {
            QMouseEvent copy(m->type(), under->mapFromGlobal(m->globalPosition()), m->scenePosition(), m->globalPosition(),
                             m->button(), m->buttons(), m->modifiers());
            QApplication::sendEvent(under, &copy);
          }
          return true;
        }
        if (m->button() == Qt::BackButton || m->button() == Qt::ForwardButton) {
          if (e->type() == QEvent::MouseButtonDblClick) return true;
          QString name = m->button() == Qt::BackButton ? "BrowserBack" : "BrowserForward";
          emitEvent(keyedRoot(w), e->type() == QEvent::MouseButtonRelease ? EUI_KEY_UP : EUI_KEY_DOWN, modifierBits(m->modifiers(), false), 0, &name);
          return true;
        }
        // in an embed's web view: told to the program as on its embed, and then the guest's, which places its caret, selects
        // and scrolls by it (taken from it, a guest never heard a click). A drag that starts in it is the guest's alone, as
        // a drag in a browser's iframe never reaches the page round it: its moves with a button held are not told (a
        // scroll the guest was in dragged with them, some 180 px as words were selected in an email: Voidcraft's report
        // of 2026-12-07), its press and release are
        const bool guestDrag = m->type() == QEvent::MouseMove && m->buttons() != Qt::NoButton;
        if (inEmbed(w)) {
          if (!guestDrag) pointer(w, m);
          return false;
        }
        // on the quick renderer's guest, the embed's node what lies on top here: the same, the guest's through its
        // window
        if (w->property("euiGuest").isValid()) {
          if (!guestDrag) pointer(w, m);
          toGuest(w, e);
          return true;
        }
        // under a turned or scaled node Qt finds the widget where it would stand unturned: the one drawn there is found
        if (!turned.isEmpty() && !inEditor(w)) {
          QWidget *top = w->window();
          QWidget *real = drawnAt(top, top->mapFromGlobal(m->globalPosition()));
          if (real && real != w) {
            pointer(real, m, placed(w, m->position()));
            return true;
          }
        }
        if (inEditor(w)) {
          if (fingerOn(w, m)) return true;
          // a mouse's drag in an editor chooses its words: what it is in never drags with it (a page under a selection)
          if (m->type() == QEvent::MouseMove && (m->buttons() & Qt::LeftButton)) return false;
        }
        pointer(w, m);
        return !inEditor(w);
      }
      case QEvent::Wheel: {
        auto *m = static_cast<QWheelEvent *>(e);
        if (!ours(w) || seen(m)) return false;
        if (inEmbed(w)) return guestWheel(w, m);   // the guest's, as a page in a browser scrolls itself
        if (w->property("euiGuest").isValid()) return toGuest(w, e), true;
        return wheel(w, m) || !inEditor(w);
      }
      case QEvent::Enter:
      case QEvent::Leave: {
        // the pointer gone from the quick renderer's guest, onto what lies over it or out of the window: the guest
        // hears the pointer only through the moves handed to it over its embed, which stop as it goes, so it is told
        // it is gone as Qt Quick tells the items it was over when the pointer leaves their window (the page's mouseout)
        if (e->type() == QEvent::Leave && w->property("euiGuest").isValid())
          if (View *v = view ? viewOf(idOf(w)) : nullptr) {
            hovering.remove(idOf(w));
            QEvent gone(QEvent::Leave);
            v->deliver(&gone);
          }
        uint64_t id = idOf(w);
        int ev = e->type() == QEvent::Enter ? EUI_ENTER : EUI_LEAVE;
        if (ev == EUI_ENTER) beamOver(w);
        if (!listens(id, ev)) return false;
        QPointF rp;
        // whether the pointer moved onto it ("1"), or it was shown or moved under a still pointer ("0"), which Qt says
        // alike: what takes the focus as the pointer comes onto it takes it only from the first (`Pointer.moved`)
        bool stirred = true;
        if (e->type() == QEvent::Enter) {
          auto *in = static_cast<QEnterEvent *>(e);
          rp = placed(w, in->position());
          stirred = cursorStirred(in->globalPosition());
        }
        QString t = "0 " + QString::number(++serial) + (stirred ? " 1" : " 0");
        emitEvent(id, ev, rp.x(), rp.y(), ev == EUI_ENTER ? &t : nullptr);
        return false;
      }
      case QEvent::DragEnter:
      case QEvent::DragMove:
      case QEvent::DragLeave:
      case QEvent::Drop: {   // files dragged onto a node that takes them: EUI_DROP, a 1 over it or moved ("x y"), 0 gone,
                             // 2 dropped ("x y", then their paths a line each), the point in the node's own coordinates
        // the nearest node from the one under the pointer up that takes them: Qt hands a drag to the deepest widget
        // that takes drops, and a field's own editor takes them (as a paste), so files held over a Composer's field
        // went to the field, never to the Composer round it, whose highlight never showed
        uint64_t id = 0;
        for (uint64_t c : chainOf(w))
          if (listens(c, EUI_DROP)) {
            id = c;
            break;
          }
        if (!id) return false;
        if (e->type() == QEvent::DragLeave) {
          emitEvent(id, EUI_DROP, 0, 0);
          return true;
        }
        auto *d = static_cast<QDropEvent *>(e);
        QStringList paths;
        for (const QUrl &u : d->mimeData()->urls())
          if (u.isLocalFile() && QFileInfo(u.toLocalFile()).isFile()) paths << u.toLocalFile();
        if (paths.isEmpty()) return false;
        d->acceptProposedAction();
        Node *n = node(id);
        const QPointF at = n && n->widget != w ? w->mapTo(n->widget, d->position()) : d->position();
        const QString where = QString::number(at.x()) + " " + QString::number(at.y());
        if (e->type() == QEvent::DragEnter || e->type() == QEvent::DragMove) emitEvent(id, EUI_DROP, 1, 0, &where);
        if (e->type() == QEvent::Drop) {
          QString lines = where + "\n" + paths.join('\n');
          emitEvent(id, EUI_DROP, 0, 0);
          emitEvent(id, EUI_DROP, 2, 0, &lines);
        }
        return true;
      }
      case QEvent::NativeGesture: {   // a touchpad's pinch (Wayland, a Mac): EUI_PINCH with how much larger since the last, and where
        auto *g = static_cast<QNativeGestureEvent *>(e);
        if (!ours(w)) return false;
        QPointF at = placed(w, g->position());
        QString where = QString::number(at.x()) + " " + QString::number(at.y());
        for (uint64_t id : chainOf(w))
          if (listens(id, EUI_PINCH)) {
            if (g->gestureType() == Qt::ZoomNativeGesture) emitEvent(id, EUI_PINCH, 1.0 + g->value(), 0, &where);
            else if (g->gestureType() == Qt::EndNativeGesture) emitEvent(id, EUI_PINCH, 0, 1, &where);
            return true;
          }
        return false;
      }
      case QEvent::FocusIn:
      case QEvent::FocusOut: {
        // a field taking the focus takes the selection, as a browser's does (but not from a drag still selecting)
        if (e->type() == QEvent::FocusIn && inEditor(w) && words.anchor.node && !words.dragging) letWordsGo();
        uint64_t id = idOf(w);
        if (!id || !inEditor(w)) return false;
        // An editor's own context menu (a QMenu over it) has the keyboard only while it is open: the editor keeps the
        // focus, as a browser's field does under its menu, so the program hears neither its going nor its coming back
        // (it took the going for the end of the typing and gave the focus to the window, which the field then never
        // had back, so what was typed after a Paste from the menu went nowhere)
        // Nor does the window losing the system's focus (Alt+Tab away, another app's window clicked, or under the quick
        // renderer the going Qt makes as the focus comes back from a popup, the tree made active again at once by
        // QuickInput::activate): the field stays the focused one, as a browser's does, and has the caret again as the
        // window comes back (Matt's ruling of 2026-12-01: the web focuses like the web). The window's own focus is
        // told apart (EUI_WINDOW_FOCUS).
        const Qt::FocusReason why = static_cast<QFocusEvent *>(e)->reason();
        const bool menu = why == Qt::PopupFocusReason && qobject_cast<QMenu *>(QApplication::activePopupWidget());
        if (e->type() == QEvent::FocusOut && (menu || why == Qt::ActiveWindowFocusReason)) {
          underMenu = w;
          return false;
        }
        if (underMenu) {
          QPointer<QWidget> was = underMenu;
          underMenu = nullptr;
          if (was == w && e->type() == QEvent::FocusIn) return false;
          // (the focus went on elsewhere in its window meanwhile; one in another window of the app's keeps its own, as
          // each browser window has its focused field)
          if (was && was != w && was->window() == w->window()) emitEvent(idOf(was), EUI_FOCUS_OUT, 0, 0);
        }
        emitEvent(id, e->type() == QEvent::FocusIn ? EUI_FOCUS_IN : EUI_FOCUS_OUT, 0, 0);
        return false;
      }
      default:
        return false;
    }
  }

  // the event told to `target` and up its chain, at the root's point `at` (where it is not `target`'s own point: a
  // target found through a turned or scaled node)
  void pointer(QWidget *target, QMouseEvent *m, std::optional<QPointF> at = std::nullopt) {
    Node *r = node(root);
    if (!r) return;
    QPointF rp = at.value_or(placed(target, m->position()));
    int button = m->button() == Qt::MiddleButton ? 1 : m->button() == Qt::RightButton ? 2 : 0;
    QString t = QString::number(button) + " " + QString::number(++serial);
    const bool press = m->type() == QEvent::MouseButtonPress || m->type() == QEvent::MouseButtonDblClick;
    const bool release = m->type() == QEvent::MouseButtonRelease;
    // words selected with the pointer, before anything hears the press: a list's row is then not dragged from words
    if (press && button == 0) {
      // a press after a double click, close by and soon enough, is a third
      int clicks = m->type() == QEvent::MouseButtonDblClick ? 2 : 1;
      if (clicks == 1 && nowMs() - words.doubled < QGuiApplication::styleHints()->mouseDoubleClickInterval() &&
          (rp - words.doubledAt).manhattanLength() <= QGuiApplication::styleHints()->startDragDistance())
        clicks = 3;
      const QPointingDevice *by = m->pointingDevice();
      wordsPressed(target, rp, clicks, m->modifiers().testFlag(Qt::ShiftModifier),
                   by && by->type() == QInputDevice::DeviceType::TouchScreen);
    } else if (m->type() == QEvent::MouseMove && words.dragging) {
      if (m->buttons() & Qt::LeftButton) wordsDragged(rp);
      else words.dragging = false;   // let go outside the window
    } else if (release && button == 0) words.dragging = false;
    if (Node *k = node(idOf(target)); k && k->kind == EUI_TEXT) {   // a link in styled words: followed, and shown as one
      auto *text = static_cast<EuiText *>(target);
      Node *n = node(idOf(target));
      if (n && !n->runs.empty()) {
        QString href = text->linkAt(rp - placed(target, QPointF(0, 0)));
        // followed where it was pressed too: a drag that selected words and ended on it is no click on it
        if (press && button == 0) linkPressed = href;
        if (release && button == 0 && !href.isEmpty() && href == linkPressed) emitEvent(idOf(target), EUI_LINK, rp.x(), rp.y(), &href);
        if (m->type() == QEvent::MouseMove) {
          if (!href.isEmpty()) text->setCursor(Qt::PointingHandCursor);
          else {
            text->unsetCursor();
            beamOver(text);
          }
        }
      }
    }
    for (uint64_t id : chainOf(target)) {
      Node *n = node(id);
      if (!n) continue;
      if (press) {
        if (listens(id, EUI_DOWN)) emitEvent(id, EUI_DOWN, rp.x(), rp.y(), &t);
        if (button == 2 && listens(id, EUI_MENU)) emitEvent(id, EUI_MENU, rp.x(), rp.y(), &t);
        if (button == 0 && (n = node(id))) n->pressing = true;
      } else if (release) {
        if (listens(id, EUI_UP)) emitEvent(id, EUI_UP, rp.x(), rp.y(), &t);
        if (button == 0 && (n = node(id)) && n->pressing) {
          n->pressing = false;
          if (listens(id, EUI_CLICK)) emitEvent(id, EUI_CLICK, rp.x(), rp.y(), &t);
        }
      } else if (listens(id, EUI_MOVE)) {
        QString mt = "0 " + QString::number(serial);
        emitEvent(id, EUI_MOVE, rp.x(), rp.y(), &mt);
      }
    }
  }

  // A finger on a box of lines (a touch screen's, as Qt makes a mouse's press of it): a drag scrolls its words, as a
  // phone's does, rather than choosing them, and a tap is the editor's. Put down, it is told to the program (a page under
  // it may take the drag) but not yet to the editor. Moved further than a tap may, it settles on the way it went: its
  // words have the drag where they can still go that way (or, kept, `contained`, wherever they overflow it), and it
  // is a scroll whose lift clicks nothing; else what it is in has it (ScrollChain: their end reached, the next drag is
  // the page's). Lifted without moving, the editor hears the press and its lift: a tap, which puts the caret there.
  // Whether the finger's event was taken here.
  bool fingerOn(QWidget *w, QMouseEvent *m) {
    const QPointingDevice *by = m->pointingDevice();
    QPlainTextEdit *a = qobject_cast<QPlainTextEdit *>(w) ? qobject_cast<QPlainTextEdit *>(w)
                                                          : qobject_cast<QPlainTextEdit *>(w->parentWidget());
    if (m->type() == QEvent::MouseButtonPress && by && by->type() == QInputDevice::DeviceType::TouchScreen && a) {
      finger = Finger{a, m->globalPosition(), m->globalPosition()};
      pointer(w, m);
      return true;
    }
    if (!finger.area || finger.area != a) return false;
    if (m->type() == QEvent::MouseMove) {
      QPointF d = m->globalPosition() - finger.from;
      if (finger.axis == 0) {
        if (std::max(std::abs(d.x()), std::abs(d.y())) <= QGuiApplication::styleHints()->startDragDistance()) return true;
        finger.axis = std::abs(d.y()) >= std::abs(d.x()) ? 1 : 2;
        QScrollBar *bar = finger.axis == 1 ? a->verticalScrollBar() : a->horizontalScrollBar();
        double toward = -(finger.axis == 1 ? d.y() : d.x());   // a finger going up takes the words on
        Node *n = node(idOf(a));
        finger.words = bar->maximum() > bar->minimum() && ((n && n->contained) ||
          (toward > 0 && bar->value() < bar->maximum()) || (toward < 0 && bar->value() > bar->minimum()));
        if (finger.words)
          for (uint64_t id : chainOf(w))
            if (Node *k = node(id)) k->pressing = false;
      }
      if (!finger.words) pointer(w, m);
      else if (finger.axis == 1) {
        finger.rest += (finger.last.y() - m->globalPosition().y()) / std::max(1, a->fontMetrics().lineSpacing());
        int lines = int(finger.rest);
        finger.rest -= lines;
        a->verticalScrollBar()->setValue(a->verticalScrollBar()->value() + lines);
      } else
        a->horizontalScrollBar()->setValue(a->horizontalScrollBar()->value() +
          int(std::lround(finger.last.x() - m->globalPosition().x())));
      finger.last = m->globalPosition();
      return true;
    }
    if (m->type() == QEvent::MouseButtonRelease) {
      bool tap = finger.axis == 0;
      finger = Finger{};
      pointer(w, m);
      if (!tap) return true;
      QMouseEvent press(QEvent::MouseButtonPress, m->position(), m->scenePosition(), m->globalPosition(), Qt::LeftButton,
                        Qt::LeftButton, m->modifiers(), m->pointingDevice());
      replaying = true;
      QApplication::sendEvent(w, &press);
      replaying = false;
      return false;
    }
    return true;
  }

  // Whether a turn is a touchpad's, in its own pixels, rather than a mouse wheel's notches. A touchpad's turn is in a
  // phase (Qt gives one to a finger's scroll alone: Wayland's finger source, macOS's trackpad), from the system
  // (MouseEventSynthesizedBySystem: Wayland's finger or continuous source), pixels with no angle, or from a device the
  // system names a touchpad (X11's XInput2 names each); anything else is a mouse wheel's, gone by its angle in
  // proportion (a notch 120, a high-resolution wheel's eighth of one 15, a notch under KDE's ScrollFactor of 1.5 180),
  // whatever pixels come with it (Wayland gives a wheel's turn the compositor's 15 or so a notch). The device is not
  // asked on Wayland (`devicesNamed`): Qt hands every turn there from the seat's one pointing device
  // (QWaylandWindow::handleMouse: QPointingDevice::primaryPointingDevice of the seat), and the seat registers no mouse,
  // only a TouchPad wherever the compositor offers pointer gestures (KWin and Mutter do), which the seat's primary then
  // is; so on KDE Plasma every wheel's turn came named a touchpad's, went its compositor's pixels, and a notch some 15
  // pixels in place of 120 (a Logitech MX Vertical's hi-res eighths each 2). On macOS as before: a phase is a
  // trackpad's, and a wheel's pixels there are the system's accelerated lines (`macNotch`).
  static bool smooth(QWheelEvent *e) {
    if (e->pixelDelta().isNull()) return false;
    const QPointingDevice *by = e->pointingDevice();
    const bool touchpad = by && by->type() == QInputDevice::DeviceType::TouchPad;
#if defined(Q_OS_MACOS)
    return e->source() != Qt::MouseEventNotSynthesized || e->phase() != Qt::NoScrollPhase || touchpad;
#else
    return e->phase() != Qt::NoScrollPhase || e->source() != Qt::MouseEventNotSynthesized ||
           e->angleDelta().isNull() || (touchpad && devicesNamed());
#endif
  }
  // Whether the platform names the device each turn came from (X11, Windows) rather than the seat's one (Wayland: see
  // `smooth`); a spec's word in the platform's place while it stands (`seatFaked`: 1 as Wayland, 0 as X11, -1 none)
  static inline int seatFaked = -1;
  static bool devicesNamed() {
    if (seatFaked >= 0) return seatFaked == 0;
    static const bool wayland = QGuiApplication::platformName().startsWith(QLatin1String("wayland"));
    return !wayland;
  }

  // How far a wheel's notch scrolls, in the window's pixels: as far as Chrome on the same platform scrolls a page for
  // it. On Linux 120 (Chrome's three lines of 40; measured in Chromium 156 under X11 at 1 and 1.75, e59e9bb2), on
  // Windows 100 (Chrome's three lines of 100/3), each times the system's lines a notch over three
  // (QApplication::wheelScrollLines: KDE's and GNOME's own setting there, the Control Panel's on Windows; three unless
  // changed). On macOS a wheel's notch is the system's own, accelerated distance (`macNotch`), not a fixed one.
  static double notch() {
#if defined(Q_OS_WIN)
    const double chrome = 100.0;
#else
    const double chrome = 120.0;
#endif
    return chrome * std::max(1, QApplication::wheelScrollLines()) / 3.0;
  }
#if defined(Q_OS_MACOS)
  // On macOS a wheel with no precise deltas gives AppKit's scrollingDelta, the system's accelerated lines, times 20
  // pixels as its `pixelDelta` (qnsview_mouse.mm) and an angle clamped to one notch; Chrome there scrolls those lines 40
  // pixels each (kScrollbarPixelsPerCocoaTick), so a notch goes twice Qt's pixels, quickening as the system's does.
  static QPointF macNotch(QWheelEvent *e) {
    if (e->pixelDelta().isNull()) return -QPointF(e->angleDelta()) / 120.0 * notch();
    return -QPointF(e->pixelDelta()) * 2.0;
  }
#endif

  // A wheel's turn as a web guest is to have it: what Chrome on this machine would give the page. Qt WebEngine reads a
  // turn by its angle alone, whatever pixels it has (web_event_factory.cpp): a notch's 120 is a tick of the page's
  // `wheelDeltaY` (what Monaco and xterm.js scroll their lines by), and its distance, the page's `deltaY` (what Chromium
  // scrolls a page by, and a terminal's program hears), is the system's lines a notch times 20 pixels, those lines read
  // once, as the first turn comes. Chrome on Linux gives a notch a tick and 120 pixels (three lines of 40), at any
  // scale; Qt WebEngine gave it a tick and 60, half Chrome's pace in a page. So for that first read Qt WebEngine is told
  // twice the system's lines (`primeGuests`), and a notch is a tick and 40 pixels a line, 120 at three; a notch is
  // handed on by its angle alone, with no pixels, and a touchpad's turn (`smooth`) with the angle that goes exactly its
  // pixels at that rate.
  int guestLines = 0;   // the lines a notch Qt WebEngine took, once primed
  void primeGuests() {
    if (guestLines) return;
    QStyleHints *hints = QGuiApplication::styleHints();
    guestLines = 2 * std::max(1, hints->wheelScrollLines());
    hints->setWheelScrollLines(guestLines);
  }
  // after the first turn handed on: the system's lines again (0, the platform's own setting, followed as it changes)
  void primed() {
    QStyleHints *hints = QGuiApplication::styleHints();
    if (guestLines && hints->wheelScrollLines() == guestLines) hints->setWheelScrollLines(0);
  }
  QPoint guestAngle(QWheelEvent *e) {
    if (!smooth(e)) return e->angleDelta();
    const double perPixel = 120.0 / (std::max(1, guestLines) * 20.0);
    return QPoint(int(std::lround(e->pixelDelta().x() * perPixel)), int(std::lround(e->pixelDelta().y() * perPixel)));
  }
  // `e` as a web guest is to have it at `at` (its own widget's point under raster, the window's under quick): its angle
  // as Chrome's (`guestAngle`), no pixels; a touchpad's pixels and, either way, its phase and source as they came
  std::unique_ptr<QWheelEvent> forGuest(QWheelEvent *e, const QPointF &at) {
    primeGuests();
    auto copy = std::make_unique<QWheelEvent>(at, e->globalPosition(), smooth(e) ? e->pixelDelta() : QPoint(),
                                              guestAngle(e), e->buttons(), e->modifiers(), e->phase(), e->inverted(),
                                              e->source(), e->pointingDevice());
    copy->setTimestamp(e->timestamp());
    return copy;
  }

  // a turn over an embed's web view under raster: a person's, handed to its page as Chrome's would be (`forGuest`), the
  // copy going where the turn was going; or what the page could not scroll, which Qt WebEngine hands back to the view
  // itself (its pixels what was left, its angle reckoned at lines of its own), going on to what the embed is in by
  // those pixels, as a touchpad's
  bool handingGuest = false;
  bool guestWheel(QWidget *w, QWheelEvent *m) {
    if (handingGuest) return false;   // the copy, on its way
    if (w->property("euiEmbed").isValid()) {
      QWidget *into = w->parentWidget();
      if (!into || m->pixelDelta().isNull()) return false;
      QWheelEvent left(into->mapFrom(w, m->position()), m->globalPosition(), m->pixelDelta(), m->angleDelta(),
                       m->buttons(), m->modifiers(), Qt::ScrollUpdate, m->inverted(), Qt::MouseEventSynthesizedBySystem,
                       m->pointingDevice());
      wheel(into, &left);
      return true;
    }
    auto copy = forGuest(m, m->position());
    handingGuest = true;
    QApplication::sendEvent(w, copy.get());
    handingGuest = false;
    primed();
    return true;
  }

  // a wheel's turn in pixels: a touchpad's own where it gives them (`smooth`; text "1" while the fingers or the fling
  // move it, for EveryUI to scroll smoothly by), a mouse wheel's by its notches (`notch`); Shift turns a wheel sideways.
  // Over a box of lines its words take it while they can go its way (Shift's sideways turn moved here, which Qt's own
  // scroll would take as a page down), and one they cannot take goes on to what it is in, unless the box keeps it where
  // they overflow its way (`contained`: ScrollChain.Contain); either way the answer is that nothing here took it, and
  // Qt's scroll has it
  bool wheel(QWidget *target, QWheelEvent *e) {
    const bool fine = smooth(e);
#if defined(Q_OS_MACOS)
    QPointF d = fine ? -QPointF(e->pixelDelta()) : macNotch(e);
#else
    QPointF d = fine ? -QPointF(e->pixelDelta()) : -QPointF(e->angleDelta()) / 120.0 * notch();
#endif
    bool sideways = (e->modifiers() & Qt::ShiftModifier) && d.x() == 0;
    if (sideways) d = QPointF(d.y(), 0);
    if (QPlainTextEdit *a = qobject_cast<QPlainTextEdit *>(target) ? qobject_cast<QPlainTextEdit *>(target)
                                                                 : qobject_cast<QPlainTextEdit *>(target->parentWidget())) {
      QScrollBar *down = a->verticalScrollBar(), *across = a->horizontalScrollBar();
      auto goes = [](QScrollBar *bar, double by) {
        return (by > 0 && bar->value() < bar->maximum()) || (by < 0 && bar->value() > bar->minimum());
      };
      if (sideways && goes(across, d.x())) {
        // in the bar's whole pixels, what is under one kept for the next turn: a high-resolution wheel's eighth of a
        // notch, or a touchpad's slow pixel, is never lost
        double &carried = acrossCarried[idOf(a)];
        const double by = d.x() + carried;
        const int whole = int(std::lround(by));
        carried = by - whole;
        across->setValue(across->value() + whole);
        return true;
      }
      Node *n = node(idOf(a));
      if (goes(down, d.y()) || goes(across, d.x()) ||
          (n && n->contained && ((d.y() != 0 && down->maximum() > down->minimum()) ||
                                  (d.x() != 0 && across->maximum() > across->minimum()))))
        return false;
    }
    // told with whether it is fine and the modifiers held ("1 8": a touchpad's, Shift held), for the program to read
    // with it (Platform.modifiers, which only the keys set before: a Shift let go could read as held by the next turn)
    const QString said = QString(fine ? "1" : "0") + " " + QString::number(int(modifierBits(e->modifiers(), false)));
    // each component under the pointer, the nearest first, hears what is left of the turn, and one that leaves none of
    // it ends it: what one leaves across or down (EveryUI's Pointer.leaveWheel, its answer's bits 2 and 4: a table that
    // scrolls sideways leaves a turn down to the page it is in, the page a sideways turn) goes on to the next
    bool heard = false;
    for (uint64_t id : chainOf(target)) {
      if (!listens(id, EUI_WHEEL)) continue;
      const int answer = emitAnswer(id, EUI_WHEEL, d.x(), d.y(), &said);
      if (!answer) continue;
      heard = true;
      if (!(answer & 2)) d.setX(0);
      if (!(answer & 4)) d.setY(0);
      if (d.isNull()) return true;
    }
    return heard;
  }
};
Input *input = nullptr;

// ---- editors that ask the program before a paste lands ----------------------------------------------------------

// a paste of `data` into the editor `id`, offered to the program first: its files (copied in a file manager, or a
// picture, as a PNG in a `data:` address: never a file, which whoever reads the temporary directory could read) where
// it hears them, else its words; whether the program took it
bool offerPaste(uint64_t id, const QMimeData *data) {
  if (!data) return false;
  if (listens(id, EUI_PASTE_FILES)) {
    QStringList paths;
    for (const QUrl &u : data->urls())
      if (u.isLocalFile()) paths << u.toLocalFile();
    if (paths.isEmpty() && data->hasImage()) {
      QBuffer png;
      if (png.open(QIODevice::WriteOnly) && qvariant_cast<QImage>(data->imageData()).save(&png, "PNG"))
        paths << "data:image/png;base64," + QString::fromLatin1(png.data().toBase64());
    }
    QString lines = paths.join('\n');
    if (!paths.isEmpty() && emitEvent(id, EUI_PASTE_FILES, 0, 0, &lines)) return true;
  }
  if (listens(id, EUI_PASTE) && data->hasText()) {
    QString words = data->text();
    return emitEvent(id, EUI_PASTE, 0, 0, &words);
  }
  return false;
}

class EuiLine : public QLineEdit {
public:
  using QLineEdit::QLineEdit;

protected:
  void keyPressEvent(QKeyEvent *e) override {
    if (e->matches(QKeySequence::Paste) && offerPaste(idOf(this), QGuiApplication::clipboard()->mimeData())) {
      e->accept();
      return;
    }
    QLineEdit::keyPressEvent(e);
  }
  // the menu's own, its Paste offered to the program first
  void contextMenuEvent(QContextMenuEvent *e) override {
    QMenu *menu = createStandardContextMenu();
    for (QAction *a : menu->actions())
      if (a->objectName() == "edit-paste") {
        a->disconnect();
        QObject::connect(a, &QAction::triggered, this, [this] {
          if (!offerPaste(idOf(this), QGuiApplication::clipboard()->mimeData())) paste();
        });
      }
    menu->exec(e->globalPos());
    delete menu;
  }
};

// The thin bar a box of lines shows over its words where they overflow, as the web's: a rounded handle on a clear track,
// following the box's own (hidden) bar, which it drags, or pages on a press beside the handle. Painted here rather than
// by a QScrollBar's style, whose parts the platform's style draws through QPixmapCache (its timer then woke an idle
// window).
class EuiThinBar : public QWidget {
public:
  EuiThinBar(QScrollBar *of, QWidget *parent) : QWidget(parent), bar(of) {
    setObjectName("eui-thin-bar");
    setAttribute(Qt::WA_NoSystemBackground);
    setCursor(Qt::ArrowCursor);
    hide();
  }

  static constexpr int Width = 8;

protected:
  void paintEvent(QPaintEvent *) override {
    QPainter p(this);
    p.setRenderHint(QPainter::Antialiasing);
    p.setPen(Qt::NoPen);
    p.setBrush(QColor(128, 128, 128, 150));
    p.drawRoundedRect(QRectF(handle()).adjusted(2, 2, -2, -2), 2, 2);
  }

  void mousePressEvent(QMouseEvent *e) override {
    const QRect h = handle();
    if (h.contains(e->position().toPoint())) {
      grabbed = e->position().y();
      from = bar->value();
    } else bar->setValue(bar->value() + (e->position().y() < h.top() ? -bar->pageStep() : bar->pageStep()));
    e->accept();
  }

  void mouseMoveEvent(QMouseEvent *e) override {
    if (grabbed < 0) return;
    const int room = height() - handle().height();
    if (room > 0)
      bar->setValue(from + int(std::lround((e->position().y() - grabbed) * (bar->maximum() - bar->minimum()) / room)));
    e->accept();
  }

  void mouseReleaseEvent(QMouseEvent *e) override {
    grabbed = -1;
    e->accept();
  }

private:
  QScrollBar *bar;
  double grabbed = -1;
  int from = 0;

  // the handle: as long against the track as what shows is against the whole, at least 24 high
  QRect handle() const {
    const int range = bar->maximum() - bar->minimum();
    const int page = std::max(1, bar->pageStep());
    const int length = std::max(24, std::min(height(), int(height() * double(page) / double(range + page))));
    const int top = range > 0 ? int(std::lround(double(height() - length) * (bar->value() - bar->minimum()) / range)) : 0;
    return QRect(0, top, width(), length);
  }
};

// A box of lines. Its words scroll by Qt's own bar, which is never shown: where they overflow, a thin bar of the layer's
// (EuiThinBar) is drawn over them as the web's is, only while they scroll or the pointer is over the box, and where they
// fit there is nothing to scroll. Qt counts whole lines against the box less a pixel
// (QPlainTextEditPrivate::adjustScrollbars), so a last line as tall as the room left for it, or a pixel or two taller
// (EveryUI measures a line 20.5 where Qt rounds it to 21), was a line that did not show: one line to scroll, and its bar
// beside the words (Voidcraft's composer, empty, showed one). Here they fit where their height is within a pixel a line
// of the box (at most half a line).
class EuiArea : public QPlainTextEdit {
public:
  explicit EuiArea(QWidget *parent) : QPlainTextEdit(parent), thin(new EuiThinBar(verticalScrollBar(), this)) {
    setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    lingering.setSingleShot(true);
    lingering.setInterval(900);
    QObject::connect(&lingering, &QTimer::timeout, this, [this] { reveal(); });
    QScrollBar *bar = verticalScrollBar();
    QObject::connect(bar, &QScrollBar::rangeChanged, this, [this](int, int) { fit(); });
    // its words' height, told as they, their width or their face change (EUI_WORDS_HEIGHT)
    QObject::connect(document(), &QTextDocument::contentsChanged, this, [this] { tellHeight(); });
    QObject::connect(bar, &QScrollBar::valueChanged, this, [this](int) {
      // kept a moment after words a person sees scroll (none for a box hidden, or one with nothing to scroll)
      if (isVisible() && overflows()) lingering.start();
      reveal();
    });
  }

public:
  // how tall its words are as it lays them out and draws them, in the window's pixels: each block's height as its
  // document places it (Qt's own line heights, at the whole pixels its face is drawn at, which a TextView's are not),
  // its document's margins above and below, what its frame and margins take of its height, and a pixel: Qt shows a last
  // line only where the lines' whole pixels are within the box less a pixel (QPlainTextEditPrivate::adjustScrollbars),
  // so one exactly as tall as the box is a line to scroll, as it was at 1.25 and 1.75. A growing TextArea is
  // as tall as this (EUI_WORDS_HEIGHT): measured by a TextView's lines instead, each a little shorter than the field
  // draws it, the box came out a line short at 30 lines and scrolled its first line out of view (Voidcraft's email
  // reply, 0.1.80's master)
  double wordsHeight() const {
    double words = 0;
    for (QTextBlock b = document()->firstBlock(); b.isValid(); b = b.next())
      if (b.isVisible()) words += document()->documentLayout()->blockBoundingRect(b).height();
    return words + 2 * document()->documentMargin() + std::max(0, height() - viewport()->height()) + 1;
  }

  // its words' height told where it is listened for and it changed (`force`: told again whatever it was)
  void tellHeight(bool force = false) {
    const uint64_t id = idOf(this);
    if (!id || !listens(id, EUI_WORDS_HEIGHT)) return;
    const double h = wordsHeight() / zoom;
    if (!force && h == told) return;
    told = h;
    emitEvent(id, EUI_WORDS_HEIGHT, h, 0);
  }

protected:
  // every paste and drop comes through here: Ctrl+V, Shift+Insert, the menu's Paste, words dragged in
  void insertFromMimeData(const QMimeData *data) override {
    if (!offerPaste(idOf(this), data)) QPlainTextEdit::insertFromMimeData(data);
  }

  bool event(QEvent *e) override {
    if (e->type() == QEvent::Enter || e->type() == QEvent::Leave) {
      over = e->type() == QEvent::Enter;
      reveal();
    } else if (e->type() == QEvent::FontChange) {
      const bool r = QPlainTextEdit::event(e);
      tellHeight();   // (laid out again in its new face)
      return r;
    } else if (e->type() == QEvent::Hide) {
      over = false;
      lingering.stop();
      reveal();
    }
    return QPlainTextEdit::event(e);
  }

  void resizeEvent(QResizeEvent *e) override {
    QPlainTextEdit::resizeEvent(e);
    thin->setGeometry(width() - EuiThinBar::Width, 0, EuiThinBar::Width, height());
    // (wrapped again: told once the resize is over, not from inside it, as it resizes the box again)
    if (e->size().width() != e->oldSize().width()) QTimer::singleShot(0, this, [this] { tellHeight(); });
  }

private:
  EuiThinBar *thin;
  QTimer lingering;   // the thin bar kept a moment after the words last scrolled
  bool over = false;
  double told = -1;   // its words' height as last told (tellHeight)

  bool overflows() const { return verticalScrollBar()->maximum() > verticalScrollBar()->minimum(); }

  // Qt's count of lines to scroll, put right where the words fit by their height
  void fit() {
    QScrollBar *bar = verticalScrollBar();
    if (bar->maximum() - bar->minimum() == 1 && fits()) {
      bar->setRange(0, 0);   // (heard here again, as nothing to scroll)
      return;
    }
    reveal();
  }

  bool fits() const {
    double words = 0;
    int lines = 0;
    for (QTextBlock b = document()->firstBlock(); b.isValid(); b = b.next())
      if (b.isVisible()) {
        words += document()->documentLayout()->blockBoundingRect(b).height();
        lines += std::max(1, b.lineCount());
      }
    return words <= viewport()->height() + 1.0 + std::min(double(lines), fontMetrics().lineSpacing() / 2.0);
  }

  // the thin bar shown where the words overflow, while they scroll or the pointer is over them
  void reveal() {
    const bool on = overflows() && (over || lingering.isActive());
    if (on) {
      thin->raise();
      thin->update();
    }
    if (thin->isVisible() != on) thin->setVisible(on);
  }
};

// ---- an editor's signals --------------------------------------------------------------------------------------

void selectionOf(QWidget *w, int &start, int &end, int &caret) {
  start = end = caret = 0;
  if (auto *e = qobject_cast<QLineEdit *>(w)) {
    caret = e->cursorPosition();
    if (e->hasSelectedText()) { start = e->selectionStart(); end = e->selectionEnd(); }
    else start = end = caret;
  } else if (auto *a = qobject_cast<QPlainTextEdit *>(w)) {
    QTextCursor c = a->textCursor();
    caret = c.position();
    start = c.selectionStart();
    end = c.selectionEnd();
  }
}

void wireEditor(uint64_t id, QWidget *w) {
  auto selected = [id, w] {
    int s, e, c;
    selectionOf(w, s, e, c);
    if (e > s) letWordsGo();   // words chosen in a field take the selection, as a browser's do
    emitEvent(id, EUI_SELECTION, s, e);
  };
  if (auto *e = qobject_cast<QLineEdit *>(w)) {
    QObject::connect(e, &QLineEdit::textChanged, [id](const QString &s) { emitEvent(id, EUI_VALUE_E, 0, 0, &s); });
    QObject::connect(e, &QLineEdit::returnPressed, [id] { emitEvent(id, EUI_ACTION, 0, 0); });
    QObject::connect(e, &QLineEdit::selectionChanged, selected);
    QObject::connect(e, &QLineEdit::cursorPositionChanged, selected);
  } else if (auto *a = qobject_cast<QPlainTextEdit *>(w)) {
    QObject::connect(a, &QPlainTextEdit::textChanged, [id, a] { QString s = a->toPlainText(); emitEvent(id, EUI_VALUE_E, 0, 0, &s); });
    QObject::connect(a, &QPlainTextEdit::selectionChanged, selected);
    QObject::connect(a, &QPlainTextEdit::cursorPositionChanged, selected);
  }
}

}  // namespace

Node *node(uint64_t id) { return id >= 1 && id <= nodes.size() ? nodes[id - 1] : nullptr; }

// what the quick renderer's guest `id` left of the turns handed to it (everyui_qt_web.cpp's `wheelSaid`): on to what its
// embed is in from the last turn's place, as raster's guest hands back what its page could not scroll (`guestWheel`)
void guestLeft(uint64_t id, double dx, double dy) {
  Node *n = node(id);
  if (!input || !n || !n->widget || !input->turns.contains(id)) return;
  // in whole pixels, as a turn's are, what is under one kept for what the page leaves next
  QPointF &carried = input->guestCarried[id];
  const QPointF want(-dx + carried.x(), -dy + carried.y());
  const QPoint pixels(int(std::lround(want.x())), int(std::lround(want.y())));
  carried = want - QPointF(pixels);
  if (pixels.isNull()) return;
  const Input::Turn t = input->turns.value(id);
  QWheelEvent left(t.at, t.global, pixels, pixels, Qt::NoButton, t.modifiers, Qt::ScrollUpdate, false,
                   Qt::MouseEventSynthesizedBySystem);
  input->wheel(n->widget, &left);
}

QPointF guestTurnAt(uint64_t id) {
  return input ? input->turns.value(id).at : QPointF();
}

int emitAnswer(uint64_t n, int event, double a, double b, const QString *text) {
  if (!callback) return 0;
  looks++;
  if (text) {
    QByteArray u = text->toUtf8();
    return callback(n, event, a, b, u.constData());
  }
  return callback(n, event, a, b, nullptr);
}

bool emitEvent(uint64_t n, int event, double a, double b, const QString *text) {
  return emitAnswer(n, event, a, b, text) != 0;
}

QColor parseColor(const QString &s) {
  QString h = s.trimmed();
  if (h.startsWith('#')) h = h.mid(1);
  bool ok = false;
  uint v = h.toUInt(&ok, 16);
  if (!ok) return QColor();
  if (h.size() == 6) return QColor((v >> 16) & 255, (v >> 8) & 255, v & 255);
  if (h.size() == 8) return QColor((v >> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255);
  return QColor();
}

// the application, guarded from the threads that post to it while eui_run lets it go
std::mutex appGuard;

void onMain(std::function<void()> f) {
  if (app && QThread::currentThread() == app->thread()) {
    f();
    return;
  }
  std::lock_guard<std::mutex> held(appGuard);
  if (app) {
    postCount++;
    QMetaObject::invokeMethod(app, std::move(f), Qt::QueuedConnection);
  }
}

std::vector<std::function<void()>> quitting;

void onQuit(std::function<void()> f) { quitting.push_back(std::move(f)); }
std::mutex &gpuStarting() {
  static std::mutex held;
  return held;
}

// what hears a backdrop change (onBackdrop): none until the web guests' module asks
std::function<void()> backdropHeard;
void onBackdrop(std::function<void()> f) { backdropHeard = std::move(f); }
void backdropChanged() { if (backdropHeard) backdropHeard(); }

Media *media = nullptr;

bool isPlayer(const Node &n) { return n.kind == EUI_VIDEO || n.kind == EUI_AUDIO; }

// a source given a player where the build has none (no everyui-qt-media): it fails at once, as one that cannot play
void unplayable(uint64_t id) {
  QTimer::singleShot(0, app, [id] {
    QString error = "error";
    if (node(id)) emitEvent(id, EUI_MEDIA, 0, 0, &error);
  });
}

}  // namespace eui

using namespace eui;

// what the AT-SPI wrapper asks of the layer (everyui_qt_atspi.h)
QList<QPair<uint32_t, QObject *>> spiRelations(QObject *o) { return relationsOf(o); }
bool spiOwns(QObject *o) { return owned(o); }

// ---- the C ABI ----------------------------------------------------------------------------------------------------

extern "C" {

static QByteArray appId;   // eui_app_id: the desktop file's name, else the app's

void eui_app_id(const char *id) { appId = QByteArray(id ? id : ""); }

// eui_window_session: the compositor's session of the app's windows to resume ("" none), handed to Qt as it starts
static QByteArray sessionAsked;

// whether Qt is to start on Wayland, as its own choice of platform goes: QT_QPA_PLATFORM where it is set, else a Wayland
// display or session. Only then is it handed the session (`-session`), which on X11 would be the X session manager's
static bool waylandAhead() {
  const QByteArray asked = qgetenv("QT_QPA_PLATFORM");
  if (!asked.isEmpty()) return asked.startsWith("wayland");
  return qEnvironmentVariableIsSet("WAYLAND_DISPLAY") || qgetenv("XDG_SESSION_TYPE") == "wayland";
}

// eui_share_gl asked for raster's windows composed through the RHI (the app has embeds), set by eui_init once it knows
// raster draws (composedByRhi)
static bool rhiAsked = false;

// how the layer came up (eui_start_report): eui_init's whole time, its QApplication's, the renderer chosen, and the
// quick renderer's check and first window (quickStarted), in ms
static QString startReport;

// raster's windows composed through Qt's RHI from the first, where eui_share_gl asked it and raster draws: set before
// any widget's native window is made, as Qt reads QT_WIDGETS_RHI once, at the first (QBackingStoreRhiSupport). Not
// under quick: its windows are the scene graph's, and raster's widgets beside them are never on the screen, so the
// variable gave the undisplayed model's window (made as the quick window is: QuickInput) a GL surface and a QRhi of its
// own, a second GL context made on the drawing thread inside eui_init before the app's content was built (DESIGN.md:
// "The quick renderer's first window")
static void composedByRhi() {
  if (rhiAsked && qgetenv("QT_QPA_PLATFORM") != "offscreen" && !qEnvironmentVariableIsSet("QT_WIDGETS_RHI"))
    qputenv("QT_WIDGETS_RHI", "1");
}

// a window of the app's made, `width` by `height`, not yet shown: white under whatever the app draws, as the JavaFX
// desktop's scene is, whatever the desktop's own scheme
static Win *madeWindow(int32_t width, int32_t height) {
  Win *w = new Win;
  w->top = new EuiWindow;
  w->top->resize(width, height);
  w->top->setAttribute(Qt::WA_OpaquePaintEvent, false);
  QPalette ground = w->top->palette();
  ground.setColor(QPalette::Window, Qt::white);
  w->top->setPalette(ground);
  w->top->setAutoFillBackground(true);
  if (window && !window->windowTitle().isEmpty()) w->top->setWindowTitle(window->windowTitle());
  if (window && !window->windowIcon().isNull()) w->top->setWindowIcon(window->windowIcon());
  wins.push_back(w);
  accessibleAfresh(w->top);
  return w;
}

// Qt's main thread made the one the application is made on. Qt takes the first thread that made a QObject for it, and
// one of Qt's own libraries makes one as it is loaded (Qt Multimedia, a QLibrary), so where the program's first thread
// loaded it and another makes the application (the Scala Native specs; a JVM app would, had its first thread loaded it),
// Qt 6.12.1 waited for good as the application was made under X11, for its main thread to hand on an event. Forgotten,
// Qt takes the application's thread. Only where another thread was taken: a program that draws on its first is left as
// it is, as is a Qt with no such thread kept (neither found).
static void takeMainThread() {
#if defined(__linux__)
  using Kept = std::atomic<void *>;
  auto *id = static_cast<Kept *>(dlsym(RTLD_DEFAULT, "_ZN23QCoreApplicationPrivate15theMainThreadIdE"));
  auto *thread = static_cast<Kept *>(dlsym(RTLD_DEFAULT, "_ZN23QCoreApplicationPrivate13theMainThreadE"));
  if (!id || !thread || !id->load() || id->load() == QThread::currentThreadId()) return;
  thread->store(nullptr);
  id->store(nullptr);
#endif
}

// A write to a socket or a pipe whose reader has gone (a program started that has ended) fails and says so, as it does on
// the JVM, which hears SIGPIPE itself; left to the system it ends the program. Heard by a handler rather than ignored:
// ignored, it would be in every program started from here too.
static void pipesHeard() {
#if !defined(_WIN32)
  struct sigaction now{};
  if (sigaction(SIGPIPE, nullptr, &now) != 0 || (now.sa_flags & SA_SIGINFO) || now.sa_handler != SIG_DFL) return;
  struct sigaction heard{};
  heard.sa_handler = [](int) {};
  heard.sa_flags = SA_RESTART;
  sigaction(SIGPIPE, &heard, nullptr);
#endif
}

int32_t eui_init(const char *name, int32_t width, int32_t height, eui_event_fn cb) {
  pipesHeard();
  static int argc = 1;
  static QByteArray title = QByteArray(name && *name ? name : "everyui");
  // the id as the program's name: X11's WM_CLASS is made of it, and Wayland's app_id of the desktop file's name
  static QByteArray argv0 = appId.isEmpty() ? title : appId;
  // and on Wayland the compositor's session to resume (eui_window_session), as Qt's `-session` names it: Qt asks for it
  // as it starts (reason session_restore), and for a new one where none is named (reason launch). Not an id with `_` in
  // it, which Qt takes as an X session's id and key
  static QByteArray sessionFlag = "-session";
  static QByteArray sessionId = sessionAsked;
  static char *argv[] = {argv0.data(), nullptr, nullptr, nullptr};
  if (!sessionId.isEmpty() && !sessionId.contains('_') && waylandAhead()) {
    argv[1] = sessionFlag.data();
    argv[2] = sessionId.data();
    argc = 3;
  }
  const double began = nowMs();
  QApplication::setDesktopFileName(QString::fromUtf8(argv0));
  takeMainThread();
  app = new QApplication(argc, argv);
  const double appUp = nowMs();
  euiWatchDisplay();   // (the window system going away: everyui_display.cpp)
  QApplication::setApplicationName(QString::fromUtf8(argv0));
  QApplication::setApplicationDisplayName(QString::fromUtf8(title));
  callback = cb;
  QAccessible::installFactory(accessibleFactory);
  spiStart();
  // the app ends as its last window closes, unless something keeps it going (`closed`), and not by Qt's own count
  QApplication::setQuitOnLastWindowClosed(false);
  // nothing in Qt's pixmap cache: what a style draws through it (a menu, a dialog, an icon) started its housekeeping
  // timer, every 30 s and then every 10 until the cache was empty, minutes of it, which woke a window left alone
  // (QtIdleSpec saw `timer QPMCache`). Every pixmap costs at least a kilobyte, so with no room none is kept and the timer
  // never starts; EveryUI draws its own looks, and what a style draws is drawn again, as it is the first time.
  QPixmapCache::setCacheLimit(0);
  window = madeWindow(width, height)->top;
  limbo = new QWidget;
  input = new Input;
  app->installEventFilter(input);
  ticks = new Ticks;
  // the renderer (DESIGN.md: "The Qt layer's two renderers"): Qt Quick's items drawn on the GPU, the default from
  // 0.1.80, raster's widgets kept undisplayed beside them as the model of input; or raster's widgets, the fallback, asked
  // for by EVERYUI_QT_RENDERER=raster or taken where Qt Quick cannot draw (quickView, QuickView: said once on stderr)
  const QByteArray renderer = qgetenv("EVERYUI_QT_RENDERER");
  if (!renderer.isEmpty() && renderer != "raster" && renderer != "quick")
    fprintf(stderr, "[everyui] EVERYUI_QT_RENDERER=%s is no renderer (quick, raster): quick, the default, draws\n",
            renderer.constData());
  if (renderer != "raster") view = wins[0]->view = quickView(window, &wins[0]->surface);
  if (view) surface = wins[0]->surface;
  if (!view) {
    composedByRhi();
    surface = rasterSurface();
  }
#if QT_VERSION >= QT_VERSION_CHECK(6, 5, 0)
  QObject::connect(QGuiApplication::styleHints(), &QStyleHints::colorSchemeChanged, [] { tellScheme(); });
#endif
  const double up = nowMs();
  startReport = QString("init %1 app %2 renderer %3 rhi %4").arg(qRound(up - began)).arg(qRound(appUp - began))
                    .arg(view ? "quick" : "raster").arg(qEnvironmentVariableIntValue("QT_WIDGETS_RHI"));
  if (renderer != "raster") startReport += " " + quickStarted();
  return 0;
}

// Whether the face `id` (just added from `path`) is one of colour glyphs this Qt draws as nothing: a face whose colour
// is COLRv1's alone (its COLR table's version 1; no CBDT, sbix or SVG beside it), which Qt draws where its FreeType has
// COLRv1's paints and leaves blank where it has not: measured, Noto Color Emoji's COLRv1 build draws on Arch's Qt 6.12.0
// and as nothing on the bundle's 6.12.1 and on Ubuntu 24.04's 6.4.2, where its CBDT build draws on all three. One of its
// characters is drawn once to see, in the face alone.
static bool drawsBlank(int id, const QString &path) {
  QRawFont raw(path, 48);
  if (!raw.isValid()) return false;
  const QByteArray colr = raw.fontTable("COLR");
  if (colr.size() < 2 || ((uchar(colr[0]) << 8) | uchar(colr[1])) < 1) return false;
  if (!raw.fontTable("CBDT").isEmpty() || !raw.fontTable("sbix").isEmpty() || !raw.fontTable("SVG ").isEmpty())
    return false;
  QString sample;
  for (char32_t c : {U'\U0001F600', U'❤', U'\U0001F44D', U'A'})
    if (raw.supportsCharacter(uint(c))) {
      sample = QString::fromUcs4(&c, 1);
      break;
    }
  const QStringList families = QFontDatabase::applicationFontFamilies(id);
  if (sample.isEmpty() || families.isEmpty()) return false;
  QFont face(families.first());
  face.setPixelSize(48);
  face.setStyleStrategy(QFont::NoFontMerging);
  QImage img(64, 64, QImage::Format_ARGB32_Premultiplied);
  img.fill(Qt::transparent);
  QPainter p(&img);
  p.setFont(face);
  p.setPen(Qt::black);
  p.drawText(QRect(0, 0, 64, 64), Qt::AlignCenter, sample);
  p.end();
  for (int y = 0; y < img.height(); y++)
    for (int x = 0; x < img.width(); x++)
      if (qAlpha(img.pixel(x, y))) return false;
  return true;
}

int32_t eui_load_font(const char *path) {
  looks++;
  weightsChosen.clear();
  joinersChosen.clear();
  const int id = QFontDatabase::addApplicationFont(str(path));
  // a face this Qt would draw blank left out, so what it would have hidden (the system's colour emoji, a face of the
  // same family) draws in its place
  if (id >= 0 && drawsBlank(id, str(path))) {
    QFontDatabase::removeApplicationFont(id);
    fprintf(stderr, "[everyui] %s is a COLRv1 face, which Qt %s draws as nothing: left out\n", path, qVersion());
    return 2;
  }
  eachView([](View *v) { v->all(); });
  return id >= 0 ? 0 : 1;
}

static void ended();

int32_t eui_run() {
  // every window made before the loop shown, but one hidden before it ran (a tray's), which is made and never shown
  for (Win *w : std::vector<Win *>(wins)) {
    if (w->closed) continue;
    if (Node *r = node(w->root)) {
      r->widget->setFocusPolicy(Qt::ClickFocus);
      // (not from a field the program focused before its window was shown: it was left without the caret, and what was
      // typed went nowhere, while the focus layer had it focused)
      if (!w->top->focusWidget()) r->widget->setFocus();
    }
    if (w->view) {   // the quick renderer's window, shown through its surface
      if (!w->startHidden) w->surface->show(w->maximize ? 4 : 1);
      else w->surface->native();
      continue;
    }
    if (w->startHidden) w->top->winId();
    else if (w->maximize) w->top->showMaximized();
    else w->top->show();
    w->top->windowHandle()->installEventFilter(ticks);
  }
  euiLoopStarts();
  const int code = QApplication::exec();
  euiDisplayCheck();   // (ended by its X server going away: the process ends here, nothing of Qt's let go)
  euiLoopOver();
  ended();
  euiLoopLetGo();
  return code;
}

// The loop over, or the program ending without it (eui_end): what the modules hold of Qt let go of first (a web engine's
// views and pages, the players and what they play through), then the widgets, then the application, whose end stops
// what it started (WebEngine's threads, Qt Multimedia's), so none of them runs on into the process's exit, as one did
// now and then (a GPU thread calling into a GL already torn down; Qt Multimedia let go by C++'s own teardown at the exit,
// after what it reaches had gone). The program hears nothing of it.
static void ended() {
  eui_audit(0);   // (the audit's hook taken away before anything it hears of is let go, the application last)
  callback = nullptr;
  for (auto &f : quitting) f();
  quitting.clear();
  for (Win *w : wins) {   // (the quick renderer's windows and items, before the nodes' widgets)
    delete w->view;
    delete w->surface;
    w->view = nullptr;
    w->surface = nullptr;
  }
  qDeleteAll(popupViews);   // (and the popups')
  qDeleteAll(popupSurfaces);
  popupViews.clear();
  popupSurfaces.clear();
  if (!view) delete surface;   // (raster's)
  view = nullptr;
  surface = nullptr;
  for (Win *w : wins) {
    delete w->top;
    delete w;
  }
  wins.clear();
  window = nullptr;
  root = 0;
  delete limbo;
  limbo = nullptr;
  QApplication *ending;
  {
    std::lock_guard<std::mutex> held(appGuard);
    ending = app;
    app = nullptr;
  }
  delete ending;
}

void eui_end() {
  if (app && QThread::currentThread() == app->thread() && QThread::currentThread()->loopLevel() == 0) ended();
}

}  // extern "C"

// Qt's thread while Qt is up, which the program's exit asks for (everyui_exit.cpp: the exit and the layer apart)
QThread *eui::euiQtThread() {
  std::lock_guard<std::mutex> held(appGuard);
  return app ? app->thread() : nullptr;
}

extern "C" {

void eui_quit() { onMain([] { QApplication::quit(); }); }

// the loop ended with `code`, as Qt ends it where its platform fails (QtDisplaySpec)
void eui_test_exit(int32_t code) { onMain([code] { QApplication::exit(code); }); }

void eui_test_display_lost() { euiTestDisplayLost(); }

// and the windows composed through Qt's RHI (OpenGL) from the first: a web view draws its picture into the window that
// way, and a window shown with plain raster pixels was destroyed and made again as the first view came (Qt changes a
// native window's surface only so), on the screen a window that closed and opened again, as WebEngine started. Its
// library and the engine still load with the first embed; only the window's surface is chosen before it is shown. Not
// on Qt's offscreen platform (the specs, the smoke walks), which draws to no screen, nor where the person chose
// (QT_WIDGETS_RHI set). A frame composed so is swapped without waiting for the screen (a swap interval of 0, as every
// GL surface's default, `eui_test_swap_interval`): with Qt's default of 1, each swap held the drawing thread until the
// compositor's next frame (Qt on Wayland waits for its frame callback before the swap), so a window with a spinner
// turning spent most of each second blocked in its paints (Voidcraft: 795 to 955 ms a second "painting" at 16 to 24
// frames, its own work waiting behind them). Frames are paced as before: by the motions' clock, and on Wayland by the
// compositor's frame callbacks, which the window's update requests wait for whatever the swap does. The RHI is asked
// for here and set by eui_init where raster draws (composedByRhi): the quick renderer's windows need none of it
void eui_share_gl() {
  QCoreApplication::setAttribute(Qt::AA_ShareOpenGLContexts);
  rhiAsked = true;
  QSurfaceFormat f = QSurfaceFormat::defaultFormat();
  f.setSwapInterval(0);
  QSurfaceFormat::setDefaultFormat(f);
}

// the swap interval the window's surface asks for (QtAirspaceSpec: 0 where it is composed through the RHI)
int32_t eui_test_swap_interval() {
  return window && window->windowHandle() ? window->windowHandle()->requestedFormat().swapInterval() : -1;
}

// whether Qt's pixmap cache keeps what a style puts in it (QtIdleSpec: never, so its housekeeping timer never starts)
int32_t eui_test_pixmap_cache() {
  QPixmap one(1, 1);
  one.fill(Qt::black);
  const bool kept = QPixmapCache::insert(QStringLiteral("eui-test-pixmap-cache"), one);
  QPixmapCache::remove(QStringLiteral("eui-test-pixmap-cache"));
  return kept ? 1 : 0;
}

void eui_window(uint64_t win, int32_t width, int32_t height, int32_t shown) {
  looks++;
  Win *w = winOf(win);
  if (!w || w->closed) return;
  QWidget *top = w->top;
  if (w->view) {   // the quick renderer's window: shown through its surface, raster's kept undisplayed
    if (width > 0 && height > 0) w->surface->resize(width, height);
    if (shown == 0) w->startHidden = true;
    if (shown == 3) w->leaving = true;
    if (shown == 5) {
      if (QWindow *h = w->surface->native()) h->showMinimized();
      return;
    }
    if (shown == 1 && w->maximize) w->surface->show(4);
    else if (shown >= 0) w->surface->show(shown == 4 ? 3 : shown);
    return;
  }
  if (width > 0 && height > 0) top->resize(width, height);
  if (shown == 0) {
    w->startHidden = true;
    top->hide();
  }
  else if (shown == 1) {
    if (w->maximize) top->showMaximized();
    else top->show();
    top->windowHandle()->installEventFilter(ticks);
  }
  else if (shown == 2) {
    top->showNormal();
    top->raise();
    top->activateWindow();
  }
  else if (shown == 3) {   // closed, as a close the program held and then let go
    w->leaving = true;
    top->close();
  }
  else if (shown == 4) top->close();   // closed as its close button closes it: the program asked first
  else if (shown == 5) top->showMinimized();
}

void eui_window_place(uint64_t win, int32_t x, int32_t y) {
  Win *w = winOf(win);
  if (!w) return;
  if (w->view) w->surface->move(x, y);
  else w->top->move(x, y);
}

void eui_window_geometry(uint64_t win, int32_t *out) {
  Win *w = winOf(win);
  if (!w) {
    for (int i = 0; i < 5; i++) out[i] = 0;
    return;
  }
  Surface *quick = w->surface;
  QRect frame = quick ? quick->frame() : w->top->frameGeometry();
  QSize size = quick ? quick->size() : w->top->size();
  out[0] = frame.x();
  out[1] = frame.y();
  out[2] = size.width();
  out[3] = size.height();
  out[4] = (quick ? quick->visible() : w->top->isVisible()) ? 1 : 0;
}

int32_t eui_window_open(uint64_t root, int32_t width, int32_t height) {
  looks++;
  Node *n = node(root);
  if (!n || n->top) return 1;
  Win *w = madeWindow(width, height);
  w->root = root;
  n->top = true;
  if (n->parent) eui_remove(root);
  n->widget->setParent(w->top);
  n->widget->setGeometry(0, 0, w->top->width(), w->top->height());
  n->widget->setFocusPolicy(Qt::ClickFocus);
  n->widget->show();
  // drawn by the quick renderer where it draws, as the first is (DESIGN.md: "Several windows in one runtime")
  if (view) {
    w->view = quickView(w->top, &w->surface);
    if (w->view) w->view->rooted(root);
  }
  refirst();
  return 0;
}

uint64_t eui_window_of(uint64_t node) {
  Win *w = winOf(node);
  return w && node ? w->root : 0;
}

void eui_window_facts(uint64_t win, double *out) {
  Win *w = winOf(win);
  QWidget *top = w ? w->top : nullptr;
  if (Surface *q = w ? w->surface : nullptr) {   // the quick renderer's window: its own
    QWindow *n = q->native();
    QScreen *s = q->screen() ? q->screen() : QGuiApplication::primaryScreen();
    out[0] = q->ratio();
    out[1] = q->active() ? 1 : 0;
    out[2] = s ? s->refreshRate() : 60.0;
    out[3] = n && (n->windowStates() & Qt::WindowMinimized) ? 1 : 0;
    out[4] = q->visible() ? 1 : 0;
    return;
  }
  QScreen *s = top && top->screen() ? top->screen() : QGuiApplication::primaryScreen();
  out[0] = top ? top->devicePixelRatioF() : 1.0;
  out[1] = top && top->isActiveWindow() ? 1 : 0;
  out[2] = s ? s->refreshRate() : 60.0;
  out[3] = top && top->isMinimized() ? 1 : 0;
  out[4] = top && top->isVisible() ? 1 : 0;
}

uint64_t eui_node_new(int32_t kind) {
  asked();
  Node *n = new Node;
  n->kind = kind;
  uint64_t id = nodes.size() + 1;
  switch (kind) {
    case EUI_TEXT: n->widget = new EuiText(limbo); break;
    case EUI_IMAGE: n->widget = new EuiImage(limbo); break;
    case EUI_FIELD:
    case EUI_SECRET: {
      auto *e = new EuiLine(limbo);
      e->setFrame(false);
      e->setStyleSheet("QLineEdit { background: transparent; border: none; padding: 0; margin: 0; }");
      e->setTextMargins(0, 0, 0, 0);
      if (kind == EUI_SECRET) e->setEchoMode(QLineEdit::Password);
      n->widget = e;
      break;
    }
    case EUI_AREA: {
      auto *a = new EuiArea(limbo);
      a->setFrameShape(QFrame::NoFrame);
      a->setStyleSheet("QPlainTextEdit { background: transparent; border: none; padding: 0; margin: 0; }");
      a->document()->setDocumentMargin(0);
      a->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
      a->viewport()->setMouseTracking(true);
      n->widget = a;
      break;
    }
    case EUI_VIDEO:
    case EUI_AUDIO:   // a box where the build has no players
      n->widget = media ? media->player(id, kind == EUI_VIDEO) : new EuiBox(limbo);
      n->widget->setParent(limbo);
      break;
    default: n->widget = new EuiBox(limbo); break;
  }
  n->widget->setMouseTracking(true);
  if (!isEditor(kind)) n->widget->setFocusPolicy(Qt::NoFocus);
  nodes.push_back(n);
  n->widget->setProperty("eui", QVariant::fromValue<qulonglong>(id));
  accessibleAfresh(n->widget);
  live++;
  if (isEditor(kind)) wireEditor(id, n->widget);
  return id;
}

void eui_set_root(uint64_t id) {
  count(0);
  Win *w = winOf(0);
  if (!w) return;
  if (Node *was = node(w->root)) was->top = false;
  w->root = id;
  if (Node *n = node(id)) {
    n->top = true;
    n->widget->setParent(w->top);
    n->widget->setGeometry(0, 0, w->top->width(), w->top->height());
    n->widget->show();
  }
  if (w->view) w->view->rooted(id);
  refirst();
}

void eui_remove(uint64_t child) {
  count(child);
  Node *c = node(child);
  if (!c || !c->parent) return;
  if (Node *p = node(c->parent)) {
    auto &k = p->children;
    k.erase(std::remove(k.begin(), k.end(), child), k.end());
    if (c->shadow.on || c->ring.isValid()) p->widget->update();
  }
  uint64_t was = c->parent;
  c->parent = 0;
  c->widget->setParent(limbo);
  if (Node *p = node(was); p && !p->top && p->kind == EUI_BOX && !p->clip) place(was);
  relook(was);
  motionsLater();
}

void eui_insert(uint64_t parent, uint64_t child, int32_t index) {
  count(parent);
  const bool back = !inWindow(child);   // (made, or changed out of any view's hearing: View::inserted)
  eui_remove(child);
  Node *p = node(parent), *c = node(child);
  if (!p || !c) {   // (one let go, or never made: nothing is drawn of it, and it is said, a few times at most)
    static int said = 0;
    if (said < 5) {
      said++;
      fprintf(stderr, "[everyui] node %llu was not put in node %llu: the %s was let go of\n", (unsigned long long)child,
              (unsigned long long)parent, p ? "child" : "parent");
    }
    return;
  }
  size_t len = p->children.size();
  size_t at = index < 0 || size_t(index) >= len ? len : size_t(index);
  c->widget->setParent(p->widget);
  if (at < len) c->widget->stackUnder(node(p->children[at])->widget);
  p->children.insert(p->children.begin() + at, child);
  c->parent = parent;
  if (rotationOf(*c) != 0) cutAround(child);
  place(child);
  applyVisible(child);
  motionsLater();
  if (p->children.size() == 1) applyEffect(parent);   // no longer a leaf
  else relook(parent);
  backdropChanged();
  if (View *v = view ? viewOf(child) : nullptr) v->inserted(child, back);
  wordPicturesStale(child);
}

void eui_append(uint64_t parent, uint64_t child) { eui_insert(parent, child, -1); }

// let go: taken from its parent, its children left waiting (each is let go on its own), its widget deleted
void eui_node_free(uint64_t id) {
  Node *n = node(id);
  if (!n) return;
  wordsFreed(id);
  wordPicturesFreed(id);
  eui_remove(id);
  for (uint64_t cid : n->children)
    if (Node *c = node(cid)) {
      c->parent = 0;
      c->widget->setParent(limbo);
    }
  turned.remove(id);
  stopMotion(id);
  n->listens = 0;   // (its picture going is told to nobody)
  filmOf(id, QString(), false, QByteArray());
  if (media && isPlayer(*n)) media->free(*n);
  semantics.remove(id);
  for (QHash<uint64_t, uint64_t> *related : {&labelsOf, &describersOf}) {
    related->remove(id);
    related->removeIf([id](const QHash<uint64_t, uint64_t>::iterator &i) { return i.value() == id; });
  }
  eachView([id](View *v) { v->freed(id); });   // (every window's: one it was in before may hold an item for it)
  popupGone(id);
  if (n->readerHidden) hiddenCount--;
  n->widget->setProperty("eui", QVariant());
  n->widget->hide();
  n->widget->deleteLater();
  delete n;
  nodes[id - 1] = nullptr;
  live--;
}

void eui_set_f64(uint64_t id, int32_t prop, double v) {
  count(id);
  if (id == 0 && prop == EUI_SCALE) {   // the size the app is drawn at: every node placed, sized and its words laid out again
    zoom = v > 0 ? v : 1;
    for (size_t i = 1; i <= nodes.size(); i++)
      if (Node *k = node(i)) {
        k->shadowImage = QImage();
        restyle(i);
        place(i);
        k->widget->update();
      }
    eachView([](View *v) { v->all(); });
    return;
  }
  Node *n = node(id);
  if (!n || (media && media->setF64(*n, prop, v))) return;
  switch (prop) {
    case EUI_X: if (n->x != v) { n->x = v; place(id); } break;
    case EUI_Y: if (n->y != v) { n->y = v; place(id); } break;
    case EUI_ROTATION: if (n->rotation != v) { n->rotation = v; applyEffect(id); } break;
    case EUI_SCALE: if (n->scale != v) { n->scale = v; applyEffect(id); } break;
    case EUI_WIDTH: if (n->w != v) { n->w = v; place(id); n->widget->update(); } break;
    case EUI_HEIGHT: if (n->h != v) { n->h = v; place(id); n->widget->update(); } break;
    case EUI_OPACITY: if (n->opacity != v) { n->opacity = v; applyEffect(id); } break;
    case EUI_BLUR: if (n->blur != v) { n->blur = v; applyEffect(id); } break;
    case EUI_DARKEN: if (n->darken != v) { n->darken = v; applyEffect(id); } break;
    case EUI_RADIUS:
      n->radius = v;
      n->shadowImage = QImage();
      if (n->clip) applyEffect(id);   // what it holds cut to its corners, or no longer
      else n->widget->update();
      break;
    case EUI_BORDER_WIDTH: n->borderWidth = v; n->widget->update(); relook(id); break;
    case EUI_WRAP_LIMIT: n->wrapLimit = v; place(id); break;
    case EUI_FONT_SIZE: if (n->size != v) { n->size = v; restyle(id); } break;
    case EUI_LINE_HEIGHT: if (n->lineHeight != v) { n->lineHeight = v; restyle(id); } break;
    case EUI_BASELINE: if (n->baseline != v) { n->baseline = v; restyle(id); } break;
    case EUI_LETTER_SPACING: if (n->letterSpacing != v) { n->letterSpacing = v; restyle(id); } break;
    default: break;
  }
}

// a node's face at once: its family, weight, size (where above 0) and slant, and its line's height and baseline, laid
// out again once where any changed, where set one by one each laid its words out again in a face it then left
void eui_set_font(uint64_t id, const char *family, int32_t weight, double size, int32_t italic, double line_height,
                  double baseline) {
  count(id);
  Node *n = node(id);
  if (!n) return;
  const QString f = str(family);
  bool changed = false;
  auto set = [&changed](auto &field, auto value) {
    if (field != value) {
      field = value;
      changed = true;
    }
  };
  set(n->family, f);
  set(n->weight, int(weight));
  if (size > 0) set(n->size, size);
  set(n->italic, italic != 0);
  set(n->lineHeight, line_height);
  set(n->baseline, baseline);
  if (changed) restyle(id);
}

void eui_set_i32(uint64_t id, int32_t prop, int32_t v) {
  if (prop == EUI_IMAGE_PLAYING) {   // (nothing drawn is changed by it: a still picture costs nothing for it)
    asked();
    if (Node *k = node(id); k && k->playing != (v != 0)) {
      k->playing = v != 0;
      if (films.contains(id)) refreshFilms();
      else if (k->kind == EUI_TEXT) wordPicturesStale(id);
    }
    return;
  }
  count(id);
  Node *n = node(id);
  if (!n || (media && media->setI32(*n, prop, v))) return;
  switch (prop) {
    case EUI_VISIBLE: n->visible = v != 0; applyVisible(id); relook(n->parent); refreshMotions(); break;
    case EUI_CLIP:
      n->clip = v != 0;
      if (n->clip)   // cut at its exact edges where something small it holds is turned already (cutAround)
        for (uint64_t c : n->children) if (Node *k = node(c); k && rotationOf(*k) != 0 && small(*k)) n->cutsExactly = true;
      place(id);
      applyEffect(id);
      break;
    case EUI_WRAP:
      n->wrap = v != 0;
      n->wrappedAt = -1;
      n->cutAt = -2;
      if (n->kind == EUI_TEXT) static_cast<EuiText *>(n->widget)->stale = true;
      if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) {
        a->setLineWrapMode(n->wrap ? QPlainTextEdit::WidgetWidth : QPlainTextEdit::NoWrap);
        a->setHorizontalScrollBarPolicy(n->wrap ? Qt::ScrollBarAlwaysOff : Qt::ScrollBarAsNeeded);
      }
      place(id);
      break;
    case EUI_IMAGE_SMOOTH:
      if (n->kind == EUI_IMAGE && n->smooth != (v != 0)) {
        n->smooth = v != 0;
        n->widget->update();
      }
      break;
    case EUI_FONT_WEIGHT: if (n->weight != v) { n->weight = v; restyle(id); } break;
    case EUI_ITALIC: if (n->italic != (v != 0)) { n->italic = v != 0; restyle(id); } break;
    case EUI_TAB_SIZE: if (n->tabSize != v) { n->tabSize = v; restyle(id); } break;
    case EUI_HEADING_LEVEL: n->headingLevel = v; break;
    case EUI_GUEST_GROUND:   // (whether its guest is seen through is settled again, as for its ground)
      if (n->guestGround != (v != 0)) {
        n->guestGround = v != 0;
        backdropChanged();
      }
      break;
    case EUI_READER_HIDDEN:
      if (n->readerHidden != (v != 0)) {
        n->readerHidden = v != 0;
        hiddenCount += n->readerHidden ? 1 : -1;
        // the reader told: it is shown or not, and what holds it says its children again
        if (QAccessible::isActive()) {
          QAccessibleEvent shown(n->widget, n->readerHidden ? QAccessible::ObjectHide : QAccessible::ObjectShow);
          QAccessible::updateAccessibility(&shown);
          if (Node *p = node(n->parent)) {
            QAccessibleEvent kids(p->widget, QAccessible::ObjectReorder);
            QAccessible::updateAccessibility(&kids);
          }
        }
      }
      break;
    case EUI_SELECTABLE:
      n->selectable = v != 0;
      if (words.anchor.node) relight();
      break;
    case EUI_WORDS:   // every word under it selected, from its first words' start to its last's end; or none
      if (!v) letWordsGo();
      else {
        std::vector<uint64_t> under;
        wordsUnder(id, selectability(n->parent), under);
        if (under.empty()) letWordsGo();
        else {
          words.anchor = {under.front(), 0};
          words.focus = {under.back(), int(laidText(under.back()).size())};
          words.unit = 0;
          words.dragging = false;
          relight();
        }
      }
      break;
    case EUI_READ_ONLY:
      if (auto *e = qobject_cast<QLineEdit *>(n->widget)) e->setReadOnly(v != 0);
      if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) a->setReadOnly(v != 0);
      break;
    case EUI_CONTAINED: n->contained = v != 0; break;
    case EUI_DISABLED: if (isEditor(n->kind)) n->widget->setEnabled(v == 0); break;
    case EUI_CARET: eui_select(id, v, v); break;
    case EUI_PASS:   // 1 the pointer goes through it and all it holds; 2 only where none of what it holds is
      n->widget->setAttribute(Qt::WA_TransparentForMouseEvents, v == 1);
      n->widget->setProperty("euiBetween", v == 2);
      break;
    default: break;
  }
}

void eui_set_str(uint64_t id, int32_t prop, const char *s) {
  count(id);
  QString text = str(s);
  if (prop == EUI_TITLE) {   // the title of the window `id` is in (0: the first)
    if (Win *w = winOf(id)) {
      w->top->setWindowTitle(text);
      if (w->surface) w->surface->title(text);
    }
    return;
  }
  if (id == 0 && prop == EUI_DIRECTION) {   // the window's reading direction, which words and fields follow
    QGuiApplication::setLayoutDirection(text == "rtl" ? Qt::RightToLeft : Qt::LeftToRight);
    for (size_t i = 1; i <= nodes.size(); i++) if (node(i)) restyle(i);
    eachView([](View *v) { v->all(); });
    return;
  }
  if (prop == EUI_ICON) {   // the app's, every window's
    QIcon icon = images.object(text) ? QIcon(QPixmap::fromImage(*images.object(text))) : QIcon(text);
    QApplication::setWindowIcon(icon);
    for (Win *w : wins) w->top->setWindowIcon(icon);
    for (Win *w : wins)
      if (w->surface) w->surface->icon(icon);
    return;
  }
  Node *n = node(id);
  if (!n || (media && media->setStr(*n, prop, text))) return;
  if (!media && isPlayer(*n) && prop == EUI_MEDIA_SOURCE) {
    if (!text.isEmpty()) unplayable(id);
    return;
  }
  switch (prop) {
    case EUI_CUT: {   // "<width> <lines> <end|start|middle>", "" for none: cut by the layer as the words are drawn (cutOf)
      const QStringList p = text.split(QChar(' '), Qt::SkipEmptyParts);
      const double width = p.size() > 0 ? p[0].toDouble() : 0;
      const int lines = p.size() > 1 ? p[1].toInt() : 0;
      const int side = p.size() > 2 && p[2] == "start" ? 1 : p.size() > 2 && p[2] == "middle" ? 2 : 0;
      if (n->kind == EUI_TEXT && (width != n->cutWidth || lines != n->cutLines || side != n->cutSide)) {
        n->cutWidth = width;
        n->cutLines = lines;
        n->cutSide = side;
        n->cutAt = -2;
        static_cast<EuiText *>(n->widget)->stale = true;
        n->widget->update();
        place(id);
        wordsTouched(id);
      }
      break;
    }
    case EUI_TEXT_P:
    case EUI_VALUE:
      if (n->kind == EUI_TEXT) {
        if (n->text != text || !n->runs.empty()) { n->text = text; n->runs.clear(); restyle(id); }
      } else if (auto *e = qobject_cast<QLineEdit *>(n->widget)) {
        if (e->text() != text) e->setText(text);
      } else if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) {
        if (a->toPlainText() != text) a->setPlainText(text);
      }
      break;
    case EUI_COLOR: {   // (drawn again; its words' size is the same, so they are not laid out again to measure them)
      const QColor c = parseColor(text);
      if (c != n->color) {
        n->color = c;
        recolor(id);
      }
      break;
    }
    case EUI_FONT_FAMILY: if (n->family != text) { n->family = text; restyle(id); } break;
    case EUI_BACKGROUND: n->background = parseColor(text); n->widget->update(); relook(id); backdropChanged(); break;
    case EUI_GRADIENT: n->gradient = parsePaint(text); n->widget->update(); relook(id); backdropChanged(); break;
    case EUI_TEXT_GRADIENT: n->textGradient = parsePaint(text); n->widget->update(); break;
    case EUI_BORDER_COLOR: n->borderColor = parseColor(text); n->widget->update(); relook(id); break;
    case EUI_SHADOW:
      n->shadow = parseShadow(text);
      n->shadowImage = QImage();
      if (Node *p = node(n->parent)) p->widget->update();
      relook(n->parent);
      break;
    case EUI_TEXT_SHADOW: n->textShadow = parseShadow(text); restyle(id); break;
    case EUI_TEXT_OUTLINE: {   // "width #hex"
      QStringList p = text.split(' ', Qt::SkipEmptyParts);
      n->outlineWidth = p.size() == 2 ? p[0].toDouble() : 0;
      n->outline = p.size() == 2 ? parseColor(p[1]) : QColor();
      n->widget->update();
      break;
    }
    case EUI_FOCUS_RING: {   // "#hex radius width offset" (a width or offset below 0 is Qt's own)
      QStringList p = text.split(' ', Qt::SkipEmptyParts);
      n->ring = p.isEmpty() ? QColor() : parseColor(p[0]);
      n->ringWidth = p.size() > 2 ? p[2].toDouble() : -1;
      n->ringOffset = p.size() > 3 ? p[3].toDouble() : -1;
      n->ringRadius = p.size() > 1 ? p[1].toDouble() : 0;
      if (Node *parent = node(n->parent)) parent->widget->update();
      relook(n->parent);
      break;
    }
    case EUI_TINT: n->tint = parseColor(text); applyEffect(id); break;
    case EUI_MULTIPLY: n->multiply = parseColor(text); applyEffect(id); break;
    case EUI_FADE: {   // "across start end": across 1 sideways, 2 up and down
      QStringList p = text.split(' ', Qt::SkipEmptyParts);
      n->fadeAcross = p.size() == 3 ? p[0].toInt() : 0;
      n->fadeStart = p.size() == 3 ? p[1].toDouble() : 0;
      n->fadeEnd = p.size() == 3 ? p[2].toDouble() : 0;
      if (n->fadeStart <= 0 && n->fadeEnd <= 0) n->fadeAcross = 0;
      applyEffect(id);
      break;
    }
    case EUI_FIGURES:
      if (n->kind == EUI_BOX) {
        auto *b = static_cast<EuiBox *>(n->widget);
        delete b->drawing;
        b->drawing = text.isEmpty() ? nullptr : new QSvgRenderer(text.toUtf8());
        n->figures = text.toUtf8();
        b->update();
        relook(id);
      }
      break;
    case EUI_IMAGE_P:
      if (n->kind == EUI_IMAGE) {
        n->svg = svgOf(text);
        bool moves = false;
        QByteArray frames;   // (the encoded bytes of one that moves, none for a file)
        if (text.isEmpty() || !n->svg.isEmpty()) n->pixmap = QPixmap();
        else if (Picture *img = images.object(text)) {
          n->pixmap = QPixmap::fromImage(*img);
          moves = img->moves;
          frames = img->bytes;
        }
        else if (auto h = handed.constFind(text); h != handed.constEnd()) {
          n->pixmap = QPixmap::fromImage(*h);
          moves = h->moves;
          handedShown++;
        }
        else {   // (a file not decoded ahead: read here, as it always was)
          decodedThere++;
          n->pixmap = QPixmap(text);
          moves = !n->pixmap.isNull() && fileMoves(text);
        }
        static_cast<EuiImage *>(n->widget)->scaled = QPixmap();
        n->widget->update();
        filmOf(id, text, moves, frames);
      }
      break;
    case EUI_PLACEHOLDER:
      if (auto *e = qobject_cast<QLineEdit *>(n->widget)) e->setPlaceholderText(text);
      if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) a->setPlaceholderText(text);
      break;
    case EUI_TEXT_ALIGN: {
      n->align = text == "center" ? 1 : (text == "end" || text == "right") ? 2 : 0;
      if (auto *e = qobject_cast<QLineEdit *>(n->widget))
        e->setAlignment(n->align == 1 ? Qt::AlignHCenter : n->align == 2 ? Qt::AlignRight : Qt::AlignLeft);
      restyle(id);
      break;
    }
    case EUI_DIRECTION: if (n->direction != text) { n->direction = text; restyle(id); } break;
    case EUI_TOOLTIP: n->widget->setToolTip(text); break;
    case EUI_COPY_AS: n->copyAs = text; break;
    case EUI_LABELLED_BY:
      if (text.isEmpty()) labelsOf.remove(id); else labelsOf.insert(id, text.toULongLong());
      break;
    case EUI_DESCRIBED_BY:
      if (text.isEmpty()) describersOf.remove(id); else describersOf.insert(id, text.toULongLong());
      break;
    case EUI_CURSOR:
      n->widget->setProperty("euiBeam", false);   // the app's own shape, which the I-beam does not take back
      if (text.isEmpty() || text == "default" || text == "auto") n->widget->unsetCursor();
      else n->widget->setCursor(text == "pointer" ? Qt::PointingHandCursor : text == "text" ? Qt::IBeamCursor
                                : text == "grab" ? Qt::OpenHandCursor : text == "grabbing" ? Qt::ClosedHandCursor
                                : text == "not-allowed" ? Qt::ForbiddenCursor : text == "wait" ? Qt::WaitCursor
                                : text == "progress" ? Qt::BusyCursor : text == "move" ? Qt::SizeAllCursor
                                : text == "col-resize" || text == "ew-resize" ? Qt::SplitHCursor
                                : text == "row-resize" || text == "ns-resize" ? Qt::SplitVCursor
                                : text == "crosshair" ? Qt::CrossCursor : text == "none" ? Qt::BlankCursor : Qt::ArrowCursor);
      break;
    case EUI_A11Y_LABEL:
      n->label = text;
      n->widget->setAccessibleName(text);
      if (QAccessible::isActive()) {
        QAccessibleEvent ev(n->widget, QAccessible::NameChanged);
        QAccessible::updateAccessibility(&ev);
      }
      break;
    case EUI_A11Y_ROLE: n->role = text; break;
    case EUI_DESCRIPTION: n->description = text; n->widget->setAccessibleDescription(text); break;
    case EUI_SEMANTIC_STATE: {   // "name=value ..."
      QHash<QString, double> st;
      for (const QString &kv : text.split(' ', Qt::SkipEmptyParts)) {
        int eq = kv.indexOf('=');
        if (eq > 0) st[kv.left(eq)] = kv.mid(eq + 1).toDouble();
      }
      semantics[id] = st;
      if (QAccessible::isActive()) {
        QAccessible::State changed;
        changed.checked = changed.expanded = changed.selected = changed.disabled = changed.busy = changed.focused = true;
        QAccessibleStateChangeEvent ev(n->widget, changed);
        QAccessible::updateAccessibility(&ev);
        if (st.value("focused") != 0) {
          QAccessibleEvent focus(n->widget, QAccessible::Focus);
          QAccessible::updateAccessibility(&focus);
        }
      }
      break;
    }
    default: break;
  }
}

// the tracks a node runs on its own ("" none): see startMotion
void eui_motion(uint64_t id, const char *tracks) {
  count(id);
  startMotion(id, str(tracks));
}

void eui_runs_clear(uint64_t id) {
  count(id);
  if (Node *n = node(id)) {
    n->runs.clear();
    n->text.clear();
    restyle(id);
  }
}

void eui_run_add(uint64_t id, const char *text, const char *family, int32_t weight, double size, int32_t flags,
                 const char *color, const char *background, double letterSpacing, const char *href, const char *image) {
  count(id);
  Node *n = node(id);
  if (!n) return;
  Run r;
  r.text = str(text);
  r.family = str(family);
  r.weight = weight;
  r.size = size;
  r.flags = flags;
  r.color = parseColor(str(color));
  r.background = parseColor(str(background));
  r.letterSpacing = letterSpacing;
  r.href = str(href);
  r.image = str(image);
  if (!r.image.isEmpty()) {
    // (one that plays already goes on, and is not painted among the words meanwhile)
    const auto of = [&](const auto &all, auto is) { return std::count_if(all.begin(), all.end(), is); };
    r.apart = of(n->runs, [&](const Run &o) { return o.apart && o.image == r.image; }) <
              of(wordPictures[id].made, [&](const WordPicture &w) { return w.name == r.image; });
  }
  n->runs.push_back(r);
  n->text += r.image.isEmpty() ? r.text : QString(QChar(0x2002));
  restyle(id);
}

double eui_get_f64(uint64_t id, int32_t prop) {
  asked();
  if (id == 0) {   // the first window's (eui_window_facts has each window's)
    QScreen *s = view && surface ? surface->screen() : window ? window->screen() : QGuiApplication::primaryScreen();
    if (prop == EUI_SCALE) return view && surface ? surface->ratio() : window ? window->devicePixelRatioF() : 1.0;
    if (prop == EUI_LIVE) return double(live);
    if (prop == EUI_REFRESH) return s ? s->refreshRate() : 60.0;
    if (prop == EUI_WIDTH) return s ? s->availableGeometry().width() : 0;
    if (prop == EUI_HEIGHT) return s ? s->availableGeometry().height() : 0;
    return 0;
  }
  Node *n = node(id);
  if (!n) return 0;
  double out;
  if (media && media->getF64(*n, prop, out)) return out;
  switch (prop) {
    case EUI_WIDTH: return n->own.width() / zoom;
    case EUI_HEIGHT: return n->own.height() / zoom;
    case EUI_X: return n->x;
    case EUI_Y: return n->y;
    case EUI_ROTATION: return n->rotation;
    case EUI_SCROLLED_Y:   // (a box of lines scrolls by its lines)
      if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget))
        return a->verticalScrollBar()->value() * a->fontMetrics().lineSpacing() / zoom;
      return 0;
    case EUI_SCROLLED_X:
      if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) return a->horizontalScrollBar()->value() / zoom;
      return 0;
    case EUI_DRAWN_WIDTH:
    case EUI_DRAWN_HEIGHT: {   // the box its words are drawn in (wordsBox): wrapped lines in whole pixels, as RenderNode measures them
      if (n->kind != EUI_TEXT) return 0;
      const QSizeF b = wordsBox(*n) / zoom;
      return prop == EUI_DRAWN_WIDTH ? b.width() : n->wrap ? std::ceil(b.height()) : b.height();
    }
    default: return 0;
  }
}

int32_t eui_get_i32(uint64_t id, int32_t prop) {
  asked();
  if (id == 0 && prop == EUI_SELECTED) {   // whether the field with the focus has words of its own chosen
    QWidget *f = QApplication::focusWidget() ? QApplication::focusWidget() : window ? window->focusWidget() : nullptr;
    int s, e, c;
    if (f && !qobject_cast<QLineEdit *>(f) && !qobject_cast<QPlainTextEdit *>(f) && inEditor(f)) f = f->parentWidget();
    selectionOf(f, s, e, c);
    return e > s ? 1 : 0;
  }
  if (id == 0) return prop == EUI_FOCUSED && (view && surface ? surface->active() : window && window->isActiveWindow()) ? 1 : 0;
  Node *n = node(id);
  if (!n) return 0;
  int s, e, c;
  selectionOf(n->widget, s, e, c);
  switch (prop) {
    case EUI_CARET: return c;
    case EUI_SELECTION_START: return s;
    case EUI_SELECTION_END: return e;
    case EUI_FOCUSED: return n->widget->hasFocus() ? 1 : 0;
    case EUI_IMAGE_MOVES: return n->moves ? 1 : 0;
    case EUI_ELIDED:   // whether the layer cut its words short (cutOf)
      if (n->kind != EUI_TEXT) return 0;
      cutOf(*n);
      return n->elided ? 1 : 0;
    case EUI_WORDS:   // whether the selection reaches into it
      for (uint64_t at : lit)
        for (uint64_t up = at; up; up = node(up) ? node(up)->parent : 0)
          if (up == id) return 1;
      return 0;
    default: return 0;
  }
}

char *eui_get_str(uint64_t id, int32_t prop) {
  asked();
  QString s;
  if (id == 0 && prop == EUI_TOOLKIT) s = "Qt " + QString(qVersion());
  else if (id == 0 && prop == EUI_LANGUAGE) s = QLocale::system().bcp47Name();
  else if (id == 0 && prop == EUI_COLOR_SCHEME)
    s = schemeName();
  else if (id == 0 && prop == EUI_ZONE) s = QString::fromUtf8(QTimeZone::systemTimeZoneId());
  else if (id == 0 && prop == EUI_WORDS_TEXT) s = selectedWords();
  else if (id == 0 && prop == EUI_WORDS_COPY) {
    if (!lit.isEmpty()) outline(wordsRoot, s);
  }
  else if (id == 0 && prop == EUI_INFO)
    s = QString("Qt %1 %7, platform %2, dpr %3, screen %4 at %5 Hz, style %6")
            .arg(qVersion(), QGuiApplication::platformName())
            .arg(view && surface ? surface->ratio() : window ? window->devicePixelRatioF() : 1.0)
            .arg(view && surface && surface->screen() ? surface->screen()->name() : window && window->screen() ? window->screen()->name() : QString())
            .arg(view && surface && surface->screen() ? surface->screen()->refreshRate() : window && window->screen() ? window->screen()->refreshRate() : 0.0)
            .arg(QApplication::style()->name(), view && surface ? surface->describe() : QString("Widgets (raster)"));
  else if (prop == EUI_INFO) {   // a window's root's, or a popup's node's: the renderer drawing that window
    Node *n = node(id);
    Win *w = winOf(id);
    Surface *drawn = n && n->popup ? popupSurfaces.value(id) : w && w->root == id ? w->surface : nullptr;
    if (n && (n->popup || (w && w->root == id))) s = drawn ? drawn->describe() : QString("Widgets (raster)");
  } else if (Node *n = node(id)) {
    if (n->kind == EUI_TEXT) s = prop == EUI_CUT ? drawnWords(*n) : n->text;
    else if (auto *e = qobject_cast<QLineEdit *>(n->widget)) s = n->kind == EUI_SECRET && prop == EUI_SELECTED ? QString() : prop == EUI_SELECTED ? e->selectedText() : e->text();
    else if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) s = prop == EUI_SELECTED ? a->textCursor().selectedText().replace(QChar::ParagraphSeparator, '\n') : a->toPlainText();
  }
  return strdup(s.toUtf8().constData());
}

void eui_free_str(char *s) { free(s); }

void eui_select(uint64_t id, int32_t start, int32_t end) {
  count(id);
  Node *n = node(id);
  if (!n) return;
  if (auto *e = qobject_cast<QLineEdit *>(n->widget)) {
    if (start == end) e->setCursorPosition(start);
    else e->setSelection(start, end - start);
  } else if (auto *a = qobject_cast<QPlainTextEdit *>(n->widget)) {
    QTextCursor c = a->textCursor();
    int len = a->document()->characterCount() - 1;
    c.setPosition(std::clamp(start, 0, len));
    c.setPosition(std::clamp(end, 0, len), QTextCursor::KeepAnchor);
    a->setTextCursor(c);
  }
}

void eui_measure_text(uint64_t id, double wrap, double *out_w, double *out_h) {
  asked();
  textMeasured++;
  Node *n = node(id);
  QSizeF s = n && n->kind == EUI_TEXT ? measure(*n, wrap > 0 ? Z(wrap) : wrap) / zoom : QSizeF(0, 0);
  *out_w = s.width();
  *out_h = s.height();
}

int32_t eui_run_at(uint64_t id, double x, double y) {
  asked();
  Node *n = node(id);
  if (!n || n->kind != EUI_TEXT || n->runs.empty() || !n->widget) return -1;
  return static_cast<EuiText *>(n->widget)->runAt(n->ownF.topLeft() + QPointF(Z(x), Z(y)));
}

int32_t eui_run_boxes(uint64_t id, int32_t from, int32_t to, double *out, int32_t room) {
  asked();
  Node *n = node(id);
  if (!n || n->kind != EUI_TEXT || n->runs.empty() || !n->widget) return 0;
  return static_cast<EuiText *>(n->widget)->boxesOf(from, to, out, room);
}

int32_t eui_image_add(const char *name, const uint8_t *bytes, size_t length) {
  looks++;
  if (!length) {   // let go
    images.remove(str(name));
    svgs.remove(str(name));
    return 1;
  }
  QByteArray data(reinterpret_cast<const char *>(bytes), qsizetype(length));
  if (QSvgRenderer(data).isValid()) {   // an SVG is kept as its document, drawn at each node's size
    svgs.insert(str(name), svgSized(data));
    return 0;
  }
  decodedThere++;
  QImage img;
  if (!img.loadFromData(data)) return 1;
  auto *made = new Picture(img);
  if (bytesMove(data)) {
    made->moves = true;
    made->bytes = data;
  }
  images.insert(str(name), made, made->kb());
  return 0;
}

// ---- pictures decoded off the drawing thread (eui_image_decode) ----------------------------------------------------
// A picture's file, or the bytes the program had of one (the network's), was decoded on the drawing thread as it was
// shown (QPixmap(path) as a node was given it, QImage::loadFromData in eui_image_add): 0.1 to 0.4 s of Voidcraft's
// launch, a picture of 640 px some 6 ms. It is decoded by a thread of the layer's own now (two), into the format a
// pixmap is made from without converting (premultiplied ARGB, or RGB where it has no alpha), and handed to the drawing
// thread, in the order the pictures were asked for, whatever order they finish in: one given by its bytes kept in the
// pictures' cache as eui_image_add keeps it (an SVG as its document), a file's held for the nodes told it on that turn
// (`handed`, which EUI_IMAGE_P takes before reading the file itself), then let go, as a file's never was cached. Told
// as EUI_PICTURE (a the request, b 1 decoded or 0).
namespace {
// what has been decoded handed over, the first asked first, as far as the first still being decoded
void handOver() {
  while (!decodings.empty() && decodings.front()->done) {
    Decoding *d = decodings.front();
    decodings.pop_front();
    if (d->ok) {
      decodedOff++;
      if (handedOrder.size() < 200) handedOrder << d->name;
      if (!d->svg.isEmpty()) svgs.insert(d->name, d->svg);
      else if (d->file) {
        handed.insert(d->name, d->image);
        if (!handedClearing) {
          handedClearing = true;
          QTimer::singleShot(0, [] {
            handed.clear();
            handedClearing = false;
          });
        }
      } else {
        looks++;   // (as keepPicture has it)
        images.insert(d->name, new Picture(d->image), d->image.kb());
        wordPictureCame(d->name);
      }
    }
    const uint64_t ticket = d->ticket;
    const bool ok = d->ok;
    delete d;
    emitEvent(0, EUI_PICTURE, double(ticket), ok ? 1 : 0);
  }
}
}  // namespace

// a file's picture (`bytes` none: `name` its path) or the bytes of one, under `name`, decoded by the layer's threads and
// told as EUI_PICTURE with the request's number, which this returns; 0 where there is nothing to wait for (a file that is
// an SVG, drawn from its document as it was)
uint64_t eui_image_decode(const char *name, const uint8_t *bytes, size_t length) {
  asked();
  const QString n = str(name);
  const bool file = length == 0;
  if (file && n.endsWith(".svg", Qt::CaseInsensitive)) return 0;
  auto *d = new Decoding;
  d->ticket = ++lastDecoding;
  d->name = n;
  d->file = file;
  decodings.push_back(d);
  const QByteArray data = file ? QByteArray() : QByteArray(reinterpret_cast<const char *>(bytes), qsizetype(length));
  const uint64_t ticket = d->ticket;
  decoders()->start([ticket, n, file, data] {
    Picture img;
    QByteArray svg;
    bool ok = false;
    if (!file && QSvgRenderer(data).isValid()) {
      svg = svgSized(data);
      ok = true;
    } else {
      ok = file ? img.load(n) : img.loadFromData(data);
      if (ok) img = img.convertToFormat(img.hasAlphaChannel() ? QImage::Format_ARGB32_Premultiplied : QImage::Format_RGB32);
      img.moves = ok && (file ? fileMoves(n) : bytesMove(data));
      if (img.moves && !file) img.bytes = data;
    }
    QMetaObject::invokeMethod(app, [ticket, img, svg, ok] {
      for (Decoding *d : decodings)
        if (d->ticket == ticket) {
          d->done = true;
          d->ok = ok;
          d->image = img;
          d->svg = svg;
          break;
        }
      handOver();
    }, Qt::QueuedConnection);
  });
  return d->ticket;
}

// how many times words have been laid out, how many nodes of words there are, how many times the program measured
// words (eui_measure_text) and how many words the layer cut itself (cutOf): `laid <n> words <n> measured <n> cut <n>`
char *eui_text_report(void) {
  uint64_t words = 0;
  for (Node *k : nodes)
    if (k && k->kind == EUI_TEXT) words++;
  const QString s = QString("laid %1 words %2 measured %3 cut %4").arg(wordsLaidOut).arg(words).arg(textMeasured).arg(wordsCut);
  return strdup(s.toUtf8().constData());
}

// how the layer came up, in ms: `init <n> app <n> renderer <quick|raster> rhi <0|1>`, and where quick was asked for,
// `check <n> <how> window <n>` (eui_init's startReport; DESIGN.md: "The quick renderer's first window")
char *eui_start_report(void) { return strdup(startReport.toUtf8().constData()); }

// what has been decoded where: `off <n> there <n> shown <n> order <name>,<name>...` (the nodes given a file's picture
// decoded off the drawing thread, and the first names handed over, in order)
char *eui_image_report(void) {
  const QString s = QString("off %1 there %2 shown %3 order %4").arg(decodedOff).arg(decodedThere).arg(handedShown)
                        .arg(handedOrder.join(','));
  return strdup(s.toUtf8().constData());
}

// the moving pictures: `playing <n> resting <n> drew <n> frames, holding <n> KB` (the frames in all, since the layer
// started), then a line each: its node, the frame it shows, the turns it has gone round, how long that frame is shown
// (ms, 0 while it has not moved), the pixels it was scaled to (0x0 while it has not) and `playing`, `resting` or `ended`
char *eui_image_moving(void) {
  int playing = 0;
  QString each;
  for (const auto &f : std::as_const(films)) {
    if (f->running) playing++;
    each += QString("%1 frame %2 turn %3 for %4 ms at %5x%6 %7\n").arg(f->id).arg(f->at).arg(f->turns).arg(f->delay)
                .arg(std::max(0, f->size.width())).arg(std::max(0, f->size.height()))
                .arg(QString(f->running ? "playing" : f->ended ? "ended" : "resting"));
  }
  const QString s = QString("playing %1 resting %2 drew %3 frames, holding %4 KB\n").arg(playing)
                        .arg(films.size() - playing).arg(filmFrames).arg(qRound64(filmsHold()));
  return strdup((s + each).toUtf8().constData());
}

int32_t eui_image_size(const char *name, double *out_w, double *out_h) {
  asked();
  QSize s;
  QByteArray svg = svgOf(str(name));
  if (!svg.isEmpty()) s = QSvgRenderer(svg).defaultSize();
  else if (QImage *img = images.object(str(name))) s = img->size();
  else s = QImageReader(str(name)).size();
  *out_w = s.isValid() ? s.width() : 0;
  *out_h = s.isValid() ? s.height() : 0;
  return s.isValid() ? 0 : 1;
}

void eui_listen(uint64_t id, int32_t event) {
  asked();
  if (Node *n = node(id)) {
    n->listens |= uint64_t(1) << event;
    if (event == EUI_DROP) n->widget->setAcceptDrops(true);
    if (event == EUI_WORDS_HEIGHT && n->kind == EUI_AREA)   // (told at once, as it is)
      static_cast<EuiArea *>(n->widget)->tellHeight(true);
  }
}

int32_t eui_caret_line(uint64_t id, int32_t show, double *out) {
  asked();
  Node *n = node(id);
  if (!n || n->kind != EUI_AREA) return 0;
  auto *a = static_cast<EuiArea *>(n->widget);
  if (show) a->ensureCursorVisible();
  const QRect r = a->cursorRect();   // (in its viewport, its words' scroll taken)
  out[0] = a->viewport()->mapTo(a, r.topLeft()).y() / zoom;
  out[1] = r.height() / zoom;
  return 1;
}

void eui_focus(uint64_t id, int32_t on) {
  count(id);
  Node *n = node(on ? id : root);
  if (n) n->widget->setFocus(Qt::OtherFocusReason);
}

void eui_after(double ms, uint64_t token) {
  onMain([ms, token] {
    asked();
    preciseAfter(ms, [token] { timerCount++; emitEvent(0, EUI_TIMER, double(token), 0); });
  });
}

void eui_next_frame() {
  asked();
  if (frameAsked) return;
  frameAsked = true;
  askTick();
}

// ---- the platform's services ---------------------------------------------------------------------------------------

int32_t eui_clipboard_set(const char *text, const char *html) {
  QClipboard *c = QGuiApplication::clipboard();
  if (!c) return 1;
  auto *data = new QMimeData;
  data->setText(str(text));
  if (html && *html) data->setHtml(str(html));
  c->setMimeData(data);
  return c->text() == str(text) ? 0 : 1;
}

char *eui_clipboard_get() {
  QClipboard *c = QGuiApplication::clipboard();
  return strdup(c ? c->text().toUtf8().constData() : "");
}

int32_t eui_open_url(const char *url) { return QDesktopServices::openUrl(QUrl(str(url))) ? 0 : 1; }

// Qt's Wayland plugin hands XDG_ACTIVATION_TOKEN to the compositor as the next window asks to be activated, and
// takes it out of the environment
void eui_activation_token(const char *token) {
  if (token && *token) qputenv("XDG_ACTIVATION_TOKEN", QByteArray(token));
}

}  // extern "C"

namespace {

// the instant `ms` after the epoch, in UTC: QTimeZone::UTC from Qt 6.5, its utc() before it
QDateTime utcAt(double ms) {
#if QT_VERSION >= QT_VERSION_CHECK(6, 5, 0)
  return QDateTime::fromMSecsSinceEpoch(qint64(ms), QTimeZone::UTC);
#else
  return QDateTime::fromMSecsSinceEpoch(qint64(ms), QTimeZone::utc());
#endif
}

}  // namespace

extern "C" {

double eui_zone_offset(double ms) {
  return QTimeZone::systemTimeZone().offsetFromUtc(utcAt(ms)) * 1000.0;
}

double eui_zone_next(double ms) {
  QTimeZone::OffsetData t = QTimeZone::systemTimeZone().nextTransition(utcAt(ms));
  return t.atUtc.isValid() ? double(t.atUtc.toMSecsSinceEpoch()) : -1;
}

void eui_announce(const char *words, int32_t assertive) {
  // in the window in front, else the first
  Win *front = winAt(QApplication::activeWindow());
  Node *r = node(front ? front->root : root);
  if (!r || !QAccessible::isActive()) return;
#if QT_VERSION >= QT_VERSION_CHECK(6, 8, 0)
  QAccessibleAnnouncementEvent ev(r->widget, str(words));
  ev.setPoliteness(assertive ? QAccessible::AnnouncementPoliteness::Assertive : QAccessible::AnnouncementPoliteness::Polite);
  QAccessible::updateAccessibility(&ev);
#else
  // no announcement before Qt 6.8: an alert holding the words, shown afresh, which a screen reader reads as it
  // appears (polite or assertive alike)
  (void)assertive;
  if (!announcer) {
    announcer = new QWidget(r->widget->window());
    announcer->setAttribute(Qt::WA_TransparentForMouseEvents);
    announcer->setGeometry(0, 0, 1, 1);
    // (an alert from the first: one Qt made as the widget was, before it was the announcer, let go)
    QAccessibleInterface *i = QAccessible::queryAccessibleInterface(announcer);
    if (i && i->role() != QAccessible::AlertMessage)
      QAccessible::deleteAccessibleInterface(QAccessible::uniqueId(i));
  }
  announcer->hide();
  announcer->setAccessibleName(str(words));
  announcer->show();
#endif
}

}  // extern "C"

namespace eui {
namespace {
// the window the test hooks address (eui_test_target): its root, 0 the first open
uint64_t testTarget = 0;
// that window's top level and root
QWidget *testTop() {
  Win *w = winOf(testTarget);
  return w ? w->top : nullptr;
}
uint64_t testRoot() {
  Win *w = winOf(testTarget);
  return w ? w->root : 0;
}
}  // namespace
}  // namespace eui

extern "C" {

// ---- test and measure hooks: input sent to this window's own nodes, never to the system ----------------------------

void eui_test_target(uint64_t win) { testTarget = win; }

int32_t eui_screenshot(const char *path) {
  // a popup's window (eui_popup), where the target named its node: drawn whole as the renderer draws it
  if (Node *p = node(testTarget); p && p->popup) {
    QImage all;
    if (Surface *s = popupSurfaces.value(testTarget)) all = s->grab();
    else {
      grabbing = true;
      all = p->widget->grab().toImage();
      grabbing = false;
    }
    return !all.isNull() && all.save(str(path), "PNG") ? 0 : 4;
  }
  Node *r = node(testRoot());
  if (!r) return 1;
  if (Win *t = winOf(testTarget); t && t->surface) {   // the quick renderer's window drawn whole
    QImage all = t->surface->grab();
    return !all.isNull() && all.save(str(path), "PNG") ? 0 : 4;
  }
  grabbing = true;
  QPixmap all = r->widget->grab();
  grabbing = false;
  return all.save(str(path), "PNG") ? 0 : 4;
}

int32_t eui_test_raster(const char *path) {
  Node *r = node(root);
  if (!r) return 1;
  grabbing = true;
  QPixmap all = r->widget->grab();
  grabbing = false;
  return all.save(str(path), "PNG") ? 0 : 4;
}

int32_t eui_test_screen(const char *path) {
  if (!testTop() || !testTop()->screen()) return 1;
  if (Win *t = winOf(testTarget); t && t->surface) {   // the quick renderer's window as it was last put on the screen
    QImage shown = t->surface->shown();
    return !shown.isNull() && shown.save(str(path), "PNG") ? 0 : 4;
  }
  QCoreApplication::sendPostedEvents(nullptr, QEvent::UpdateRequest);   // what is owed painted first
  QCoreApplication::sendPostedEvents(testTop(), QEvent::UpdateRequest);
  // an embed's web view shown: what the screen shows is composed of the store and the views' own pictures (Qt puts
  // each view's texture in its place, under the store or over it), which the store alone does not hold; the window's
  // pixels as the system has them, where the platform can read them back (X11)
  if (QGuiApplication::platformName() != QLatin1String("offscreen")) {
    for (QWidget *w : testTop()->findChildren<QWidget *>())
      if (w->property("euiEmbed").isValid() && w->isVisible()) {
        QCoreApplication::processEvents(QEventLoop::ExcludeUserInputEvents, 50);   // the composed frame put up
        QPixmap shown = testTop()->screen()->grabWindow(testTop()->winId());
        return !shown.isNull() && shown.save(str(path), "PNG") ? 0 : 4;
      }
  }
  // the window's store, in the screen's pixels, where it is a picture (the raster stores, offscreen's among them): Qt's
  // offscreen platform grabs only the window's size in its own pixels from it, the top left of the window where the
  // screen has more pixels than it (QT_SCALE_FACTOR)
  QPaintDevice *device = testTop()->backingStore() ? testTop()->backingStore()->paintDevice() : nullptr;
  if (device && device->devType() == QInternal::Image) {
    const qreal ratio = testTop()->devicePixelRatioF();
    QImage shown = static_cast<QImage *>(device)->copy(0, 0, qRound(testTop()->width() * ratio),
                                                      qRound(testTop()->height() * ratio));
    shown.setDevicePixelRatio(1.0);
    return !shown.isNull() && shown.save(str(path), "PNG") ? 0 : 4;
  }
  QPixmap shown = testTop()->screen()->grabWindow(testTop()->winId());
  return !shown.isNull() && shown.save(str(path), "PNG") ? 0 : 4;
}

// the colour the screen shows at the window's point `x`, `y` (eui_test_screen's picture, in the screen's pixels) as
// red, green and blue in `out`, 0 to 255: 0, or what eui_test_screen answered
int32_t eui_test_screen_pixel(double x, double y, double *out) {
  const QString path = QDir::temp().filePath(QString("everyui-pixel-%1.png").arg(QCoreApplication::applicationPid()));
  const QByteArray file = path.toUtf8();
  if (int32_t failed = eui_test_screen(file.constData())) return failed;
  QImage shown(path);
  QFile::remove(path);
  if (shown.isNull() || !testTop() || testTop()->width() <= 0) return 4;
  const double ratio = double(shown.width()) / double(testTop()->width());
  const int px = int(x * ratio), py = int(y * ratio);
  if (px < 0 || py < 0 || px >= shown.width() || py >= shown.height()) return 5;
  const QRgb c = shown.pixel(px, py);
  out[0] = qRed(c);
  out[1] = qGreen(c);
  out[2] = qBlue(c);
  return 0;
}

int32_t eui_test_font_weight(const char *family, int32_t weight, int32_t italic) {
  // the face's own weight, by its style: QFontInfo's weight is the one asked for (600 for Noto Sans Medium)
  QFontInfo drawn(fontFor(str(family), weight, italic != 0, 14.0, 0));
  return QFontDatabase::weight(drawn.family(), drawn.styleName());
}

int32_t eui_test_css_weight(const char *weights, int32_t weight) {
  std::vector<int> have;
  for (const QString &w : str(weights).split(QLatin1Char(','), Qt::SkipEmptyParts)) have.push_back(w.toInt());
  std::sort(have.begin(), have.end());
  return cssMatch(have, weight);
}

void eui_frames_record(int32_t on) {
  recording = on != 0;
  if (recording) frames.clear();
}

size_t eui_frames_read(double *out, size_t cap) {
  size_t fit = std::min(cap / 4, frames.size());
  for (size_t i = 0; i < fit; i++) {
    out[i * 4] = frames[i].start;
    out[i * 4 + 1] = frames[i].update;
    out[i * 4 + 2] = frames[i].paint;
    out[i * 4 + 3] = frames[i].end;
  }
  return frames.size();
}

uint64_t eui_calls() { return calls; }
double eui_now() { return nowMs(); }

// The work done since the first call, counted by the processor (`--measure=1`): the calling thread's instructions and
// those of the threads it starts from then on (`inherit`: Qt Quick's render thread, Mesa's rasterizers, the decoders).
// The same launch runs the same instructions whatever else the machine does, to a fifth of a percent, where its time by
// the clock, or on the CPU, half as long again beside others at work (the caches and the cores' halves shared).
// A processor with two kinds of cores (Intel's P and E, ARM's big and little) has a counter for each kind, and one asked
// for by the plain name counts on the first kind alone: a thread the system moved to the other ran uncounted there, and
// the same launch came to 620 million or 2,670. Each kind's is opened, and they are added.
double eui_instructions() {
#if defined(__linux__)
  static const std::vector<int> counters = [] {
    std::vector<uint64_t> kinds;   // each kind of core's own counter, by the number the kernel gives it
    const QDir devices(QStringLiteral("/sys/bus/event_source/devices"));
    for (const QString &name : devices.entryList(QDir::Dirs | QDir::NoDotAndDotDot)) {
      // (only a counter of some of the cores says which: `cpus`; the one of all of them, `cpu`, has no such file)
      if (!QFile::exists(devices.filePath(name + QStringLiteral("/cpus")))) continue;
      QFile type(devices.filePath(name + QStringLiteral("/type")));
      bool is = false;
      const uint64_t number = type.open(QIODevice::ReadOnly) ? type.readAll().trimmed().toULongLong(&is) : 0;
      if (is) kinds.push_back(number);
    }
    if (kinds.empty()) kinds.push_back(0);
    std::vector<int> opened;
    for (const uint64_t kind : kinds) {
      perf_event_attr a = {};
      a.size = sizeof a;
      a.type = PERF_TYPE_HARDWARE;
      a.config = (kind << 32) | PERF_COUNT_HW_INSTRUCTIONS;
      a.exclude_kernel = 1;
      a.exclude_hv = 1;
      a.inherit = 1;
      const int counter = int(::syscall(SYS_perf_event_open, &a, 0, -1, -1, PERF_FLAG_FD_CLOEXEC));
      // (one kind uncounted would be part of the work told as all of it)
      if (counter < 0) {
        for (const int other : opened) ::close(other);
        return std::vector<int>();
      }
      opened.push_back(counter);
    }
    return opened;
  }();
  uint64_t all = 0;
  for (const int counter : counters) {
    uint64_t n = 0;
    if (::read(counter, &n, sizeof n) != ssize_t(sizeof n)) return -1;
    all += n;
  }
  if (!counters.empty()) return double(all);
#endif
  return -1;
}

// ---- the drawing thread's turns (`--measure=1`): each turn of the loop from the first event it delivers to its asking
// for more (the dispatcher's aboutToBlock), its start (eui_now's clock) and length, so a launch's longest is told --------

namespace {
struct TurnWatch : QObject {
  double began = -1;   // the first event of the turn running, -1 between turns
  bool eventFilter(QObject *, QEvent *) override {
    if (began < 0) began = nowMs();
    return false;
  }
};
TurnWatch *turnWatch = nullptr;
std::vector<std::pair<double, double>> turns;   // each turn's start and length (ms)
bool turnsOn = false;
}  // namespace

void eui_turns_record(int32_t on) {
  turnsOn = on != 0;
  turns.clear();
  if (turnsOn && !turnWatch && app) {
    turnWatch = new TurnWatch;
    app->installEventFilter(turnWatch);
    QObject::connect(QAbstractEventDispatcher::instance(app->thread()), &QAbstractEventDispatcher::aboutToBlock,
                     turnWatch, [] {
      if (turnWatch->began < 0) return;
      if (turnsOn && turns.size() < 100000) turns.emplace_back(turnWatch->began, nowMs() - turnWatch->began);
      turnWatch->began = -1;
    });
  }
}

size_t eui_turns_read(double *out, size_t cap) {
  size_t fit = std::min(cap / 2, turns.size());
  for (size_t i = 0; i < fit; i++) {
    out[i * 2] = turns[i].first;
    out[i * 2 + 1] = turns[i].second;
  }
  const size_t n = turns.size();
  turns.clear();
  return n;
}

// ---- the idle audit: what wakes the loop and what it draws, for a window that should be doing nothing ---------------

namespace {
// each kind of event the loop delivered since the last report, by what it was for: a paint by the node painted, a
// timer by the class of what it fired for (an animation's clock, a field's caret, a single shot), a call posted from
// another thread or an update request by its receiver's class; a paint with the pixels it covered
struct Seen { uint64_t count = 0; double pixels = 0; };
QHash<QString, Seen> seen;
uint64_t seenTicks = 0, seenTimers = 0, seenEffects = 0, seenPosts = 0, seenSteps = 0;
uint64_t seenMotionTicks = 0;
QElapsedTimer seenSince;

QString kindName(int kind) {
  static const char *names[] = {"box", "text", "image", "field", "secret", "area", "video", "audio"};
  return kind >= 0 && kind < 8 ? names[kind] : "node";
}

// a node as the report names it: its kind, number and size, its words or label, whether it moves or is drawn through an
// effect, and the nearest labelled box it is in
QString describe(uint64_t id) {
  Node *n = node(id);
  if (!n) return "#" + QString::number(id);
  QString words = !n->label.isEmpty() ? n->label : n->text;
  if (words.isEmpty() && !n->runs.empty()) words = n->runs.front().text;
  QString d = kindName(n->kind) + " #" + QString::number(id) + " " + QString::number(n->widget->width()) + "x" +
              QString::number(n->widget->height());
  if (!words.isEmpty()) d += " \"" + words.left(32).replace('\n', ' ') + "\"";
  if (n->motion) d += " (moving)";
  if (n->widget->graphicsEffect()) d += " (effect)";
  for (uint64_t p = n->parent; p;) {
    Node *a = node(p);
    if (!a) break;
    if (!a->label.isEmpty()) {
      d += " in \"" + a->label.left(32) + "\"";
      break;
    }
    p = a->parent;
  }
  return d;
}

// a polymorphic object's C++ class by the symbol of its vtable, as the library that made it exports it (`_ZTV10QFontCache`
// gives `10QFontCache`): without RTTI, which Scala Native builds the layer without; "?" where the symbol is not exported
QString vtableName(const QObject *o) {
  Dl_info info;
  const void *vtable = *reinterpret_cast<void *const *>(o);
  if (dladdr(vtable, &info) == 0 || !info.dli_sname) return QStringLiteral("?");
  QString name = QString::fromLatin1(info.dli_sname);
  return name.startsWith(QLatin1String("_ZTV")) ? name.mid(4) : name;
}

class Audit : public QObject {
public:
  bool eventFilter(QObject *o, QEvent *e) override {
    const QEvent::Type t = e->type();
    QString key;
    double pixels = 0;
    if (t == QEvent::Paint) {
      uint64_t id = idOf(o);
      key = "paint " + (id ? describe(id) : QString(o->metaObject()->className()));
      for (const QRect &r : static_cast<QPaintEvent *>(e)->region()) pixels += double(r.width()) * r.height();
    } else if (t == QEvent::Timer) {
      key = QString("timer ") + o->metaObject()->className() + (o->objectName().isEmpty() ? QString() : " " + o->objectName());
      // a plain QObject (a helper Qt or the layer made, its class no name of Qt's): its C++ class, and what it belongs to
      if (o->metaObject() == &QObject::staticMetaObject) {
        key += QString(" (") + vtableName(o) + ")";
        if (o->parent()) key += QString(" of ") + o->parent()->metaObject()->className();
      } else if (o->objectName().isEmpty() && o->parent()) {
        // an unnamed timer (a QTimer): what it belongs to, by its C++ class where that is a plain QObject
        const QObject *p = o->parent();
        key += QString(" of ") + (p->metaObject() == &QObject::staticMetaObject ? vtableName(p) : QString(p->metaObject()->className()));
      }
    } else if (t == QEvent::MetaCall) key = QString("posted ") + o->metaObject()->className();
    else if (t == QEvent::UpdateRequest) key = QString("update request ") + o->metaObject()->className();
    else return false;
    Seen &s = seen[key];
    s.count++;
    s.pixels += pixels;
    return false;
  }
};
Audit *audit = nullptr;
// the application's thread, kept as the hook is added: the hook is called on every thread that delivers an event, and
// reads nothing of the application's, which is let go while other threads' loops still deliver theirs (Voidcraft's exit
// by SIGTERM: `app->thread()` read on a QThread's loop after `app` was let go, a SIGSEGV in every run)
std::atomic<QThread *> auditThread{nullptr};

// every event Qt delivers on the application's thread, heard before its receiver (QInternal's notify hook): an
// application's event filter hears only the events of objects on the thread Qt calls its main one, the first to touch
// Qt, which is not the application's where something else did first (the Scala Native specs' runner: "QApplication was
// not created in the main() thread"), and there the audit heard nothing at all. Added only while the audit is on
// (`eui_audit`, EVERYUI_DEBUG=events), and taken away before the application ends (`ended`)
bool auditHook(void **data) {
  QThread *on = auditThread.load();
  if (!on || QThread::currentThread() != on) return false;   // (another thread's: only its own pointer compared)
  QObject *o = static_cast<QObject *>(data[0]);
  if (audit && o && data[1]) audit->eventFilter(o, static_cast<QEvent *>(data[1]));
  return false;
}
}  // namespace

void eui_audit(int32_t on) {
  if (on && !audit) {
    if (!app || QThread::currentThread() != app->thread()) return;   // (the application's thread's, while it is up)
    audit = new Audit;
    auditThread = app->thread();
    QInternal::registerCallback(QInternal::EventNotifyCallback, auditHook);
    seen.clear();
    seenTicks = tickCount, seenTimers = timerCount, seenEffects = effectCount, seenPosts = postCount, seenSteps = motionSteps;
    seenMotionTicks = motionTicks;
    effectPixels = windowPixels = composedPixels = paintMs = stepMs = effectMs = 0;
    picturesScaled = 0;
    seenSince.start();
  } else if (!on && audit) {
    auditThread = nullptr;
    QInternal::unregisterCallback(QInternal::EventNotifyCallback, auditHook);
    delete audit;
    audit = nullptr;
  }
}

char *eui_audit_report() {
  double secs = std::max(0.001, seenSince.isValid() ? seenSince.restart() / 1000.0 : 0.001);
  if (!seenSince.isValid()) seenSince.start();
  QStringList runningNow;
  int running = 0, paused = 0;
  for (uint64_t id : moving)
    if (Node *n = node(id))
      if (n->motion) {
        if (motionOf(*n)->running()) {
          running++;
          if (runningNow.size() < 6) runningNow << describe(id);
        }
        else paused++;
      }
  uint64_t posts = postCount;
  QString out = QString("frames %1/s, timers %2/s, effects %3/s drawing %4 px/s in %12 ms/s, steps %5/s on %13 ticks/s every %14 ms, posted %6/s; window painted %7 px/s, composed %19 px/s; "
                        "motions %8 running, %9 paused; painting took %10 ms/s, stepping %11 ms/s; in all %15 px painted, %16 px "
                        "drawn offscreen, %17 pictures scaled, %18 ms painting\n")
    .arg((tickCount - seenTicks) / secs, 0, 'f', 1).arg((timerCount - seenTimers) / secs, 0, 'f', 1)
    .arg((effectCount - seenEffects) / secs, 0, 'f', 1).arg(effectPixels / secs, 0, 'f', 0)
    .arg((motionSteps - seenSteps) / secs, 0, 'f', 1).arg((posts - seenPosts) / secs, 0, 'f', 1)
    .arg(windowPixels / secs, 0, 'f', 0).arg(running).arg(paused)
    .arg(paintMs / secs, 0, 'f', 2).arg(stepMs / secs, 0, 'f', 2)
    .arg(effectMs / secs, 0, 'f', 2)
    .arg((motionTicks - seenMotionTicks) / secs, 0, 'f', 1)
    .arg(motionClock && motionClock->isActive() ? motionClock->interval() : 0)
    .arg(windowPixels, 0, 'f', 0).arg(effectPixels, 0, 'f', 0).arg(picturesScaled).arg(paintMs, 0, 'f', 1)
    .arg(composedPixels / secs, 0, 'f', 0);
  if (view) {   // (the quick renderer's own, in all since the last report: everyui_qt_view.h)
    auto take = [](std::atomic<uint64_t> &c) { return qulonglong(c.exchange(0)); };
    int64_t pictures = 0;   // (what its items still hold on the CPU: the pictures waiting for a texture, the shadows)
    eachView([&pictures](View *v) { pictures += v->pictureBytes(); });
    out.chop(1);
    out += QString("; quick drew %1 frames, synced %2 nodes, drew %3 items again, made %4 textures of %5 px, drew %6 "
                   "layers of %7 px; holding %8 textures of %9 KB, pictures of %11 KB and layers of %10 KB\n").arg(take(quickCounts.frames)).arg(take(quickCounts.synced))
      .arg(take(quickCounts.drawn)).arg(take(quickCounts.textures)).arg(take(quickCounts.texturePixels))
      .arg(take(quickCounts.layers)).arg(take(quickCounts.layerPixels)).arg(qlonglong(quickCounts.heldTextures))
      .arg(qlonglong(quickCounts.heldTextureBytes / 1024)).arg(qlonglong(quickCounts.heldLayerBytes / 1024))
      .arg(qlonglong(pictures / 1024));
  }
  seenMotionTicks = motionTicks;
  effectPixels = windowPixels = composedPixels = paintMs = stepMs = effectMs = 0;
  seenSteps = motionSteps;
  picturesScaled = 0;
  for (const QString &m : runningNow) out += "moving " + m + "\n";
  seenTicks = tickCount, seenTimers = timerCount, seenEffects = effectCount, seenPosts = posts;
  QList<QPair<QString, Seen>> all;
  for (auto i = seen.cbegin(); i != seen.cend(); ++i) all.append({i.key(), i.value()});
  std::sort(all.begin(), all.end(), [](const auto &a, const auto &b) { return a.second.count > b.second.count; });
  for (qsizetype i = 0; i < std::min<qsizetype>(all.size(), 16); i++) {
    out += QString::number(all[i].second.count / secs, 'f', 1) + "/s " + all[i].first;
    if (all[i].second.pixels > 0) out += " (" + QString::number(all[i].second.pixels / secs / 1e6, 'f', 2) + " Mpx/s)";
    out += "\n";
  }
  seen.clear();
  return strdup(out.toUtf8().constData());
}

int32_t eui_test_key(const char *name, int32_t pressed) {
  QString n = str(name);
  return emitEvent(testRoot(), pressed ? EUI_KEY_DOWN : EUI_KEY_UP, 0, 0, &n) ? 1 : 0;
}

int32_t eui_test_chord(const char *name, int32_t modifiers) {
  QString n = str(name);
  int32_t taken = emitEvent(testRoot(), EUI_KEY_DOWN, modifiers, 0, &n) ? 1 : 0;
  emitEvent(testRoot(), EUI_KEY_UP, modifiers, 0, &n);
  return taken;
}

// a primary click in the middle of the node, as its own press and release (that node only)
int32_t eui_test_click(uint64_t id) {
  Node *n = node(id);
  Node *r = node(testRoot());
  if (!n || !r) return 0;
  QPointF c = placed(n->widget, QPointF(n->widget->width() / 2.0, n->widget->height() / 2.0));
  QString t = "0 " + QString::number(++serial);
  int k = 0;
  if (listens(id, EUI_DOWN)) { emitEvent(id, EUI_DOWN, c.x(), c.y(), &t); k++; }
  if (listens(id, EUI_UP)) { emitEvent(id, EUI_UP, c.x(), c.y(), &t); k++; }
  if (listens(id, EUI_CLICK)) { emitEvent(id, EUI_CLICK, c.x(), c.y(), &t); k++; }
  return k;
}

// a key that moves a caret (the page keys, the arrows up and down, Home, End: the web's name for it) pressed and let go
// on an editor, as the keyboard sends it: heard by the layer first, then by the editor
int32_t eui_test_press(uint64_t id, const char *name) {
  Node *n = node(id);
  if (!n || !isEditor(n->kind)) return 0;
  for (int key : {Qt::Key_PageUp, Qt::Key_PageDown, Qt::Key_Up, Qt::Key_Down, Qt::Key_Home, Qt::Key_End}) {
    QKeyEvent down(QEvent::KeyPress, key, Qt::NoModifier);
    if (webKey(&down) != str(name)) continue;
    QKeyEvent up(QEvent::KeyRelease, key, Qt::NoModifier);
    static ulong stamp = 0;
    for (QKeyEvent *k : {&down, &up}) {
      k->setTimestamp(++stamp);   // each one new to the layer's hearing, which skips an event offered twice
      if (!input->eventFilter(n->widget, k)) QApplication::sendEvent(n->widget, k);
    }
    return 1;
  }
  return 0;
}

// words typed into an editor as its own key events deliver them (the editor's handling, not EveryUI's keys)
int32_t eui_test_type(uint64_t id, const char *text) {
  Node *n = node(id != 0 ? id : idOf(QApplication::focusWidget()));
  if (!n || !isEditor(n->kind)) return 0;
  for (QChar ch : str(text)) {
    QKeyEvent down(QEvent::KeyPress, 0, Qt::NoModifier, QString(ch));
    QKeyEvent up(QEvent::KeyRelease, 0, Qt::NoModifier, QString(ch));
    QApplication::sendEvent(n->widget, &down);
    QApplication::sendEvent(n->widget, &up);
  }
  return 1;
}

// what a box of lines shows of its scroll, after the pointer comes over it (`pointer` 1) or leaves it (2), or neither
// (0): Qt's own bar shown beside its words, how many lines they scroll, the layer's thin bar over them shown, and the
// height of what shows of them against the height they take (eui_test_area_bar in everyui.h)
int32_t eui_test_area_bar(uint64_t id, int32_t pointer, double *out) {
  Node *n = node(id);
  auto *a = n ? qobject_cast<QPlainTextEdit *>(n->widget) : nullptr;
  if (!a) return 0;
  if (pointer == 1 || pointer == 2) {
    QEvent e(pointer == 1 ? QEvent::Enter : QEvent::Leave);
    if (pointer == 1) {
      QEnterEvent enter(QPointF(4, 4), QPointF(4, 4), a->mapToGlobal(QPointF(4, 4)));
      QApplication::sendEvent(a, &enter);
    } else QApplication::sendEvent(a, &e);
  }
  QScrollBar *bar = a->verticalScrollBar();
  auto *pill = a->findChild<QWidget *>("eui-thin-bar", Qt::FindDirectChildrenOnly);
  double words = 0;
  for (QTextBlock b = a->document()->firstBlock(); b.isValid(); b = b.next())
    if (b.isVisible()) words += a->document()->documentLayout()->blockBoundingRect(b).height();
  out[0] = bar->isVisible() ? 1 : 0;
  out[1] = bar->maximum() - bar->minimum();
  out[2] = pill && pill->isVisible() ? 1 : 0;
  out[3] = a->viewport()->height();
  out[4] = words;
  return 1;
}

// the key `name` (the web's name: ArrowLeft, ArrowRight, BrowserBack, BrowserForward, a character) pressed and released
// with `modifiers` held (as eui_test_chord), as the keyboard sends it to what has the window's focus (as Qt's window
// hands a key: its focus widget, an embed's web view among them; the window where nothing has it): heard by the layer, and where it took none, by the widget, as Qt hands it on (a field moving its caret);
// whether the layer took the press
int32_t eui_test_keyin(const char *name, int32_t modifiers) {
  if (!testTop()) return 0;
  QWidget *to = testTop()->focusWidget();
  if (!to) to = testTop();
  const QString n = str(name);
  int key = n == "ArrowLeft" ? Qt::Key_Left : n == "ArrowRight" ? Qt::Key_Right : n == "BrowserBack" ? Qt::Key_Back
            : n == "BrowserForward" ? Qt::Key_Forward : n.size() == 1 ? int(n[0].toUpper().unicode()) : 0;
  Qt::KeyboardModifiers held;
  if (modifiers & 1) held |= Qt::ControlModifier;
  if (modifiers & 2) held |= Qt::MetaModifier;
  if (modifiers & 4) held |= Qt::AltModifier;
  if (modifiers & 8) held |= Qt::ShiftModifier;
  const QString text = n.size() == 1 && !(modifiers & 7) ? n : QString();
  QKeyEvent down(QEvent::KeyPress, key, held, text);
  QKeyEvent up(QEvent::KeyRelease, key, held, text);
  static ulong stamp = 1ul << 44;
  down.setTimestamp(++stamp);
  up.setTimestamp(++stamp);
  const bool taken = input->eventFilter(to, &down);
  if (!taken) QApplication::sendEvent(to, &down);
  if (!input->eventFilter(to, &up)) QApplication::sendEvent(to, &up);
  return taken ? 1 : 0;
}

// a mouse's back (`forward` 0) or forward (1) button pressed and released at the root's point `x`, `y`, as eui_test_mouse
// presses its primary; whether the layer took the press
int32_t eui_test_side(int32_t forward, double x, double y) {
  Node *r = node(testRoot());
  if (!r) return 0;
  QWidget *at = r->widget->childAt(QPoint(int(x), int(y)));
  if (!at) at = r->widget;
  const QPointF local = at->mapFrom(r->widget, QPointF(x, y));
  const Qt::MouseButton button = forward ? Qt::ForwardButton : Qt::BackButton;
  QMouseEvent down(QEvent::MouseButtonPress, local, r->widget->mapToGlobal(QPointF(x, y)), button, button, Qt::NoModifier);
  QMouseEvent up(QEvent::MouseButtonRelease, local, r->widget->mapToGlobal(QPointF(x, y)), button, Qt::NoButton,
                 Qt::NoModifier);
  static ulong stamp = 1ul << 45;
  down.setTimestamp(++stamp);
  up.setTimestamp(++stamp);
  const bool taken = input->eventFilter(at, &down);
  input->eventFilter(at, &up);
  return taken ? 1 : 0;
}

}  // extern "C"

extern "C" {

// the picture `name` as `across` by `down` cells, each its average colour (0xRRGGBB, row by row), each from an 8 by 8
// spread of its pixels: what words over it are judged against. 1 where there is no such picture.
int32_t eui_image_cells(const char *name, int32_t across, int32_t down, int32_t *out) {
  QString n = str(name);
  QImage img;
  QByteArray svg = svgOf(n);
  if (!svg.isEmpty()) {
    img = QImage(across * 8, down * 8, QImage::Format_ARGB32_Premultiplied);
    img.fill(Qt::transparent);
    QPainter p(&img);
    QSvgRenderer(svg).render(&p);
  } else if (QImage *held = images.object(n)) img = *held;
  else img = QImage(n);
  if (img.isNull() || across <= 0 || down <= 0) return 1;
  QImage small = img.scaled(across * 8, down * 8, Qt::IgnoreAspectRatio, Qt::SmoothTransformation).convertToFormat(QImage::Format_RGB32);
  for (int cy = 0; cy < down; cy++)
    for (int cx = 0; cx < across; cx++) {
      int r = 0, g = 0, b = 0;
      for (int j = 0; j < 8; j++)
        for (int i = 0; i < 8; i++) {
          QRgb c = small.pixel(cx * 8 + i, cy * 8 + j);
          r += qRed(c);
          g += qGreen(c);
          b += qBlue(c);
        }
      out[cy * across + cx] = ((r / 64) << 16) | ((g / 64) << 8) | (b / 64);
    }
  return 0;
}

}  // extern "C"

#include <QCollator>

extern "C" {

// `a` against `b` in `language`'s own order (QCollator): below 0, 0 or above
int32_t eui_collate(const char *a, const char *b, const char *language) {
  static QString held;
  static QCollator collator;
  QString lang = str(language);
  if (lang != held) {
    collator = QCollator(QLocale(lang));
    held = lang;
  }
  return collator.compare(str(a), str(b));
}

// a player's tracks, a line each ("kind\tid\tlanguage\tlabel\tformat\tactive"), as everyui-qt-media's players say;
// none without them
char *eui_media_tracks(uint64_t id) {
  Node *n = node(id);
  return strdup(media && n ? media->tracks(*n).toUtf8().constData() : "");
}

// what a player says of itself: field 0 the subtitles' words now, 1 the last failure, 2 the audio's codec, 3 the
// video's; without players, the failure that there are none
char *eui_media_info(uint64_t id, int32_t field) {
  Node *n = node(id);
  QString none = field == 1 ? QString("no player in this build: Qt Multimedia comes with everyui-qt-media") : QString();
  QString out = media && n ? media->info(*n, field) : none;
  return strdup(out.toUtf8().constData());
}

}  // extern "C"

namespace {

uint8_t *pngOf(const QImage &img, size_t *length) {
  QByteArray png;
  QBuffer buffer(&png);
  buffer.open(QIODevice::WriteOnly);
  img.save(&buffer, "PNG");
  auto *out = static_cast<uint8_t *>(malloc(size_t(png.size())));
  memcpy(out, png.constData(), size_t(png.size()));
  *length = size_t(png.size());
  return out;
}

}  // namespace

extern "C" {

// a picture of `node` (0: the whole window), `scale` times its size, over the first solid background round it (white
// where none is), as a PNG the caller gives back with eui_free_bytes; null where it has no size. A window of the
// quick renderer's is taken as Qt Quick draws it, with the items raster's widgets do not hold (a web guest's, a
// player's), where no more is asked than the screen's own pixels; larger, as any other node, the widgets draw it sharp
uint8_t *eui_snapshot(uint64_t id, double scale, int32_t *width, int32_t *height, size_t *length) {
  Node *n = node(id == 0 ? root : id);
  if (!n) return nullptr;
  // its own box (the window's, for the root), not what spills from it
  QRect box = id == 0 || n->top ? n->widget->rect() : QRect(QPoint(n->sx, n->sy), n->own.size());
  if (box.width() * scale < 0.5 || box.height() * scale < 0.5) return nullptr;
  QColor behind = Qt::white;
  for (Node *at = id == 0 ? n : node(n->parent); at; at = node(at->parent))
    if (at->background.isValid() && at->background.alpha() == 255) {
      behind = at->background;
      break;
    }
  QSize size(std::max(1, int(std::round(box.width() * scale))), std::max(1, int(std::round(box.height() * scale))));
  QImage img(size, QImage::Format_ARGB32);
  img.fill(behind);
  *width = size.width();
  *height = size.height();
  Win *in = winOf(id);
  if (in && in->surface && in->root == (id == 0 ? root : id) && scale <= in->surface->ratio() + 0.001) {
    QImage shown = in->surface->grab();
    if (!shown.isNull()) {
      shown.setDevicePixelRatio(1);
      if (shown.size() != size) shown = shown.scaled(size, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
      QPainter over(&img);
      over.drawImage(QPoint(0, 0), shown);
      over.end();
      return pngOf(img, length);
    }
  }
  QPainter p(&img);
  p.scale(scale, scale);
  n->widget->render(&p, QPoint(), QRegion(box), QWidget::DrawChildren);
  p.end();
  return pngOf(img, length);
}

// `bytes` (a picture, or an SVG document) drawn into a PNG `width` by `height`, in proportion and centred where
// `fit`, else filling it, over `fill` ("" clear); null where they are no picture
uint8_t *eui_picture(const uint8_t *bytes, size_t length, int32_t width, int32_t height, int32_t fit, const char *fill, size_t *out) {
  QByteArray data = svgSized(QByteArray(reinterpret_cast<const char *>(bytes), qsizetype(length)));
  QImage canvas(width, height, QImage::Format_ARGB32);
  QColor ground = parseColor(str(fill));
  canvas.fill(ground.isValid() ? ground : QColor(Qt::transparent));
  QPainter p(&canvas);
  p.setRenderHint(QPainter::Antialiasing);
  p.setRenderHint(QPainter::SmoothPixmapTransform);
  QSvgRenderer svg(data);
  QSizeF natural;
  QImage raster;
  if (svg.isValid()) natural = svg.defaultSize();
  else if (raster.loadFromData(data)) natural = raster.size();
  else return nullptr;
  QRectF at(0, 0, width, height);
  if (fit && natural.width() > 0 && natural.height() > 0) {
    double k = std::min(width / natural.width(), height / natural.height());
    QSizeF s = natural * k;
    at = QRectF((width - s.width()) / 2, (height - s.height()) / 2, s.width(), s.height());
  }
  if (svg.isValid()) svg.render(&p, at);
  else p.drawImage(at, raster);
  p.end();
  return pngOf(canvas, out);
}

void eui_free_bytes(uint8_t *bytes) { free(bytes); }

}  // extern "C"


namespace eui {
namespace {

// the quick renderer's window of popup `id` let go, once the loop comes round (it may be telling of itself now)
void popupGone(uint64_t id) {
  View *v = popupViews.take(id);
  Surface *s = popupSurfaces.take(id);
  if (!v) return;
  if (s) s->show(0);
  QTimer::singleShot(0, [v, s] {
    delete v;
    delete s;
  });
}

// a popup losing the focus (another window taken, a click outside it): EUI_POPUP on its node
class PopupWatch : public QObject {
public:
  bool eventFilter(QObject *o, QEvent *e) override {
    // (told a turn later: the program shuts the popup as it hears it, taking its window apart, and Qt may still be hiding
    // that window here, as when the app quits with the popup open, which crashed in QWindowPrivate::setVisible)
    if (e->type() == QEvent::WindowDeactivate) {
      const uint64_t id = idOf(o);
      QTimer::singleShot(0, qApp, [id] {
        if (node(id)) emitEvent(id, EUI_POPUP, 0, 0);
      });
    }
    return false;
  }
};
PopupWatch *popups = nullptr;   // made with the first popup, on the thread that draws (no QObject before the application)

}  // namespace
}  // namespace eui

// ---- popups beside the tray icon (TrayPopover), and what the tray needs of Qt ----------------------------------------

extern "C" {

// whether the app goes on with its window closed (a tray icon shown), or ends with it
void eui_keep_running(int32_t on) { keepRunning = on != 0; }

// the free area of the screen at a point (x below 0: the main screen), as x, y, width, height in out[0..3]
void eui_screen_area(int32_t x, int32_t y, int32_t *out) {
  QScreen *s = x < 0 ? QGuiApplication::primaryScreen() : QGuiApplication::screenAt(QPoint(x, y));
  if (!s) s = QGuiApplication::primaryScreen();
  QRect r = s ? s->availableGeometry() : QRect(0, 0, 1920, 1080);
  out[0] = r.x();
  out[1] = r.y();
  out[2] = r.width();
  out[3] = r.height();
}

// a node in a window of its own with no frame, at `x`, `y` on the screen and `width` by `height`, over the others and
// with the focus (on), or back out of it (off). EUI_POPUP on it as it loses the focus.
void eui_popup(uint64_t id, int32_t x, int32_t y, int32_t width, int32_t height, int32_t on) {
  Node *n = node(id);
  if (!n) return;
  if (on) {
    eui_remove(id);
    if (!n->popup) {
      n->popup = true;
      n->widget->setParent(nullptr, Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint);
      if (!popups) popups = new PopupWatch;
      n->widget->installEventFilter(popups);
    }
    n->widget->setGeometry(x, y, width, height);
    // the quick renderer's: a window of its own drawn by a view of its own, its widget the model of its input as a
    // window's root is (DESIGN.md: "Embeds on Quick")
    if (view) {
      View *&v = popupViews[id];
      Surface *&s = popupSurfaces[id];
      if (!v) {
        v = quickView(n->widget, &s);
        if (v) {
          auto *q = static_cast<QQuickWindow *>(s->native());
          q->setFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint);
          q->setProperty("euiPopup", QVariant::fromValue<qulonglong>(id));
          v->rooted(id);
        }
      }
      if (v) {
        s->resize(width, height);
        s->move(x, y);
        s->show(2);
        return;
      }
      popupViews.remove(id);
      popupSurfaces.remove(id);
    }
    n->widget->show();
    n->widget->raise();
    n->widget->activateWindow();
  } else if (n->popup) {
    n->popup = false;
    n->widget->removeEventFilter(popups);
    popupGone(id);
    n->widget->hide();
    // a window no longer (quickView asked for one of its own): kept native, it made `limbo` native as it went back there
    // and every node made after it too, and Qt hands a move with no button down to the window, never to a native child,
    // so nothing made since heard the pointer over it
    n->widget->setAttribute(Qt::WA_NativeWindow, false);
    n->widget->setAttribute(Qt::WA_DontShowOnScreen, false);
    n->widget->setParent(limbo, Qt::Widget);
  }
}

// a PNG's (or any picture's) pixels, ARGB row by row, given back with eui_free_bytes; null where they are no picture
int32_t *eui_decode(const uint8_t *bytes, size_t length, int32_t *width, int32_t *height) {
  QImage img;
  if (!img.loadFromData(bytes, int(length))) return nullptr;
  img = img.convertToFormat(QImage::Format_ARGB32);
  *width = img.width();
  *height = img.height();
  auto *out = static_cast<int32_t *>(malloc(size_t(img.width()) * img.height() * 4));
  for (int y = 0; y < img.height(); y++) memcpy(out + y * img.width(), img.constScanLine(y), size_t(img.width()) * 4);
  return out;
}

}  // extern "C"

extern "C" {

// a press and a release of the primary button at the root's point `x`, `y`, on the widget Qt finds there, as a mouse's
// would be (in this window only): the layer's own targeting checked, transforms and all
int32_t eui_test_point(double x, double y) {
  Node *r = node(testRoot());
  if (!r) return 0;
  QWidget *at = r->widget->childAt(QPoint(int(x), int(y)));
  if (!at) at = r->widget;
  QPointF local = at->mapFrom(r->widget, QPointF(x, y));
  QPointF global = r->widget->mapToGlobal(QPointF(x, y));
  QMouseEvent down(QEvent::MouseButtonPress, local, global, Qt::LeftButton, Qt::LeftButton, Qt::NoModifier);
  QMouseEvent up(QEvent::MouseButtonRelease, local, global, Qt::LeftButton, Qt::NoButton, Qt::NoModifier);
  static ulong stamp = 0;
  down.setTimestamp(++stamp);
  up.setTimestamp(++stamp);
  // handed to the layer's own hearing of input directly: the application's filters run only on the thread Qt takes
  // for its main one, which a spec runner's is not
  input->eventFilter(at, &down);
  input->eventFilter(at, &up);
  return 1;
}

}  // extern "C"

extern "C" {

// the primary button pressed, moved held, released or pressed again (a double click) at the root's point `x`, `y`, to the
// widget under it, and the move and the release to the one pressed, as Qt's grab of the mouse sends them
int32_t eui_test_mouse(int32_t kind, double x, double y, int32_t modifiers) {
  Node *r = node(testRoot());
  if (!r) return 0;
  static QPointer<QWidget> pressed;
  QWidget *at = r->widget->childAt(QPoint(int(x), int(y)));
  if (!at) at = r->widget;
  QWidget *target = (kind == 2 || kind == 3) && pressed ? pressed.data() : at;
  QPointF local = target->mapFrom(r->widget, QPointF(x, y));
  QEvent::Type type = kind == 1 ? QEvent::MouseButtonPress : kind == 4 ? QEvent::MouseButtonDblClick
                      : kind == 2 ? QEvent::MouseMove : QEvent::MouseButtonRelease;
  Qt::KeyboardModifiers held;
  if (modifiers & 1) held |= Qt::ControlModifier;
  if (modifiers & 2) held |= Qt::MetaModifier;
  if (modifiers & 4) held |= Qt::AltModifier;
  if (modifiers & 8) held |= Qt::ShiftModifier;
  // a finger's, as Qt makes a mouse's press of a tap on a touch screen
  static QPointingDevice finger("everyui-test-finger", 1, QInputDevice::DeviceType::TouchScreen,
                                QPointingDevice::PointerType::Finger, QInputDevice::Capability::Position, 10, 0);
  QMouseEvent e(type, local, r->widget->mapToGlobal(QPointF(x, y)), kind == 2 ? Qt::NoButton : Qt::LeftButton,
                kind == 3 ? Qt::NoButton : Qt::LeftButton, held,
                modifiers & 16 ? &finger : QPointingDevice::primaryPointingDevice());
  static ulong stamp = 1ul << 30;   // apart from eui_test_point's, so no event of one is taken for one already heard
  e.setTimestamp(++stamp);
  if (kind == 1 || kind == 4) pressed = target;
  if (kind == 3) pressed = nullptr;
  return input->eventFilter(target, &e) ? 1 : 0;
}

}  // extern "C"

extern "C" {

// the window's native id now (0 where it has none), and how many times its native surface was let go since it was
// first made: a window made again or hidden on the way (eui_test_window in everyui.h)
uint64_t eui_test_window(int32_t *lost) {
  *lost = surfacesLost;
  if (Win *t = winOf(testTarget); t && t->surface) {   // the quick renderer's window
    QWindow *w = t->surface->native();
    return w && t->surface->visible() ? uint64_t(w->winId()) : 0;
  }
  return testTop() && testTop()->windowHandle() && testTop()->isVisible() ? uint64_t(testTop()->winId()) : 0;
}

// The window a person's input reaches: the one on the screen, raster's or the quick renderer's (whose own hands it to
// raster's widgets, as the system hands it raster's). The hooks below hand it events there, as the system does, so
// they drive either renderer the way a person's input would (eui_test_window_* in everyui.h).
// (the window the hooks address, eui_test_target: the quick renderer's through its surface)
static QWindow *shownWindow() {
  QWidget *top = testTop();
  if (!top) return nullptr;
  if (Win *t = winOf(testTarget); t && t->surface) return t->surface->native();
  top->winId();
  return top->windowHandle();
}

static Qt::KeyboardModifiers heldOf(int32_t modifiers) {
  Qt::KeyboardModifiers held;
  if (modifiers & 1) held |= Qt::ControlModifier;
  if (modifiers & 2) held |= Qt::MetaModifier;
  if (modifiers & 4) held |= Qt::AltModifier;
  if (modifiers & 8) held |= Qt::ShiftModifier;
  return held;
}

// a touch screen's finger, as the system names the device a touch (and the mouse Qt makes of it) comes from
static const QPointingDevice *touchScreen() {
  static QPointingDevice *finger = new QPointingDevice("everyui-test-touchscreen", 7, QInputDevice::DeviceType::TouchScreen,
    QPointingDevice::PointerType::Finger, QInputDevice::Capability::Position | QInputDevice::Capability::Area, 10, 0);
  return finger;
}

static ulong windowStamp() {
  static ulong stamp = 1ul << 40;   // apart from the other hooks'
  return ++stamp;
}

// a press (1) or a release (3) of the primary button at the window's point `x`, `y`, handed to the window itself, as
// the system hands it a mouse's: Qt finds the widget under the point and the layer hears it on its way, so what lies on
// top there, an overlay or an embed's web view, takes it as it would take a real one (in this window only)
int32_t eui_test_window_mouse(int32_t kind, double x, double y) {
  return eui_test_window_pointer(kind == 1 ? 1 : 3, x, y, 1, 0);
}

// whether the application's event filters hear the events of its own thread's objects: Qt runs them only on the thread it
// takes for its main one (the first to touch Qt), which is the application's in a program but not in Scala Native's
// spec runner, where the layer's own hearing of input (`input`) heard nothing an event sent to the window carried
static bool filtersHeard() {
#if QT_VERSION >= QT_VERSION_CHECK(6, 8, 0)
  return QThread::isMainThread();
#else
  return true;
#endif
}

// while eui_test_window_pointer hands the window an event where the filters are not heard: each widget Qt delivers it
// to on the application's thread handed to the layer's input first, as the application's filter hands it in a program
// (Qt's notify hook, QInternal's EventNotifyCallback, which runs on every thread: the window itself is passed over,
// so Qt finds the widget under the point as it does)
static bool sendingPointer = false;
static bool pointerHook(void **data) {
  QObject *o = static_cast<QObject *>(data[0]);
  if (!sendingPointer || !app || !input || !o || !o->isWidgetType() || QThread::currentThread() != app->thread())
    return false;
  if (!input->eventFilter(o, static_cast<QEvent *>(data[1]))) return false;
  *static_cast<bool *>(data[2]) = true;
  return true;
}
// whether `pointerHook` is wanted (the filters not heard here), put in place the first time it is asked, once
static bool pointerHooked() {
  static const bool hooked = !filtersHeard() && QInternal::registerCallback(QInternal::EventNotifyCallback, pointerHook);
  return hooked;
}

// the pointer at the window's point `x`, `y`: pressed (1), moved (2), released (3), pressed as a double click's second
// (4: as Qt gives it, its MouseButtonDblClick), come into the window (5) or gone from it (6); `button` 1 primary, 2
// secondary, 3 middle, 4 back, 5 forward (none for a move); `modifiers` as eui_test_chord's, and 16 for a finger's, the
// mouse Qt makes of a touch no widget took. The buttons held are kept from one call to the next, as a mouse holds them.
// Whether the window took it.
int32_t eui_test_window_pointer(int32_t kind, double x, double y, int32_t button, int32_t modifiers) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  static Qt::MouseButtons held;
  const QPointF at(x, y), global = w->mapToGlobal(at);
  if (kind == 5) {
    QEnterEvent e(at, at, global);
    e.setTimestamp(windowStamp());
    QCoreApplication::sendEvent(w, &e);
    return 1;
  }
  if (kind == 6) {
    QEvent e(QEvent::Leave);
    QCoreApplication::sendEvent(w, &e);
    return 1;
  }
  // (where the screen has a popup of the app's over the point, a web page's dropdown, its own window, it is the
  // popup's, as the system gives a mouse's to the window on top: 2)
  QPointF to = at;
  int32_t taken = 1;
  for (QWindow *p : QGuiApplication::topLevelWindows())
    if (p != w && p->isVisible() && (p->type() == Qt::Popup || p->type() == Qt::ToolTip) &&
        p->geometry().contains(global.toPoint())) {
      w = p;
      to = p->mapFromGlobal(global);
      taken = 2;
      break;
    }
  const Qt::MouseButton b = button == 1 ? Qt::LeftButton : button == 2 ? Qt::RightButton : button == 3 ? Qt::MiddleButton
                            : button == 4 ? Qt::BackButton : button == 5 ? Qt::ForwardButton : Qt::NoButton;
  QEvent::Type type = kind == 1 ? QEvent::MouseButtonPress : kind == 4 ? QEvent::MouseButtonDblClick
                      : kind == 2 ? QEvent::MouseMove : QEvent::MouseButtonRelease;
  if (kind == 1 || kind == 4) held |= b;
  else if (kind == 3) held &= ~Qt::MouseButtons(b);
  QMouseEvent e(type, to, to, global, kind == 2 ? Qt::NoButton : b, held, heldOf(modifiers),
                modifiers & 16 ? touchScreen() : QPointingDevice::primaryPointingDevice());
  e.setTimestamp(windowStamp());
  // (where the filters are not heard, handed to the layer's input as they would hand it: `pointerHook`)
  sendingPointer = pointerHooked();
  QCoreApplication::sendEvent(w, &e);
  sendingPointer = false;
  return e.isAccepted() ? taken : 0;
}

// a wheel's turn of `dy` pixels (a touchpad's, down for more than 0) at the window's point `x`, `y`, handed to the window
// as eui_test_window_mouse hands a press
int32_t eui_test_window_wheel(double x, double y, double dy) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QPointF at(x, y);
  QWheelEvent e(at, w->mapToGlobal(at), QPoint(0, int(-dy)), QPoint(0, int(-dy * 3)), Qt::NoButton, Qt::NoModifier,
                Qt::NoScrollPhase, false, Qt::MouseEventSynthesizedBySystem);
  e.setTimestamp(windowStamp());
  QCoreApplication::sendEvent(w, &e);
  return e.isAccepted() ? 1 : 0;
}

// a mouse wheel's turn of `notches` (down for more than 0) at the window's point `x`, `y`, with `modifiers` held, handed
// to the window as eui_test_notch hands one to the layer: its angle alone (X11), or with the compositor's `pixels` for it
// (Wayland), with no phase, from the mouse itself
int32_t eui_test_window_notch(double x, double y, double notches, double pixels, int32_t modifiers) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QPointF at(x, y);
  QWheelEvent e(at, w->mapToGlobal(at), QPoint(0, int(std::lround(-pixels))), QPoint(0, int(std::lround(-notches * 120))),
                Qt::NoButton, heldOf(modifiers), Qt::NoScrollPhase, false, Qt::MouseEventNotSynthesized);
  e.setTimestamp(windowStamp());
  QCoreApplication::sendEvent(w, &e);
  return e.isAccepted() ? 1 : 0;
}

// a sideways wheel's turn of `notches` (its buttons 6 and 7, right for more than 0), as eui_test_window_notch hands one
// down: its angle across alone (X11), or with the compositor's `pixels` across beside it (Wayland)
int32_t eui_test_window_notch_across(double x, double y, double notches, double pixels, int32_t modifiers) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QPointF at(x, y);
  QWheelEvent e(at, w->mapToGlobal(at), QPoint(int(std::lround(-pixels)), 0), QPoint(int(std::lround(-notches * 120)), 0),
                Qt::NoButton, heldOf(modifiers), Qt::NoScrollPhase, false, Qt::MouseEventNotSynthesized);
  e.setTimestamp(windowStamp());
  QCoreApplication::sendEvent(w, &e);
  return e.isAccepted() ? 1 : 0;
}

// a touchpad's turn of `dx` across and `dy` down (right and down for more than 0), in its own pixels, from the system, handed
// to the window as eui_test_window_wheel hands one down
int32_t eui_test_window_pan(double x, double y, double dx, double dy) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QPointF at(x, y);
  QWheelEvent e(at, w->mapToGlobal(at), QPoint(int(-dx), int(-dy)), QPoint(int(-dx * 3), int(-dy * 3)), Qt::NoButton,
                Qt::NoModifier, Qt::NoScrollPhase, false, Qt::MouseEventSynthesizedBySystem);
  e.setTimestamp(windowStamp());
  QCoreApplication::sendEvent(w, &e);
  return e.isAccepted() ? 1 : 0;
}

// a touchpad device of the specs' own, as X11 names one (and as Wayland names the seat's one device)
static const QPointingDevice *testTouchpad() {
  static const QPointingDevice *touchpad =
      new QPointingDevice(QStringLiteral("everyui test touchpad"), 1ll << 40, QInputDevice::DeviceType::TouchPad,
                          QPointingDevice::PointerType::Finger,
                          QInputDevice::Capability::Position | QInputDevice::Capability::Scroll, 2, 2);
  return touchpad;
}

// a turn down at the window's point `x`, `y` as any platform may hand one, to the window as eui_test_window_notch hands a
// notch: `angle` in Qt's eighths of a degree (120 a notch, 15 a high-resolution wheel's eighth of one, 180 a notch under
// KDE's ScrollFactor of 1.5; 0 none) and `pixels` beside it (0 none), each in whole units as Qt's event holds them,
// down for more than 0; `how` its bits: 1 in a phase (ScrollUpdate, a finger's scroll), 2 from the system
// (MouseEventSynthesizedBySystem, Wayland's finger or continuous source), 4 from a device named a touchpad (X11's
// XInput2), 8 as Wayland hands every turn: from the seat's one device, named a touchpad wherever the compositor offers
// pointer gestures, the platform taken for Wayland while it goes (`Input::seatFaked`)
int32_t eui_test_window_turn(double x, double y, double angle, double pixels, int32_t how) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QPointF at(x, y);
  const bool seat = how & 8;
  QWheelEvent e(at, w->mapToGlobal(at), QPoint(0, int(std::lround(-pixels))), QPoint(0, int(std::lround(-angle))),
                Qt::NoButton, Qt::NoModifier, (how & 1) ? Qt::ScrollUpdate : Qt::NoScrollPhase, false,
                (how & 2) ? Qt::MouseEventSynthesizedBySystem : Qt::MouseEventNotSynthesized,
                (how & 4) || seat ? testTouchpad() : QPointingDevice::primaryPointingDevice());
  e.setTimestamp(windowStamp());
  const int was = Input::seatFaked;
  Input::seatFaked = seat ? 1 : 0;
  // (where the filters are not heard, handed to the layer's input as they would hand it, as eui_test_window_pointer)
  sendingPointer = pointerHooked();
  QCoreApplication::sendEvent(w, &e);
  sendingPointer = false;
  Input::seatFaked = was;
  return e.isAccepted() ? 1 : 0;
}

// words typed, a key pressed and released for each character, handed to the window, which gives them to what has the
// focus as it gives a keyboard's (an embed's web view among them)
int32_t eui_test_window_type(const char *text) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  for (QChar ch : str(text)) {
    // its key as a keyboard names it, where it has one (a letter, a digit, a space: what a web page reads as `code`)
    const QChar u = ch.toUpper();
    const int key = (u >= u'A' && u <= u'Z') || (u >= u'0' && u <= u'9') || u == u' ' ? int(u.unicode()) : 0;
    QKeyEvent down(QEvent::KeyPress, key, Qt::NoModifier, QString(ch));
    QKeyEvent up(QEvent::KeyRelease, key, Qt::NoModifier, QString(ch));
    down.setTimestamp(windowStamp());
    up.setTimestamp(windowStamp());
    QCoreApplication::sendEvent(w, &down);
    QCoreApplication::sendEvent(w, &up);
  }
  return 1;
}

// the key `name` (the web's name: Tab, Enter, Escape, Backspace, Delete, the arrows, Home, End, PageUp, PageDown,
// ContextMenu, BrowserBack, BrowserForward, F1 to F24, Shift, Control, Alt or Meta on its own, a character) with
// `modifiers` held (as eui_test_chord's) pressed (`kind` 1), released (0) or both (2), handed to the window as the
// system hands a keyboard's: the focus object asked first whether it overrides a shortcut (as Qt's shortcut map asks
// it), then the key to the window, which gives it to what has the focus. Whether the key was one this knows.
int32_t eui_test_window_key(const char *name, int32_t modifiers, int32_t kind) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QString n = str(name);
  static const QHash<QString, int> named = {
    {"Enter", Qt::Key_Return}, {"Tab", Qt::Key_Tab}, {"Escape", Qt::Key_Escape}, {"Backspace", Qt::Key_Backspace},
    {"Delete", Qt::Key_Delete}, {"Insert", Qt::Key_Insert}, {"ArrowUp", Qt::Key_Up}, {"ArrowDown", Qt::Key_Down},
    {"ArrowLeft", Qt::Key_Left}, {"ArrowRight", Qt::Key_Right}, {"Home", Qt::Key_Home}, {"End", Qt::Key_End},
    {"PageUp", Qt::Key_PageUp}, {"PageDown", Qt::Key_PageDown}, {"ContextMenu", Qt::Key_Menu},
    {"BrowserBack", Qt::Key_Back}, {"BrowserForward", Qt::Key_Forward}, {" ", Qt::Key_Space},
    {"Shift", Qt::Key_Shift}, {"Control", Qt::Key_Control}, {"Alt", Qt::Key_Alt}, {"Meta", Qt::Key_Meta}};
  const Qt::KeyboardModifiers held = heldOf(modifiers);
  int key = named.value(n, 0);
  if (!key && n.size() > 1 && n[0] == u'F' && n.mid(1).toInt() >= 1 && n.mid(1).toInt() <= 24) key = Qt::Key_F1 + n.mid(1).toInt() - 1;
  if (!key && n.size() == 1) key = int(n[0].toUpper().unicode());
  if (!key) return 0;
  if (key == Qt::Key_Tab && (held & Qt::ShiftModifier)) key = Qt::Key_Backtab;   // as Qt names Shift+Tab
  QString text;
  if (!(held & (Qt::ControlModifier | Qt::AltModifier | Qt::MetaModifier))) {
    if (n.size() == 1) text = (held & Qt::ShiftModifier) ? n.toUpper() : n;
    else if (key == Qt::Key_Return) text = "\r";
    else if (key == Qt::Key_Tab) text = "\t";
    else if (key == Qt::Key_Backspace) text = "\b";
    else if (key == Qt::Key_Escape) text = QString(QChar(27));
  }
  if (kind == 1 || kind == 2) {
    QKeyEvent over(QEvent::ShortcutOverride, key, held, text);
    over.setTimestamp(windowStamp());
    QObject *focus = w->focusObject();
    QCoreApplication::sendEvent(focus ? focus : w, &over);
    QKeyEvent down(QEvent::KeyPress, key, held, text);
    down.setTimestamp(windowStamp());
    QCoreApplication::sendEvent(w, &down);
  }
  if (kind == 0 || kind == 2) {
    QKeyEvent up(QEvent::KeyRelease, key, held, text);
    up.setTimestamp(windowStamp());
    QCoreApplication::sendEvent(w, &up);
  }
  return 1;
}

// an input method's words for what has the window's focus, as the platform's input method gives them (IBus, fcitx5):
// `preedit` shown under composition (its caret at its end) where not null, then `commit` committed where not empty.
// Then `out`: whether the focus object takes an input method, and where the input method puts its candidates, the
// caret's box in the window (x, y, width, height: the focus object's own, through the input method's transform where
// the window has the system's focus, as the platform reads it). Whether the window had a focus object to give them to.
int32_t eui_test_window_ime(const char *preedit, const char *commit, double *out) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  QObject *focus = w->focusObject();
  for (int i = 0; i < 5; i++) out[i] = 0;
  if (!focus) return 0;
  if (preedit) {
    const QString p = str(preedit);
    QTextCharFormat under;
    under.setFontUnderline(true);
    QList<QInputMethodEvent::Attribute> marks{{QInputMethodEvent::TextFormat, 0, int(p.size()), under},
                                               {QInputMethodEvent::Cursor, int(p.size()), 1, QVariant()}};
    QInputMethodEvent e(p, marks);
    QCoreApplication::sendEvent(focus, &e);
  }
  if (commit && *commit) {
    QInputMethodEvent e;
    e.setCommitString(str(commit));
    QCoreApplication::sendEvent(focus, &e);
  }
  QInputMethodQueryEvent q(Qt::ImEnabled | Qt::ImCursorRectangle);
  QCoreApplication::sendEvent(focus, &q);
  out[0] = q.value(Qt::ImEnabled).toBool() ? 1 : 0;
  QRectF r = q.value(Qt::ImCursorRectangle).toRectF();
  if (QGuiApplication::focusWindow() == w) r = QGuiApplication::inputMethod()->cursorRectangle();
  else if (auto *fw = qobject_cast<QWidget *>(focus)) r.translate(fw->mapTo(fw->window(), QPoint(0, 0)));
  out[1] = r.x();
  out[2] = r.y();
  out[3] = r.width();
  out[4] = r.height();
  return 1;
}

// a finger on the window's point `x`, `y`: put down (1), moved (2), lifted (3), handed to the window as the system hands
// a touch screen's; where nothing took the touch, the mouse Qt makes of it (its press, move or release of the primary
// button, from the touch screen) handed after it, as Qt does for any window. Whether the touch itself was taken.
int32_t eui_test_window_touch(int32_t kind, double x, double y) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  const QPointF at(x, y), global = w->mapToGlobal(at);
  const QEventPoint::State state = kind == 1 ? QEventPoint::State::Pressed : kind == 3 ? QEventPoint::State::Released
                                   : QEventPoint::State::Updated;
  QEventPoint point(1, state, at, global);
  QTouchEvent t(kind == 1 ? QEvent::TouchBegin : kind == 3 ? QEvent::TouchEnd : QEvent::TouchUpdate, touchScreen(),
                Qt::NoModifier, {point});
  t.setTimestamp(windowStamp());
  t.setAccepted(false);
  QCoreApplication::sendEvent(w, &t);
  if (t.isAccepted()) return 1;
  QMouseEvent m(kind == 1 ? QEvent::MouseButtonPress : kind == 3 ? QEvent::MouseButtonRelease : QEvent::MouseMove, at, at,
                global, kind == 2 ? Qt::NoButton : Qt::LeftButton, kind == 3 ? Qt::NoButton : Qt::LeftButton,
                Qt::NoModifier, touchScreen());
  m.setTimestamp(windowStamp());
  QCoreApplication::sendEvent(w, &m);
  return 0;
}

// files dragged from a file manager over the window's point `x`, `y`: come over the window (1), moved (2), gone (3),
// dropped (4), `paths` a line each, handed to the window as the system hands a drag (in this window only); whether
// what is under the point takes them
int32_t eui_test_window_drop(int32_t kind, double x, double y, const char *paths) {
  QWindow *w = shownWindow();
  if (!w) return 0;
  static QMimeData *files = nullptr;
  if (kind == 1) {
    delete files;
    files = new QMimeData;
    QList<QUrl> urls;
    for (const QString &p : str(paths).split('\n', Qt::SkipEmptyParts)) urls << QUrl::fromLocalFile(p);
    files->setUrls(urls);
  }
  if (!files) return 0;
  const QPoint at = QPointF(x, y).toPoint();
  if (kind == 3) {
    QDragLeaveEvent e;
    QCoreApplication::sendEvent(w, &e);
    return 1;
  }
  if (kind == 4) {
    QDropEvent e(QPointF(at), Qt::CopyAction, files, Qt::NoButton, Qt::NoModifier);
    QCoreApplication::sendEvent(w, &e);
    return e.isAccepted() ? 1 : 0;
  }
  QDragMoveEvent e(at, Qt::CopyAction, files, Qt::LeftButton, Qt::NoModifier, kind == 1 ? QEvent::DragEnter : QEvent::DragMove);
  QCoreApplication::sendEvent(w, &e);
  return e.isAccepted() ? 1 : 0;
}

// the system's focus taken away from the app's windows by another window (`away` 1: one of the hook's own, small, in a
// corner of the screen, shown and activated, as Alt+Tab to another app does) or given back to the window on the screen
// (0: that window let go, the app's window activated); whether a window is in front
int32_t eui_test_window_away(int32_t away) {
  static QWindow *other = nullptr;
  QWindow *w = shownWindow();
  if (away) {
    if (!other) {
      other = new QWindow;
      other->setTitle("everyui-test-away");
      other->setGeometry(0, 0, 32, 32);
    }
    other->show();
    other->requestActivate();
    return 1;
  }
  if (other) {
    other->hide();
    delete other;
    other = nullptr;
  }
  if (!w) return 0;
  w->requestActivate();
  return 1;
}

// the cursor the window on the screen shows now (a Qt::CursorShape: 0 the arrow, 4 the I-beam, 13 the pointing hand)
int32_t eui_test_window_cursor() {
  QWindow *w = shownWindow();
  return w ? int32_t(w->cursor().shape()) : -1;
}

void eui_plain_tips(int32_t held) {
  plainTipsHeld = held != 0;
  if (plainTipsHeld) QToolTip::hideText();
}

// the platform's own plain tip showing: its words, "" where none shows
char *eui_test_tooltip() {
  return strdup(QToolTip::isVisible() ? QToolTip::text().toUtf8().constData() : "");
}

// a menu or another popup open over the window (a field's context menu): 1 where one is, and in `out` its corner in the
// window's coordinates (from the window's on the screen) and how many entries it has (a menu's actions, its separators
// not counted)
int32_t eui_test_window_popup(double *out) {
  QWindow *w = shownWindow();
  QWidget *p = QApplication::activePopupWidget();
  out[0] = out[1] = out[2] = 0;
  if (!w || !p) return 0;
  const QPoint corner = p->mapToGlobal(QPoint(0, 0)) - w->mapToGlobal(QPoint(0, 0));
  out[0] = corner.x();
  out[1] = corner.y();
  int entries = 0;
  for (QAction *a : p->actions())
    if (!a->isSeparator() && a->isVisible()) entries++;
  out[2] = entries;
  return 1;
}

// the node with the keyboard's focus as the window gives keys (its focus object's), 0 where none has; `active` 1 where
// the window has the system's focus and its widgets are the application's active ones (their carets blink)
uint64_t eui_test_window_focus(int32_t *active) {
  QWindow *w = shownWindow();
  *active = w && QGuiApplication::focusWindow() == w && QApplication::activeWindow() == testTop() ? 1 : 0;
  if (!w) return 0;
  for (QObject *o = w->focusObject(); o; o = o->parent())
    if (uint64_t id = idOf(o)) return id;
  return 0;
}

}  // extern "C"

extern "C" {

// a touchpad's scroll of `dx` and `dy` pixels at the root's point `x`, `y`, as `eui_test_point` presses (in this window
// only), in a phase and from the system, as Wayland gives a finger's: heard by the layer, and where it took none of it, by the widget there, as Qt would hand it on (a box of lines
// scrolling its words); whether the layer took it
int32_t eui_test_wheel(double x, double y, double dx, double dy) {
  Node *r = node(testRoot());
  if (!r) return 0;
  QWidget *at = r->widget->childAt(QPoint(int(x), int(y)));
  if (!at) at = r->widget;
  QPointF local = at->mapFrom(r->widget, QPointF(x, y));
  QWheelEvent e(local, r->widget->mapToGlobal(QPointF(x, y)), QPoint(int(-dx), int(-dy)), QPoint(int(-dx * 3), int(-dy * 3)),
                Qt::NoButton, Qt::NoModifier, Qt::ScrollUpdate, false, Qt::MouseEventSynthesizedBySystem);
  static ulong stamp = 0;
  e.setTimestamp(++stamp);   // each one new to the layer's hearing, which skips an event offered twice
  if (input->eventFilter(at, &e)) return 1;
  QApplication::sendEvent(at, &e);
  return 0;
}

// a mouse wheel's turn of `notches` (down for more than 0) at the root's point `x`, `y`, as eui_test_wheel hands a
// touchpad's: as X11 gives it (`pixels` 0, its angle alone), or as Wayland does (the compositor's `pixels` for it beside
// its angle, with no phase, from no touchpad); whether the layer took it
int32_t eui_test_notch(double x, double y, double notches, double pixels) {
  Node *r = node(testRoot());
  if (!r) return 0;
  QWidget *at = r->widget->childAt(QPoint(int(x), int(y)));
  if (!at) at = r->widget;
  QPointF local = at->mapFrom(r->widget, QPointF(x, y));
  QWheelEvent e(local, r->widget->mapToGlobal(QPointF(x, y)), QPoint(0, int(std::lround(-pixels))),
                QPoint(0, int(std::lround(-notches * 120))), Qt::NoButton, Qt::NoModifier, Qt::NoScrollPhase, false,
                Qt::MouseEventNotSynthesized);
  static ulong stamp = 1ul << 43;
  e.setTimestamp(++stamp);
  if (input->eventFilter(at, &e)) return 1;
  QApplication::sendEvent(at, &e);
  return 0;
}

// a turn down at the root's point `x`, `y` as any platform may give one, handed to the layer as eui_test_notch hands a
// notch: `angle` in Qt's eighths of a degree (120 a notch, 15 a high-resolution wheel's eighth of one; 0 none), `pixels`
// beside it (0 none), down for more than 0; `how` its bits as eui_test_window_turn's: 1 in a phase (ScrollUpdate, a
// finger's scroll), 2 from the system (MouseEventSynthesizedBySystem, Wayland's finger or continuous source), 4 from
// a device that is a touchpad (QPointingDevice's TouchPad, as X11 names one), 8 as Wayland hands every turn, from the
// seat's one device named a touchpad; whether the layer took it
int32_t eui_test_turn(double x, double y, double angle, double pixels, int32_t how) {
  Node *r = node(testRoot());
  if (!r) return 0;
  const bool seat = how & 8;
  QWidget *at = r->widget->childAt(QPoint(int(x), int(y)));
  if (!at) at = r->widget;
  QPointF local = at->mapFrom(r->widget, QPointF(x, y));
  QWheelEvent e(local, r->widget->mapToGlobal(QPointF(x, y)), QPoint(0, int(std::lround(-pixels))),
                QPoint(0, int(std::lround(-angle))), Qt::NoButton, Qt::NoModifier,
                (how & 1) ? Qt::ScrollUpdate : Qt::NoScrollPhase, false,
                (how & 2) ? Qt::MouseEventSynthesizedBySystem : Qt::MouseEventNotSynthesized,
                (how & 4) || seat ? testTouchpad() : QPointingDevice::primaryPointingDevice());
  static ulong stamp = 3ul << 43;
  e.setTimestamp(++stamp);
  const int was = Input::seatFaked;
  Input::seatFaked = seat ? 1 : 0;
  const bool took = input->eventFilter(at, &e);
  if (!took) QApplication::sendEvent(at, &e);
  Input::seatFaked = was;
  return took ? 1 : 0;
}

// The system's network as Qt's network information says it (QNetworkInformation, Qt 6.1 on; its reachability, followed
// from the first time it is asked): 1 where there is one (the local network, a site's, or the internet's: what a
// browser's `navigator.onLine` takes for one), 0 where it is disconnected, -1 where nothing says (no backend loads: Qt
// built without one, no NetworkManager on the system bus; or it does not know). A spec's reachability stands in for the
// system's (`faked`), no backend loaded then.
static int reachableAs(int r) {
  return r == int(QNetworkInformation::Reachability::Unknown) ? -1
       : r == int(QNetworkInformation::Reachability::Disconnected) ? 0 : 1;
}
static int fakedReachability = -1;
static int lastOnline = -2;
// told where it changed: unknown is no change of the app's (it keeps what it had)
static void onlineSaid(int r, bool fake) {
  if (fake != (fakedReachability >= 0)) return;   // (the system's, once a spec's stands in for it: not heard)
  const int now = reachableAs(r);
  if (now < 0 || now == lastOnline) return;
  lastOnline = now;
  emitEvent(0, EUI_ONLINE, now, 0);
}
static QNetworkInformation *networkInformation() {
  static bool tried = false;
  if (!tried && fakedReachability < 0) {
    tried = true;
    if (QNetworkInformation::loadBackendByFeatures(QNetworkInformation::Feature::Reachability))
      if (QNetworkInformation *i = QNetworkInformation::instance())
        QObject::connect(i, &QNetworkInformation::reachabilityChanged, i,
                         [](QNetworkInformation::Reachability r) { onlineSaid(int(r), false); });
  }
  return fakedReachability < 0 ? QNetworkInformation::instance() : nullptr;
}

int32_t eui_online(void) {
  if (fakedReachability >= 0) return reachableAs(fakedReachability);
  QNetworkInformation *i = networkInformation();
  const int now = i ? reachableAs(int(i->reachability())) : -1;
  if (now >= 0) lastOnline = now;
  return now;
}

void eui_test_reachability(int32_t reachability) {
  fakedReachability = std::max(0, int(reachability));
  onlineSaid(fakedReachability, true);
}

int32_t eui_test_wheel_lines(int32_t lines) {
  QGuiApplication::styleHints()->setWheelScrollLines(lines);
  return QApplication::wheelScrollLines();
}

}  // extern "C"

extern "C" {

// the layer's events handled for `ms` milliseconds, for a spec with no loop running (D-Bus signals, timers); and what it
// asked of the window system sent and answered as a loop does as it waits (QGuiApplication::sync): X11's requests are
// flushed only as a loop is about to wait, which processEvents with a time never is, so a window moved under xcb (the
// quick renderer's runs) heard of its new place only once some other request went out
void eui_test_pump(double ms) {
  QElapsedTimer t;
  t.start();
  do {
    QGuiApplication::sync();
    QCoreApplication::processEvents(QEventLoop::AllEvents, 10);
  } while (t.elapsed() < qint64(ms));
}

}  // extern "C"

extern "C" {

// the pictures' cache: what it holds (kB, as counted: each picture's decoded bytes, a moving one's encoded ones, and
// what those being shown hold) and how many, its budget set (kB) where above 0
double eui_image_cache(int32_t *entries, double budget) {
  if (budget > 0) {
    pictureBudget = budget;
    roomForPictures();
  }
  *entries = int32_t(images.count() + svgs.size());
  return double(images.totalCost()) + filmsHold();
}

}  // extern "C"

// ---- what the renderers ask of the layer (everyui_qt_view.h) and raster's surface -------------------------------------

namespace eui {

Surface *surface = nullptr;
View *view = nullptr;
QuickCounts quickCounts;
bool releaseMove = false;

double zoomNow() { return zoom; }
double opacityNow(const Node &n) { return opacityOf(n); }
double rotationNow(const Node &n) { return rotationOf(n); }
bool turnsNow(const Node &n) { return rotationOf(n) != 0 || turnsOnItsOwn(n); }
QPointF scaleNow(const Node &n) { return scaleOf(n); }
bool shownNow(const Node &n) { return shown(n); }
bool leafNow(const Node &n) { return leafNode(n); }
bool lendsOpacityNow(const Node &n) { return lendsOpacity(n); }
bool reachesCornersNow(const Node &n) { return reachesCorners(n); }

void keepPicture(const QString &name, const QImage &image) {
  looks++;
  auto *made = new Picture(image);
  images.insert(name, made, made->kb());
}

void dropPicture(const QString &name) { images.remove(name); }

QImage pictureNow(const QString &name) {
  if (QImage *held = images.object(name)) return *held;
  return QImage(name);
}

QByteArray svgNow(const QString &name) { return svgOf(name); }
void blurNow(QImage &img, int radius) { blurImage(img, radius); }

void paintWordsNow(uint64_t id, QPainter &p) {
  if (Node *n = node(id); n && n->kind == EUI_TEXT) static_cast<EuiText *>(n->widget)->paintWords(p, 1.0);
}

void frameDueNow() {
  if (frameAsked) tick();
}

// as raster's window closes the frame its tick began as it paints, and says its first paint
void frameShownNow(QWidget *model) {
  firstPaint(winAt(model));
  if (pendingFrame) {
    double end = nowMs();
    Frame f = *pendingFrame;
    f.paint = end - (f.start + f.update);
    f.end = end;
    if (recording) frames.push_back(f);
    pendingFrame.reset();
  }
}

void motionsNow() { motionsLater(); }

// `w` shown or not, told where that changed (EUI_PRESENCE, the program's Platform.onAway and onResume): away while it
// is minimised, or while the system shows none of it once it has been on the screen (its window not exposed: X11
// unmaps a window on another workspace, as a window manager minimises one; a Wayland compositor says a window it shows
// nowhere is suspended, which Qt 6.7 and later hears; the program
// hiding it), and never as it closes (Window.onClose is that). A window covered by another is still exposed, and so not
// away. One only not exposed is away once that has lasted 250 ms, so a surface made again goes unremarked.
void presenceOf(Win *w, bool settled) {
  if (!w || w->closing || w->closed || !w->top) return;
  QWindow *h = w->surface ? w->surface->native() : w->top->windowHandle();
  if (!h) return;
  const bool exposed = h->isExposed() && h->isVisible();
  if (exposed) w->seen = true;
  // (minimised as the system says: on Wayland a client is never told, and Qt holds its own request to minimise for a
  // moment, then drops it, so there only the compositor's suspending it, its exposure, says)
  static const bool wayland = QGuiApplication::platformName().startsWith("wayland");
  const bool minimised = !wayland && ((h->windowStates() & Qt::WindowMinimized) || w->top->isMinimized());
  const bool away = minimised || (w->seen && !exposed);
  if (away == w->away) return;
  if (away && !minimised && !settled) {
    QPointer<QWidget> top = w->top;
    QTimer::singleShot(250, w->top, [top] {
      if (Win *now = top ? winAt(top) : nullptr) presenceOf(now, true);
    });
    return;
  }
  w->away = away;
  emitEvent(w->root, EUI_PRESENCE, away ? 0 : 1, 0);
}

bool closingNow(QWidget *model) {
  Win *w = winAt(model);
  const uint64_t r = w ? w->root : 0;
  if (!(w && w->leaving) && emitEvent(r, EUI_CLOSE, 0, 0)) return false;
  if (w) w->closing = true;
  emitEvent(r, EUI_CLOSE, 1, 0);
  return true;
}

void closedNow(QWidget *model) {
  if (Win *w = winAt(model); w && !w->closed) closed(w);
}

uint64_t rootNow(QWidget *model) {
  Win *w = winAt(model);
  return w ? w->root : 0;
}

namespace {

// raster's window: the EuiWindow, its widgets drawn into its backing store
class RasterSurface : public Surface {
public:
  QWindow *native() override {
    window->winId();
    return window->windowHandle();
  }
  void resize(int width, int height) override { window->resize(width, height); }
  void show(int shown) override {
    if (shown == 0) window->hide();
    else if (shown == 1) window->show();
    else if (shown == 2) {
      window->showNormal();
      window->raise();
      window->activateWindow();
    } else if (shown == 3) window->close();
    else if (shown == 4) window->showMaximized();
  }
  void move(int x, int y) override { window->move(x, y); }
  QRect frame() override { return window->frameGeometry(); }
  QSize size() override { return window->size(); }
  QRect restored() override { return window->normalGeometry(); }
  bool visible() override { return window->isVisible(); }
  bool active() override { return window->isActiveWindow(); }
  void title(const QString &t) override { window->setWindowTitle(t); }
  void icon(const QIcon &i) override { window->setWindowIcon(i); }
  double ratio() override { return window->devicePixelRatioF(); }
  QScreen *screen() override { return window->screen(); }
  void requestFrame() override {
    if (QWindow *wh = window->windowHandle()) wh->requestUpdate();
  }
  QImage grab() override {
    Node *r = node(root);
    if (!r) return QImage();
    grabbing = true;
    QImage all = r->widget->grab().toImage();
    grabbing = false;
    return all;
  }
  QImage shown() override { return grab(); }
  QString describe() override { return "Widgets (raster)"; }
};

}  // namespace

Surface *rasterSurface() { return new RasterSurface; }

// raster takes every window back from a renderer that cannot draw here: each its own window shown as it is, the same
// tree
void rasterNow() {
  if (!view) return;
  view = nullptr;
  surface = rasterSurface();
  // the popups: each its own widget's window again, shown as it was
  for (auto i = popupViews.cbegin(); i != popupViews.cend(); ++i) {
    Node *n = node(i.key());
    Surface *s = popupSurfaces.value(i.key());
    const bool shownBefore = s && s->visible();
    View *was = i.value();
    QTimer::singleShot(0, [was, s] {
      delete was;
      delete s;
    });
    if (!n) continue;
    n->widget->hide();
    n->widget->setAttribute(Qt::WA_DontShowOnScreen, false);
    if (shownBefore) n->widget->show();
  }
  popupViews.clear();
  popupSurfaces.clear();
  for (Win *w : wins) {
    View *was = w->view;
    Surface *other = w->surface;
    if (!was) continue;
    w->view = nullptr;
    w->surface = nullptr;
    const bool shownBefore = other && other->visible();
    const QSize size = other ? other->size() : w->top->size();
    w->top->hide();
    w->top->setAttribute(Qt::WA_DontShowOnScreen, false);
    w->top->resize(size);
    if (!w->closed && (shownBefore || !w->startHidden)) w->top->show();
    if (w->top->windowHandle()) w->top->windowHandle()->installEventFilter(ticks);
    w->painted = false;
    // let go once the loop comes round: its window may be in the middle of telling it so
    QPointer<QWidget> top = w->top;
    QTimer::singleShot(0, [was, other, top] {
      delete was;
      delete other;
      if (top) top->update();   // (drawn whole, now nothing of the other keeps it from its store)
    });
  }
}

}  // namespace eui
extern "C" {

// ---- a window's place, for a session kept and brought back (eui_window_frame, eui_window_screen, eui_window_restore) ----

// a screen by a name that stays while it is there: its connector's (`DP-1`), else its size and place (`1920x1080+0+0`)
static QString screenName(QScreen *s) {
  if (!s) return QString();
  if (!s->name().isEmpty()) return s->name();
  const QRect g = s->geometry();
  return QString("%1x%2+%3+%4").arg(g.width()).arg(g.height()).arg(g.x()).arg(g.y());
}

void eui_window_frame(uint64_t win, double *out) {
  Win *w = winOf(win);
  for (int i = 0; i < 5; i++) out[i] = 0;
  if (!w) return;
  if (Surface *surface = w->surface) {   // the quick renderer's window: its own
    QWindow *q = surface->native();
    const bool wayland = QGuiApplication::platformName().startsWith("wayland");
    // (a maximised window's place and size restored to are its own, not the screen's)
    const bool max = q && (q->windowStates() & Qt::WindowMaximized);
    const QRect normal = surface->restored();
    const QRect f = max && normal.isValid() ? normal : surface->frame();
    const QSize s = max && normal.isValid() ? normal.size() : surface->size();
    out[0] = wayland ? 0 : f.x();
    out[1] = wayland ? 0 : f.y();
    out[2] = s.width();
    out[3] = s.height();
    out[4] = (q && (q->windowStates() & Qt::WindowMaximized)) || (w->maximize && !surface->visible()) ? 1 : 0;
    return;
  }
  // (a maximised window's place and size restored to are its own, not the screen's: Qt says the normal geometry)
  const bool maximized = w->top->isMaximized() || (w->maximize && !w->top->isVisible());
  const QRect normal = w->top->isMaximized() ? w->top->normalGeometry() : w->top->geometry();
  const QRect frame = w->top->frameGeometry();
  const bool wayland = QGuiApplication::platformName().startsWith("wayland");
  out[0] = wayland ? 0 : (w->top->isMaximized() ? normal.x() : frame.x());
  out[1] = wayland ? 0 : (w->top->isMaximized() ? normal.y() : frame.y());
  out[2] = normal.width() > 0 ? normal.width() : w->top->width();
  out[3] = normal.height() > 0 ? normal.height() : w->top->height();
  out[4] = maximized ? 1 : 0;
}

// The window named to another program (the desktop portal's `parent_window`), so a window of that program's opens over
// it and belongs to it: `x11:<its id, in hex>`; on Wayland `wayland:<the handle the compositor gives for it>`
// (xdg-foreign), which Qt asks for as it does for its own dialogs, by its private name (the layer builds against Qt
// 6.4). "" where there is none to give: a window not shown, a Qt with no such call, a compositor that exports none.
char *eui_window_handle(uint64_t win) {
  Win *w = winOf(win);
  QWindow *q = !w ? nullptr : w->surface ? w->surface->native() : w->top->windowHandle();
  if (!q || !q->handle() || !q->isVisible()) return strdup("");
  const QString platform = QGuiApplication::platformName();
  if (platform == "xcb") return strdup(("x11:" + QByteArray::number(qulonglong(q->winId()), 16)).constData());
#if defined(__linux__)
  if (platform.startsWith("wayland")) {
    using Services = void *(*)(const void *);
    using Identify = QString (*)(void *, QWindow *);
    static void *client = dlopen("libQt6WaylandClient.so.6", RTLD_NOW | RTLD_NOLOAD);
    static auto services = reinterpret_cast<Services>(!client ? nullptr :
        dlsym(client, "_ZNK15QtWaylandClient19QWaylandIntegration8servicesEv"));
    static auto identify = reinterpret_cast<Identify>(!client ? nullptr :
        dlsym(client, "_ZN15QtWaylandClient24QWaylandPlatformServices22portalWindowIdentifierEP7QWindow"));
    static auto integration = reinterpret_cast<void **>(dlsym(RTLD_DEFAULT, "_ZN22QGuiApplicationPrivate20platform_integrationE"));
    void *on = services && identify && integration && *integration ? services(*integration) : nullptr;
    if (on) return strdup(identify(on, q).toUtf8().constData());
  }
#endif
  return strdup("");
}

char *eui_window_screen(uint64_t win) {
  Win *w = winOf(win);
  QScreen *s = w && w->surface ? w->surface->screen() : w && w->top->screen() ? w->top->screen() : nullptr;
  if (!s) s = QGuiApplication::primaryScreen();
  return strdup(screenName(s).toUtf8().constData());
}

void eui_window_restore(uint64_t win, int32_t x, int32_t y, int32_t width, int32_t height, int32_t maximized,
                        int32_t placed, const char *screen) {
  looks++;
  Win *w = winOf(win);
  if (!w || w->closed) return;
  QWidget *top = w->top;
  Surface *q = w->surface;   // (the quick renderer's window: its own)
  auto sizeOf = [&] { return q ? q->size() : top->size(); };
  auto resize = [&](int a, int b) {
    if (q) q->resize(a, b);
    else top->resize(a, b);
  };
  if (width > 0 && height > 0) resize(width, height);
  if (placed && !QGuiApplication::platformName().startsWith("wayland")) {
    const QString name = QString::fromUtf8(screen ? screen : "");
    QScreen *on = nullptr;
    for (QScreen *s : QGuiApplication::screens())
      if (screenName(s) == name) on = s;
    if (!on) on = QGuiApplication::primaryScreen();   // the screen it was on is gone: the primary
    // held on the screen: as much of it as fits, its corner never off the screen's free area
    if (on) {
      const QRect free = on->availableGeometry();
      const QSize had = sizeOf();
      const int w2 = std::min(had.width(), free.width()), h2 = std::min(had.height(), free.height());
      if (w2 != had.width() || h2 != had.height()) resize(w2, h2);
      x = std::clamp(x, free.left(), std::max(free.left(), free.right() + 1 - w2));
      y = std::clamp(y, free.top(), std::max(free.top(), free.bottom() + 1 - h2));
    }
    if (q) q->move(x, y);
    else top->move(x, y);
  }
  w->maximize = maximized != 0;
  if (q) {
    QWindow *n = q->native();
    if (n && q->visible() && w->maximize != bool(n->windowStates() & Qt::WindowMaximized))
      n->setWindowStates(w->maximize ? (n->windowStates() | Qt::WindowMaximized) : (n->windowStates() & ~Qt::WindowMaximized));
  } else if (top->isVisible()) {
    if (w->maximize && !top->isMaximized()) top->showMaximized();
    else if (!w->maximize && top->isMaximized()) top->showNormal();
  }
}

}  // extern "C"

// ---- a window the compositor brings back under a name (eui_window_session, eui_window_name, eui_window_forget) ----

// Wayland's session management (xdg_session_manager_v1, wayland-protocols' staging xdg-session-management): the
// compositor keeps each named toplevel's place, size, state and output in a session of the app's, and puts a toplevel
// asked for by its name back as it was, before its first frame. Qt's Wayland client speaks it from Qt 6.12 as private
// API (6.11 only the earlier draft, xx_session_manager_v1, behind QT_WAYLAND_ENABLE_XX_SESSION_MANAGER), found here
// at run time rather than compiled against, so the layer built against any Qt 6 (the prebuilt libraries' 6.4) has it
// where the Qt it runs on does (the bundle's 6.12.1), and does nothing where that has not. Neither KWin nor Mutter
// reads the reason a session is asked for with, so Qt's (launch for a new one, session_restore for one resumed) fits
// an app restarting itself and a later launch alike:
//  - the session: Qt starts one as its application is made (QWaylandSessionManager: reason `launch`, a session the
//    compositor makes afresh), or resumes the one its `-session <id>` argument names (reason `session_restore`), which
//    eui_init passes where eui_window_session gave one and Qt is to run on Wayland; QGuiApplication::sessionId() is its
//    id from then on (a new one where the compositor knew the one asked for no longer);
//  - a window's name: QtWaylandClient::QWaylandWindow::setSessionRestoreId, its platform window's, before its toplevel
//    is made (as it is first shown), which Qt then asks restore_toplevel with;
//  - forgetting: the session's remove_toplevel, through Qt's QWaylandSession (QWaylandSessionManager::session()), whose
//    xdg_session_v1 wrapper follows its QObject.
// Each is resolved in libQt6WaylandClient as the Wayland platform plugin loaded it (RTLD_NOLOAD: the very one), and
// only on Wayland: none of it on X11, macOS, Windows or Qt's offscreen platform, nor where the compositor offers no
// session manager (Qt then has no session), nor on a Qt without these symbols.

namespace {
// QWindow's own lookup of its platform window's native interfaces (protected in QWindow, `nativeInterface`'s), by a
// member pointer named through a class that makes it public
struct WindowPeek : QWindow {
  using QWindow::resolveInterface;
};

// Qt's session management, as resolved (`sessionCalls`)
struct SessionCalls {
  void *(*instance)() = nullptr;                          // QWaylandSessionManager::instance()
  void *(*session)(const void *) = nullptr;               // QWaylandSessionManager::session() const
  void (*remove)(void *, const QString &) = nullptr;      // QtWayland::xdg_session_v1::remove_toplevel(name)
  void (*restoreId)(void *, const QString &) = nullptr;   // QtWaylandClient::QWaylandWindow::setSessionRestoreId(name)
};
}  // namespace

static const SessionCalls *sessionCalls() {
  static SessionCalls calls;
  static bool looked = false;
  static bool found = false;
  if (!looked) {
    looked = true;
#if defined(__linux__)
    if (QGuiApplication::platformName().startsWith("wayland")) {
      if (void *lib = dlopen("libQt6WaylandClient.so.6", RTLD_NOW | RTLD_NOLOAD)) {
        calls.instance = reinterpret_cast<void *(*)()>(
          dlsym(lib, "_ZN15QtWaylandClient22QWaylandSessionManager8instanceEv"));
        calls.session = reinterpret_cast<void *(*)(const void *)>(
          dlsym(lib, "_ZNK15QtWaylandClient22QWaylandSessionManager7sessionEv"));
        calls.remove = reinterpret_cast<void (*)(void *, const QString &)>(
          dlsym(lib, "_ZN9QtWayland14xdg_session_v115remove_toplevelERK7QString"));
        calls.restoreId = reinterpret_cast<void (*)(void *, const QString &)>(
          dlsym(lib, "_ZN15QtWaylandClient14QWaylandWindow19setSessionRestoreIdERK7QString"));
        found = calls.instance && calls.session && calls.remove && calls.restoreId;
      }
    }
#endif
  }
  return found ? &calls : nullptr;
}

// Qt's session (a QtWaylandClient::QWaylandSession), null where there is none: not Wayland, a Qt without it, or a
// compositor that offers no session manager
static void *xdgSession() {
  const SessionCalls *calls = sessionCalls();
  if (!calls) return nullptr;
  void *manager = calls->instance();
  return manager ? calls->session(manager) : nullptr;
}

// the session's xdg_session_v1 wrapper of Qt's session (after QWaylandSession's QObject): `name` removed from it
static void removeName(const QString &name) {
  if (void *session = xdgSession()) sessionCalls()->remove(static_cast<char *>(session) + sizeof(QObject), name);
}

// A named window shown again (hidden, then shown: a tray's, or its renderer changed) has its toplevel made again, which
// Qt asks restore_toplevel for under the same name. Mutter 51 keeps a name taken until it is removed, even once the old
// toplevel and its toplevel session are gone, and raises name_in_use, which ends the app's connection; so as the window
// is shown again (its Show event comes before Qt makes the toplevel) the name is removed first, the old toplevel's
// already gone with its hiding, and the new one is kept under it from then on (placed afresh by Mutter; KWin, which
// lets the name go with the old toplevel session and removes only a name in use, puts it back as it was)
namespace {
struct RestoreAgain : QObject {
  using QObject::QObject;
  QString name;
  bool shown = false;
  bool eventFilter(QObject *, QEvent *e) override {
    if (e->type() == QEvent::Show) {
      if (shown && !name.isEmpty()) removeName(name);
      shown = true;
    }
    return false;
  }
};
}  // namespace

// `w`'s toplevel: the quick renderer's window, else raster's widget's (made native for it)
static QWindow *toplevelOf(Win *w) {
  if (w->view && w->surface) return w->surface->native();
  w->top->winId();
  return w->top->windowHandle();
}

// `name` ("" none) given `w`'s platform window as the name its toplevel is restored under as it is next made (shown):
// whether it was
static bool restoreUnder(Win *w, const QString &name) {
  const SessionCalls *calls = sessionCalls();
  if (!calls || !xdgSession()) return false;
  QWindow *q = toplevelOf(w);
  if (!q) return false;
  if (!q->handle()) q->create();
  // its platform window's QWaylandWindow interface: QtWaylandClient::QWaylandWindow's first base, so the window itself
  void *(QWindow::*resolve)(const char *, int) const = &WindowPeek::resolveInterface;
  void *platform = (q->*resolve)("QWaylandWindow", 1);
  if (!platform) return false;
  calls->restoreId(platform, name);
  // (and its name let go of in the session each time it is shown again: RestoreAgain)
  // (found by its name: it has no meta-object of its own, which findChild's cast would need)
  auto *again = static_cast<RestoreAgain *>(q->findChild<QObject *>("euiRestoreAgain", Qt::FindDirectChildrenOnly));
  if (!again) {
    again = new RestoreAgain(q);
    again->setObjectName("euiRestoreAgain");
    again->shown = q->isVisible();
    q->installEventFilter(again);
  }
  again->name = name;
  return true;
}

extern "C" {

void eui_window_session(const char *id) { sessionAsked = QByteArray(id ? id : ""); }

char *eui_window_session_id(void) {
  return strdup(xdgSession() ? qApp->sessionId().toUtf8().constData() : "");
}

int32_t eui_window_name(uint64_t win, const char *name) {
  Win *w = winOf(win);
  if (!w || w->closed) return 0;
  w->restoreName = QString::fromUtf8(name ? name : "");
  return !w->restoreName.isEmpty() && restoreUnder(w, w->restoreName) ? 1 : 0;
}

void eui_window_forget(const char *name) {
  const QString n = QString::fromUtf8(name ? name : "");
  void *session = xdgSession();
  if (n.isEmpty() || !session) return;
  // removed while its toplevel lives (the window open, as it closes for good, or as the app forgets it): KWin removes
  // only a name in use, and lets go of what it kept; Mutter 51 takes the name out, but saves the window under it again
  // as it goes, so a name forgotten on GNOME may still bring a window back once. An open window of that name is out of
  // the session from then on, were its toplevel made again
  for (Win *w : wins)
    if (!w->closed && w->restoreName == n) {
      w->restoreName.clear();
      restoreUnder(w, QString());
    }
  removeName(n);
}

}  // extern "C"
