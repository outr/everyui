// The Qt layer's renderers (DESIGN.md: "The Qt layer's two renderers"): the window model both share (Surface), what
// draws a window's nodes beside raster's widgets (View: Qt Quick's items), and what of the layer they ask for. Not part
// of the ABI (everyui.h).
#ifndef EVERYUI_QT_VIEW_H
#define EVERYUI_QT_VIEW_H

#include "everyui_qt.h"

#include <QIcon>
#include <QImage>
#include <QPainter>
#include <QRect>
#include <QScreen>
#include <QString>
#include <QWindow>
#include <atomic>

class QQuickItem;

namespace eui {

// a window of the app's: its top level (raster's EuiWindow, a QWidget; quick's EuiQuickWindow, a QQuickWindow), the
// calls of the ABI that are a window's, and its frame clock. One a window (`Win::surface`); `surface` is the first's.
struct Surface {
  virtual ~Surface() = default;
  // its native window, once it has one (the frame clock's update requests, its exposure, its id)
  virtual QWindow *native() = 0;
  // its content's size where above 0, and shown (1), hidden (0), brought to the front (2), closed (3), maximised (4)
  virtual void resize(int width, int height) = 0;
  virtual void show(int shown) = 0;
  // put at a point of the screen (its frame's corner), where the platform lets an app place it
  virtual void move(int x, int y) = 0;
  // its frame's corner and its content's size, and whether it is shown
  virtual QRect frame() = 0;
  virtual QSize size() = 0;
  // its frame's corner and its content's size as it was last neither maximised nor full screen (what it is restored to)
  virtual QRect restored() = 0;
  virtual bool visible() = 0;
  virtual bool active() = 0;
  virtual void title(const QString &title) = 0;
  virtual void icon(const QIcon &icon) = 0;
  // the screen's pixels to each of the window's, and its screen
  virtual double ratio() = 0;
  virtual QScreen *screen() = 0;
  // a frame asked of the clock where the platform paces it (Wayland's frame callbacks): an update request
  virtual void requestFrame() = 0;
  // the window drawn whole now, in the screen's pixels (eui_screenshot), and as it was last put on the screen
  // (eui_test_screen)
  virtual QImage grab() = 0;
  virtual QImage shown() = 0;
  // the renderer and its graphics API, as EUI_INFO says them
  virtual QString describe() = 0;
};

// the first window's (what a call naming no window means)
EUI_SHARED extern Surface *surface;

// what draws a window's nodes other than raster's widgets: told of every change that may change what a node draws,
// it brings what it draws up to date before its next frame (DESIGN.md)
struct View {
  virtual ~View() = default;
  // a node's look, place, words or children changed (0: the window's own)
  virtual void touched(uint64_t id) = 0;
  // moved, turned, scaled or faded by its motion's step: drawn the same, only placed again
  virtual void moved(uint64_t id) = 0;
  // put in its parent's children at its place there; `back` where it was in no window just before (made, or taken out
  // and put back, perhaps in one turn): what it holds may have changed meanwhile with nothing told of it
  virtual void inserted(uint64_t id, bool back) = 0;
  // let go
  virtual void freed(uint64_t id) = 0;
  // the window's root
  virtual void rooted(uint64_t id) = 0;
  // every node (the app's size, the reading direction, a font loaded)
  virtual void all() = 0;
  // whether a node is seen now: in the window, shown with all it is in, the window exposed (motions run only then)
  virtual bool seen(const Node &n) = 0;
  // what an embed's guest is drawn as (a web guest's WebEngineView, in an item of its own), kept filling node `id`'s
  // item under all it holds; null to take it away (DESIGN.md: "Embeds on Quick")
  virtual void embed(uint64_t id, QQuickItem *guest) = 0;
  // what a screen reader is told of the window (DESIGN.md: "Accessibility on Quick"): the window on the screen that
  // draws it; where node `id` is drawn in it, in its coordinates (its item's box through every transform it is under,
  // brought up to date first), empty where it has no item; and the item an embed's guest hangs in at node `id`
  virtual QWindow *onScreen() = 0;
  virtual QRectF extent(uint64_t id) = 0;
  virtual QQuickItem *guest(uint64_t id) = 0;
  // a person's event (in the window's coordinates) handed to the window's items as Qt Quick delivers it: to an embed's
  // guest under the pointer or with the focus. Whether it was taken
  virtual bool deliver(QEvent *e) = 0;
  // the bytes of the pictures its items still hold on the CPU (each counted once), for the audit: a picture once in its
  // texture is let go, so this is about what waits for a texture and the shadows
  virtual int64_t pictureBytes() { return 0; }
};

// the first window's view, where it is not raster's own (quick, the default): what says the quick renderer
// draws; null under raster. Each window has its own (`Win::view`).
EUI_SHARED extern View *view;
// the view of the window a node is in (0: the first window's), null for a node in none or under raster
EUI_SHARED View *viewOf(uint64_t id);

// what the quick renderer did, for the idle audit (eui_audit_report: totals since its last report): frames put on the
// screen, nodes whose items were brought up to date (a motion's step among them), items whose scene-graph nodes were
// made again, pictures made into textures and their pixels, and layers drawn again and their pixels; and what it holds
// now: the textures of the pictures it made (their count and bytes) and of its layers (bytes). Counted on the render
// thread too (a texture made, a layer drawn), so each is atomic
struct QuickCounts {
  std::atomic<uint64_t> frames{0}, synced{0}, drawn{0}, textures{0}, texturePixels{0}, layers{0}, layerPixels{0};
  std::atomic<int64_t> heldTextures{0}, heldTextureBytes{0}, heldLayerBytes{0};
};
EUI_SHARED extern QuickCounts quickCounts;
// a move the quick window makes where a drag is let go, for the enter and leave it held back alone: no widget hears it
EUI_SHARED extern bool releaseMove;

// The pixels a picture of `own` is made at to be drawn on `want` of the screen's: scaled to them once, unless they are
// many more than it has, or it is not to be smoothed. Its own are drawn stretched then (a photo of 4700 a side at its
// full size on a screen of twice the pixels is 88 MB, and scaled up beforehand was 350)
inline QSize pictureAt(QSize want, QSize own, bool smooth) {
  if (!smooth && want.width() >= own.width() && want.height() >= own.height()) return own;
  if (qint64(want.width()) * want.height() <= 1 << 20) return want;
  return want.boundedTo(own);
}

inline void viewTouched(uint64_t id) {
  if (view && id)
    if (View *v = viewOf(id)) v->touched(id);
}

// ---- what the renderers ask of the layer (everyui_qt.cpp) ---------------------------------------------------------

// the app's size (eui_set_f64(0, EUI_SCALE)): every length the program gives drawn that many times over
EUI_SHARED double zoomNow();
// what a node is drawn with now: its motion's values while one moves it, else its own
EUI_SHARED double opacityNow(const Node &n);
EUI_SHARED double rotationNow(const Node &n);
// whether it is turned, or a motion turns it (through its turn's zero too): raster draws it as a picture turned
EUI_SHARED bool turnsNow(const Node &n);
EUI_SHARED QPointF scaleNow(const Node &n);
EUI_SHARED bool shownNow(const Node &n);
// how raster draws a node: a leaf (words, a picture, a box with nothing in it); a box seen through that lends its
// opacity to the one leaf it holds rather than being drawn offscreen; a rounded box that clips with something reaching
// past its corners
EUI_SHARED bool leafNow(const Node &n);
EUI_SHARED bool lendsOpacityNow(const Node &n);
EUI_SHARED bool reachesCornersNow(const Node &n);
// a picture by its name (given by its bytes, or a file), and an SVG one's document (empty for any other)
EUI_SHARED QImage pictureNow(const QString &name);
EUI_SHARED QByteArray svgNow(const QString &name);
// a box blur three times over, in place, on a premultiplied image (raster's shadows and blur)
EUI_SHARED void blurNow(QImage &img, int radius);
// a text node's words painted as raster paints them, at full opacity, the painter at its widget's corner
EUI_SHARED void paintWordsNow(uint64_t id, QPainter &p);
// the window's frame clock: a frame due now (the program's tick, where one was asked), and a frame put on the screen
// (the frame it closes, and the window's first paint)
EUI_SHARED void frameDueNow();
EUI_SHARED void frameShownNow(QWidget *model);
// the motions run or rest as what is seen may have changed
EUI_SHARED void motionsNow();
// the window whose model (raster's top level) is `model` asked to close: whether it closes (the program may hold it);
// then closed for good, the last window ending the app unless something keeps it going
EUI_SHARED bool closingNow(QWidget *model);
EUI_SHARED void closedNow(QWidget *model);
// the root of the window whose model is `model` (0 for none)
EUI_SHARED uint64_t rootNow(QWidget *model);
// raster's surface (its EuiWindow), and raster taking every window back from a renderer that cannot draw here
Surface *rasterSurface();
void rasterNow();
// the quick renderer's view of a window and its surface (`made`), made by eui_init and eui_window_open for
// the quick renderer, the default (everyui_qt_quick_view.cpp): null where Qt Quick cannot draw here, and raster draws
View *quickView(QWidget *model, Surface **made);
// how the quick renderer's first window came up, for eui_start_report: `check <ms> <how> window <ms>`
QString quickStarted();

}  // namespace eui

#endif
