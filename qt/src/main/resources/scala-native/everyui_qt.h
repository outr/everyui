// The Qt layer's own declarations, shared by its files (everyui_qt.cpp: the tree, drawing and input;
// everyui_qt_dialog.cpp: Qt's file dialog) and the optional modules' (everyui-qt-media's everyui_qt_media.cpp: players;
// everyui-qt-web's everyui_qt_web.cpp: web guests). Not part of the ABI (everyui.h).
#ifndef EVERYUI_QT_H
#define EVERYUI_QT_H

#include "everyui.h"

#include <QApplication>
#include <QColor>
#include <QImage>
#include <QPixmap>
#include <QString>
#include <QWidget>
#include <mutex>
#include <optional>
#include <vector>

namespace eui {

struct Shadow {
  double x = 0, y = 0, blur = 0;
  QColor color;
  bool on = false;
};

// a run of styled words (eui_run_add), drawn in one paragraph
struct Run {
  QString text, family, href, image;
  int weight = 0;
  double size = 0, letterSpacing = 0;
  int flags = 0;   // 1 italic, 2 underline, 4 strike, 8 its own letter spacing
  QColor color, background;
  // its picture is drawn apart from the words, as it moves (a node of its own over its place); and it has been looked at
  // and does not
  bool apart = false, still = false;
};

// a paint: none, a colour's gradient across the box by a CSS angle, or a radial one from a centre
struct Paint {
  int kind = 0;   // 0 none, 1 linear, 2 radial
  double angle = 0, x = 0, y = 0, radius = 0;
  std::vector<std::pair<double, QColor>> stops;
};

struct Node {
  QWidget *widget = nullptr;
  int kind = EUI_BOX;
  double x = 0, y = 0, w = -1, h = -1, rotation = 0, scale = 1;
  bool visible = true;
  // look
  QColor background, borderColor, tint, ring, multiply;
  Paint gradient, textGradient;
  double radius = 0, borderWidth = 0, blur = 0, opacity = 1, darken = 0, ringRadius = 0, ringWidth = -1, ringOffset = -1;
  Shadow shadow, textShadow;
  double outlineWidth = 0;
  QColor outline;
  bool clip = false;
  int fadeAcross = 0;   // the edges faded: 0 none, 1 left and right, 2 top and bottom
  double fadeStart = 0, fadeEnd = 0;
  QByteArray figures;   // an SVG document the box draws at its size
  QImage shadowImage;
  QSize shadowFor;
  // text
  QString text, family, direction;
  std::vector<Run> runs;
  int weight = 400, tabSize = 8;
  double size = 0, letterSpacing = 0, lineHeight = 0, wrapLimit = 0, baseline = 0;
  bool italic = false, wrap = false;
  QColor color = Qt::black;
  int align = 0;   // 0 start, 1 centre, 2 end
  std::optional<QSizeF> whole;
  double wrappedAt = -1;
  QSizeF wrapped;
  // words the layer cuts itself as they are drawn (EUI_CUT, `cutOf`): a line at `cutWidth` (the program's pixels), its
  // ellipsis at its end, start or middle (`cutSide` 0, 1, 2), or the lines they wrap to at `cutLines`. What was cut: the
  // words drawn (keepWhole's joiners in them) where they are cut short, the width they were cut at (-2 for not yet, after
  // a change), whether they were cut short, and how many times they have been cut (what a drawn layout follows); and the
  // size of the words as cut, with the width they were laid out at for it
  double cutWidth = 0;
  int cutLines = 0, cutSide = 0;
  QString cutText;
  double cutAt = -2;
  bool elided = false;
  uint64_t cutSerial = 0;
  QSizeF cutSize;
  double cutSizeAt = -2;
  // a picture
  QPixmap pixmap;
  QByteArray svg;   // an SVG picture's document, drawn at the node's size rather than scaled
  bool moves = false;     // it has more than one frame this Qt can play (EUI_IMAGE_MOVES)
  bool playing = false;   // and is to play them while it is seen (EUI_IMAGE_PLAYING)
  bool smooth = true;     // smoothed as it is drawn larger than it is (EUI_IMAGE_SMOOTH)
  // meaning
  QString role, label, description;
  int headingLevel = 0;
  // passed over by a screen reader, with all it holds (EUI_READER_HIDDEN: what a dialog covers)
  bool readerHidden = false;
  // an embed whose guest paints its ground itself, its own box drawing none (EUI_GUEST_GROUND: Embed.groundByGuest)
  bool guestGround = false;
  // what its motion moves (eui_motion): an offset from where it is placed, and in place of its own turn, opacity and
  // scale while it runs
  QObject *motion = nullptr;
  double moveX = 0, moveY = 0;
  std::optional<double> moveRotation, moveOpacity;
  std::optional<QPointF> moveScale;
  // the tree
  uint64_t parent = 0;
  std::vector<uint64_t> children;
  uint64_t listens = 0;   // the events it is heard for, a bit each
  bool pressing = false;
  bool popup = false;   // in a window of its own (eui_popup)
  bool top = false;     // a window's content, its root (eui_set_root, eui_window_open)
  // a box of lines that keeps a turn of the wheel its words cannot take while they overflow (EUI_CONTAINED), rather than
  // passing it on to what it is in
  bool contained = false;
  // a box that clips around or inside something small that is turned (cutAround): what it holds is cut at its own edges
  // (EuiEffect), not at its widget's whole pixels, so what turns into it from past an edge shows no sliver of what is
  // still past it
  bool cutsExactly = false;
  // words selected with the pointer: whether its words and those under it can be (EUI_SELECTABLE), what it is when they
  // are copied (EUI_COPY_AS), and, a text node's, the part of its words selected now, drawn lit
  bool selectable = false;
  QString copyAs;
  int litFrom = 0, litTo = 0;
  // its own box (in its parent's box, pixels), and how far its widget reaches before it, left and up, to hold what of
  // its children spills out of it (a box that does not clip: a QWidget cuts its children to itself)
  QRect own;
  int sx = 0, sy = 0;
  // where its own box is drawn: its place in the window (pixels, fractional, as the program gave it) and its box inside
  // its widget, which stands on whole pixels, so a fraction is drawn by the painter rather than lost
  double ax = 0, ay = 0;
  QRectF ownF;
};

// what the optional modules call of the layer, seen from outside it: a module apart (Scala Native's web guests'
// library, opened as the program runs) finds them in the program, which is built with hidden symbols
#define EUI_SHARED __attribute__((visibility("default")))

EUI_SHARED extern QApplication *app;
// the first of the app's windows still open, and its content's node: what a call naming no window (0) means
EUI_SHARED extern QWidget *window;
EUI_SHARED extern uint64_t root;
// how many web guests' views (embeds' and WebViews' QWebEngineViews, under raster) there are: an effect looks for the
// holes they leave only where there is one (EuiEffect's `holes`)
EUI_SHARED extern int guestViews;
// what of a turn of the wheel handed to the quick renderer's guest `id` its page left, in the window's pixels across and
// down (right and down for more than 0): it goes on to what the embed is in, as raster's comes back from Qt WebEngine
// (DESIGN.md: "What a web guest leaves of the wheel"); and where in the embed's node the last turn handed to it was
EUI_SHARED void guestLeft(uint64_t id, double dx, double dy);
EUI_SHARED QPointF guestTurnAt(uint64_t id);

// a window's view under a renderer other than raster's (everyui_qt_view.h)
struct Surface;
struct View;

// A window of the app's (DESIGN.md: "Several windows in one runtime"): its top level (an EuiWindow), the node its
// content is (its root, 0 until it has one), and what is its own of the frame clock and of closing. The first is made by
// eui_init, every other by eui_window_open; a window closed for good is let go once the loop comes round. A renderer's
// view of a window (raster's widgets, Qt Quick's items) is the window's too.
struct Win {
  QWidget *top = nullptr;
  uint64_t root = 0;
  bool painted = false;       // its first paint said (EUI_FIRST_PAINT)
  bool startHidden = false;   // hidden before it was shown: not shown by the loop (a tray's)
  bool leaving = false;       // closing as the program asked, which is not asked again
  bool closed = false;        // closed for good, to be let go
  bool maximize = false;      // shown maximised (eui_window_restore, `--maximized`)
  bool closing = false;       // closing for good (its EUI_CLOSE 1 told): what it does as it goes is no going away
  bool seen = false;          // on the screen once (exposed): not shown before that is not away, but a launch
  bool away = false;          // away as last told (EUI_PRESENCE)
  // the quick renderer's of it (the default; not EVERYUI_QT_RENDERER=raster): its QQuickWindow as the window model
  // has one, and the items that draw its nodes; both null under raster, whose top level is the window
  Surface *surface = nullptr;
  View *view = nullptr;
  // the name the compositor keeps its place under between runs (eui_window_name), "" none
  QString restoreName;
};
// the windows open, the first made first
EUI_SHARED extern std::vector<Win *> wins;
// the window a node is in (its root's; 0: the first open), and the window a widget is in; null for none
EUI_SHARED Win *winOf(uint64_t id);
EUI_SHARED Win *winAt(const QWidget *w);
// whether `w` is shown, told where that changed (EUI_PRESENCE: 0 away, 1 back): away while it is minimised, or while the
// system shows none of it (not exposed: on another workspace, hidden, or a compositor's suspended window), once it has
// been on the screen, and never as it closes. Where it is only not exposed it is away once that has lasted 250 ms
// (`settled`), so a window's surface made again goes unremarked.
EUI_SHARED void presenceOf(Win *w, bool settled = false);

EUI_SHARED Node *node(uint64_t id);
EUI_SHARED bool emitEvent(uint64_t node, int event, double a, double b, const QString *text = nullptr);
// the same, with what the program answered (0 for nothing heard; EUI_WHEEL's bits 2 and 4 what it left of the turn)
EUI_SHARED int emitAnswer(uint64_t node, int event, double a, double b, const QString *text = nullptr);
EUI_SHARED QColor parseColor(const QString &s);
// `f` on the thread that draws, now if this is it
EUI_SHARED void onMain(std::function<void()> f);
// `f` as the loop ends, before the application is let go (a module's Qt objects that must go before it)
EUI_SHARED void onQuit(std::function<void()> f);
// held while a part of the layer starts the GPU's own libraries for the first time: the web engine (its first profile) on
// the thread that draws, and Qt Multimedia's backend (FFmpeg asking every hardware decoder) on a thread of its own. The
// Vulkan loader and the drivers are not safe to start from two threads at once: started together, the loader called
// through a pointer not yet set (a SIGSEGV in libvulkan, once in six launches here)
EUI_SHARED std::mutex &gpuStarting();
// `f` as what lies under a box may have changed colour: a box's background or gradient set, or a box put in another
// (the web guests take the colour they sit on, everyui_qt_web.cpp). Called on the thread that draws, many times a
// frame at most: `f` defers its work
EUI_SHARED void onBackdrop(std::function<void()> f);
// a picture of the program's own made by a part of the layer apart (a PDF's page, everyui_qt_pdf.cpp), kept among the
// pictures by `name` as one given by its bytes is (eui_image_add), and let go
EUI_SHARED void keepPicture(const QString &name, const QImage &image);
EUI_SHARED void dropPicture(const QString &name);

// the players (everyui-qt-media's everyui_qt_media.cpp, over Qt Multimedia), where the build has them: installed by
// eui_media_install before any is made. Without them `media` is null, and a player is a box.
struct Media {
  virtual ~Media() = default;
  virtual QWidget *player(uint64_t id, bool video) = 0;
  // a property of the player's, set or read: whether it was one
  virtual bool setF64(Node &n, int prop, double v) = 0;
  virtual bool setI32(Node &n, int prop, int v) = 0;
  virtual bool setStr(Node &n, int prop, const QString &s) = 0;
  virtual bool getF64(Node &n, int prop, double &out) = 0;
  virtual void free(Node &n) = 0;
  virtual QString tracks(Node &n) = 0;
  virtual QString info(Node &n, int field) = 0;
  // a video's frame now (none before its first), and whether it covers its box (else fitted in it): what the quick
  // renderer draws of it
  virtual QImage frame(Node &, bool &cover) {
    cover = false;
    return QImage();
  }
};
extern Media *media;

}  // namespace eui

#endif
