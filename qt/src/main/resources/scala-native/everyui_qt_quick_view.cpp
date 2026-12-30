// The quick renderer: everyui_qt_quick_view.h.
#include "everyui_qt_quick_view.h"

#include <QApplication>
#include <QElapsedTimer>
#include <QOpenGLContext>
#include <QPainter>
#include <QSvgRenderer>
#include <cmath>
#include <cstdio>

namespace eui {

namespace {

bool isEditor(int kind) { return kind == EUI_FIELD || kind == EUI_SECRET || kind == EUI_AREA; }

// the quick renderer, the default, cannot draw here: said once on stderr itself (Qt's own log goes to the journal
// where stderr is no terminal, and an app's log is its output), whichever window found it, with what to do about it,
// before raster, the fallback, draws every window
void fallBack(const QString &why) {
  static bool said = false;
  if (said) return;
  said = true;
  fprintf(stderr, "[everyui] the quick renderer cannot draw here (%s): raster, the fallback, draws every window. Qt "
          "Quick needs a GPU API (OpenGL or Vulkan; Mesa's llvmpipe will do) and its graphics drivers; "
          "EVERYUI_QT_RENDERER=raster chooses raster from the start\n", qPrintable(why));
  fflush(stderr);
}

}  // namespace

QuickView::QuickView(QWidget *model)
    : quick(new EuiQuickWindow(model)),
      surface(new QuickSurface(quick, [this] { sync(); }, [this] { return remaking(); })), stage(new Stage(this)),
      input(new QuickInput(quick)), editors([this](uint64_t id) { touched(id); }) {
  quick->setColor(Qt::white);   // under whatever the app draws, as raster's window and JavaFX's scene are
  quick->resize(model->size());
  quick->setTitle(model->windowTitle());
  quick->setIcon(model->windowIcon());
  stage->setParentItem(quick->contentItem());
  // (one for every window's: a layer's node is drawn by its own window's view)
  EuiEffectItem::treatment = [](uint64_t id) {
    View *v = viewOf(id);
    return v ? static_cast<QuickView *>(v)->treatment(id) : EuiEffectItem::Treatment();
  };
  // a frame on the screen: the frame its tick began closed, and the window's first paint said
  QObject::connect(quick, &QQuickWindow::frameSwapped, quick, [model] {
    quickCounts.frames++;
    frameShownNow(model);
  }, Qt::QueuedConnection);
  // the window back in sight (restored, mapped again): every layer drawn again from its item (renewAll)
  QObject::connect(quick, &QWindow::visibilityChanged, quick, [this](QWindow::Visibility v) {
    if (v == QWindow::Hidden || v == QWindow::Minimized) return;
    guestsMoved = true;
    ask();
  });
  // a scene graph that cannot draw here (no GPU API, or Qt's software adaptation, which draws no custom material):
  // every window is raster's
  QObject::connect(quick, &QQuickWindow::sceneGraphError, quick, [](QQuickWindow::SceneGraphError, const QString &m) {
    fallBack("Qt Quick's scene graph failed: " + m);
    rasterNow();
  }, Qt::QueuedConnection);
  QObject::connect(quick, &QQuickWindow::sceneGraphInitialized, quick, [this] {
    QSGRendererInterface *r = quick->rendererInterface();
    if (view && r && r->graphicsApi() == QSGRendererInterface::Software) {
      fallBack("Qt Quick came up as its software adaptation, which draws no custom material");
      rasterNow();
    }
  }, Qt::QueuedConnection);
}

QuickView::~QuickView() {
  delete input;
  for (EuiItem *it : items) quickCounts.heldLayerBytes -= it->layerBytes;
  for (EuiItem *it : items) it->setParentItem(nullptr);
  qDeleteAll(items);
  items.clear();
  delete stage;
  delete quick;
}

void QuickView::ask() { stage->polish(); }

// whether a change to node `id` may change what the window shows: it is in the window, or its item still is (to be
// taken out). A change to what is in no window (a probe measuring words, rows made ahead) asks for no frame: raster
// paints nothing for it, and quick drew a frame of nothing
bool QuickView::shows(uint64_t id) const {
  if (attached(id)) return true;
  EuiItem *it = items.value(id);
  return it && it->parentItem();
}

void QuickView::touched(uint64_t id) {
  if (id == 0) id = root;   // the window's own: its size
  if (!id || !shows(id)) return;
  dirty.insert(id);
  ask();
}

void QuickView::moved(uint64_t id) {
  if (!shows(id)) return;
  stepped.insert(id);
  ask();
}

void QuickView::inserted(uint64_t id, bool back) {
  stacked.insert(id);
  if (back) returned.insert(id);
  touched(id);
}

void QuickView::freed(uint64_t id) {
  if (QQuickItem *g = guests.value(id)) g->setParentItem(nullptr);   // (the guest is its module's, and lives on)
  dirty.remove(id);
  stepped.remove(id);
  layers.remove(id);
  stacked.remove(id);
  returned.remove(id);
  editors.forget(id);
  if (id == root) root = 0;
  if (EuiItem *it = items.take(id)) {
    quickCounts.heldLayerBytes -= it->layerBytes;
    delete it;
  }   // (its children's items let go of it: each is let go on its own)
}

void QuickView::rooted(uint64_t id) {
  if (EuiItem *was = items.value(root); was && root != id) was->setParentItem(nullptr);
  root = id;
  if (id) returned.insert(id);
  touched(id);
}

void QuickView::all() {
  everything = true;
  ask();
}

bool QuickView::attached(uint64_t id) const {
  for (Node *n = node(id); n; n = node(n->parent))
    if (root && n == node(root)) return true;
  return false;
}

// where a node's item is drawn in the window (DESIGN.md: "Accessibility on Quick"), as it is now: what is touched synced
// first, as a screen reader may ask between a change and the frame that draws it
QRectF QuickView::extent(uint64_t id) {
  sync();
  EuiItem *it = items.value(id);
  if (!it || !it->window()) return QRectF();
  return it->mapRectToScene(QRectF(0, 0, it->width(), it->height()));
}

EuiItem *QuickView::itemOf(uint64_t id) {
  EuiItem *&it = items[id];
  if (!it) it = new EuiItem(id);
  return it;
}

bool QuickView::remaking() {
  bool any = false;
  for (auto i = items.cbegin(); i != items.cend(); ++i)
    if (i.value()->remake && i.value()->window()) {
      dirty.insert(i.key());
      any = true;
    }
  return any;
}

void QuickView::sync() {
  if (everything) {
    for (auto i = items.cbegin(); i != items.cend(); ++i) dirty.insert(i.key());
    if (root) dirty.insert(root);
    everything = false;
  }
  if (dirty.isEmpty() && stacked.isEmpty() && stepped.isEmpty() && !guestsMoved) return;
  QSet<uint64_t> done;
  const QSet<uint64_t> now = dirty, back = returned;
  dirty.clear();
  returned.clear();
  // what came back into the window first, each with all it holds: a change made to what is in no window is told to no
  // view, so a box taken out, changed and put back in one turn (its item never moved meanwhile) looked unchanged but for
  // itself. A Composer's row of Stop and Send is changed so with every reply: Stop's item was left in the row's after
  // Stop had gone, went out of the window and back with the row as its page did, its words' texture gone with its
  // paint node and nothing making it again (`remade` finds no view for a node in no window), and as Stop came back it
  // was its circle alone. (Before the rest: one of what it holds, touched too, would be brought up to date alone, and be
  // taken as done.)
  for (uint64_t id : back) syncNode(id, true, done);
  for (uint64_t id : now) syncNode(id, false, done);
  // a motion's steps: placed, turned and faded again, drawn the same
  for (uint64_t id : stepped)
    if (Node *n = node(id); n && !done.contains(id) && attached(id))
      if (EuiItem *it = items.value(id); it && it->parentItem()) {
        place(*n, *it);
        quickCounts.synced++;
        if (it->layered) layer(*n, *it);
        if (n->shadow.on || n->ring.isValid()) done.insert(id);   // (its parent draws its shadow and ring where it is now)
      }
  stepped.clear();
  // every layer kept on the screen's pixels where its item stands now
  for (uint64_t id : QSet<uint64_t>(layers))
    if (EuiItem *it = items.value(id); it && !done.contains(id))
      if (Node *n = node(id); n && it->parentItem()) layer(*n, *it);
  // each box a child of which was put in or moved, its children all put in order together
  QSet<uint64_t> restacking;
  for (uint64_t id : stacked)
    if (Node *n = node(id); n && id != root) restacking.insert(n->parent);
  stacked.clear();
  for (uint64_t id : restacking) restackChildren(id);
  // a web guest put in the window, shown or moved among its box's children: every layer drawn again (renewAll)
  if (guestsMoved) {
    guestsMoved = false;
    renewAll();
  }
  // the shadows and focus rings each box draws round its children, once they are all where they are now
  QSet<uint64_t> decorating;
  for (uint64_t id : done)
    if (Node *n = node(id); n && id != root)
      if (EuiItem *it = items.value(id); it && (it->decorated || n->shadow.on || n->ring.isValid())) {
        it->decorated = n->shadow.on || n->ring.isValid();
        decorating.insert(n->parent);
      }
  for (uint64_t id : decorating)
    if (Node *n = node(id); n && attached(id))
      if (EuiItem *it = items.value(id)) {
        decorations(*n, *it);
        it->update();
      }
}

void QuickView::syncNode(uint64_t id, bool deep, QSet<uint64_t> &done) {
  if (done.contains(id)) return;
  done.insert(id);
  Node *n = node(id);
  if (!n) return;
  if (!attached(id)) {   // out of the window: its item put aside, brought up to date as it comes back
    if (EuiItem *it = items.value(id); it && it->parentItem()) it->setParentItem(nullptr);
    return;
  }
  QQuickItem *under = stage;
  if (id != root) {
    EuiItem *p = items.value(n->parent);
    if (!p || !p->parentItem()) syncNode(n->parent, false, done);
    under = items.value(n->parent);
    if (!under) return;
  }
  quickCounts.synced++;
  EuiItem *it = itemOf(id);
  const bool fresh = it->parentItem() != under;
  if (fresh) {
    it->setParentItem(under);
    it->remake = true;   // (its paint node went as it left the window: the pictures it let go of made again)
    stacked.insert(id);
    if (guests.contains(id) || holdsGuest(*it)) guestsMoved = true;
  }
  place(*n, *it);
  lookOf(*n, *it);
  layer(*n, *it);
  hold(*it);
  it->update();
  if (fresh || deep) {   // just put in the window: all it holds, as it is now, and nothing it no longer holds
    putAside(id, *it);
    for (uint64_t c : n->children) syncNode(c, true, done);
  }
}

// a child taken from a box that was itself out of the window went with nothing told of it: its item was still in the
// box's, drawn there, as the box came back
void QuickView::putAside(uint64_t id, EuiItem &it) {
  const QList<QQuickItem *> held = it.childItems();
  for (QQuickItem *k : held) {
    const uint64_t c = k->property("eui").toULongLong();
    if (!c || items.value(c) != k) continue;   // (a guest's, or one Qt made for a layer)
    if (Node *n = node(c); !n || n->parent != id) k->setParentItem(nullptr);
  }
}

void QuickView::embed(uint64_t id, QQuickItem *guest) {
  if (QQuickItem *was = guests.value(id); was && was != guest) was->setParentItem(nullptr);
  if (guest) guests.insert(id, guest);
  else guests.remove(id);
  touched(id);
}

void QuickView::hold(EuiItem &it) {
  QQuickItem *g = guests.value(it.id);
  if (!g) return;
  if (g->parentItem() != &it) {
    g->setParentItem(&it);
    guestsMoved = true;
  }
  const QList<QQuickItem *> kids = it.childItems();
  if (!kids.isEmpty() && kids.first() != g) g->stackBefore(kids.first());
  g->setPosition(QPointF(0, 0));
  g->setSize(QSizeF(it.width(), it.height()));
}

// its children's items in the order of the node's children, after its embed's guest, as raster draws them: the whole
// box at once, each put after the one before it. One child at a time, each put beside a neighbour that might not be in
// its place yet, stacked siblings made in one frame in the order a QSet held them (Voidcraft's rail: a workspace's CPU
// pie drawn under its picture, a different few of five tiles each time the box was made again). A layered item takes
// the items Qt made for its layer with it, right after it: Qt moves them only as the item itself is moved, so a later
// sibling put after the item alone stood between it and its effect, which drew it over that sibling (Voidcraft's
// rail again: every mark under a round-cut picture of a tile made with its picture loaded).
void QuickView::restackChildren(uint64_t id) {
  Node *p = node(id);
  EuiItem *under = items.value(id);
  if (!p || !under) return;
  QList<QQuickItem *> want;
  if (QQuickItem *g = guests.value(id); g && g->parentItem() == under) want.append(g);
  for (uint64_t c : p->children)
    if (EuiItem *it = items.value(c); it && it->parentItem() == under) {
      want.append(it);
      if (it->layered) layerItems(*it, want);
    }
  // (nothing moved where they are in order already: a reorder makes the scene graph rebuild the box's children)
  QList<QQuickItem *> now;
  for (QQuickItem *k : under->childItems())
    if (want.contains(k)) now.append(k);
  if (now == want) return;
  for (qsizetype i = 1; i < want.size(); i++) want[i]->stackAfter(want[i - 1]);
  // each layered child that moved among them drawn again from its item, and every layer where what moved holds a web
  // guest (renewAll): what a texture held before a restack is not left on the screen until something in it changes
  for (qsizetype i = 0; i < want.size(); i++) {
    if (i < now.size() && now[i] == want[i]) continue;
    if (EuiItem *it = items.value(want[i]->property("eui").toULongLong()); it == want[i] && it->layered) renew(*it);
    if (holdsGuest(*want[i])) guestsMoved = true;
  }
}

// the items an item's layer (QQuickItemLayer) put in its parent, as Qt stacks them after it: its ShaderEffectSource,
// then its effect, then, where the effect has a layer of its own (a blur's second pass), that one's source and effect.
// Each found from the effect the view knows (effectOf), whose "source" is its ShaderEffectSource
void QuickView::layerItems(QQuickItem &it, QList<QQuickItem *> &into) {
  QQuickItem *from = &it;
  for (int depth = 0; depth < 4; depth++) {   // (two passes at most)
    QQuickItem *e = effectOf(*from);
    if (!e) return;
    if (auto *s = qvariant_cast<QQuickItem *>(e->property("source")); s && s->parentItem() == it.parentItem())
      into.append(s);
    into.append(e);
    from = e;
  }
}

// where the node stands in its parent, at fractions of a pixel; shown, seen through, turned and scaled about its own
// box's middle, clipping, as raster draws it
void QuickView::place(Node &n, EuiItem &it) {
  const double z = zoomNow();
  if (&n == node(root)) {
    it.setPosition(QPointF(0, 0));
    it.setSize(QSizeF(quick->width(), quick->height()));
  } else {
    it.setPosition(QPointF(z * (n.x + n.moveX), z * (n.y + n.moveY)));
    it.setSize(n.ownF.size());
  }
  const bool was = it.isVisible();
  it.setVisible(shownNow(n));
  if (!was && it.isVisible() && holdsGuest(it)) guestsMoved = true;   // (a tab holding a guest shown)
  it.setOpacity(opacityNow(n));
  it.turn->set(QPointF(it.width() / 2, it.height() / 2), rotationNow(n), scaleNow(n));
  it.setClip(n.clip && &n != node(root) && !(it.layered && it.layerCut >= 0));   // (a layer that cuts clips it)
  if (QQuickItem *g = guests.value(it.id); g && g->parentItem() == &it) g->setSize(QSizeF(it.width(), it.height()));
}

// drawn apart, through its layer and an effect, where raster draws it through an EuiEffect and the scene graph cannot
// draw it straight: seen through as a whole (a box that holds more than one thing), cut to its rounded corners where
// what it holds reaches past them, tinted, darkened, multiplied or faded where it is not words or a picture (which
// their own pass treats), blurred, and small and turned (raster turns a picture of it made on the screen's pixels and
// smooths it as it turns it: a ring's half turned into view is that much wider than its exact shape)
void QuickView::layer(Node &n, EuiItem &it) {
  const double o = opacityNow(n);
  const bool group = o > 0 && o < 1 && !leafNow(n) && !lendsOpacityNow(n);
  // (raster's wantsEffect: a box that cuts something small turned at its exact edges, a fraction of a pixel in, or at
  // its rounded corners where what it holds reaches past them; a scissor cuts at whole pixels, with no smoothed edge).
  // A large box is cut by its scissor: raster cuts one exactly only so that a small thing turned in it (a ring's half)
  // shows no sliver past a small window's edge, and a panel drawn apart would be drawn again whole at each step of a
  // glyph turning in it, where raster draws again what is under the glyph alone
  const bool small = n.w > 0 && n.h > 0 && n.w <= 256 && n.h <= 256;
  const bool cut = n.clip && !n.children.empty() && ((n.cutsExactly && small) || (n.radius > 0 && reachesCornersNow(n)));
  const bool picture = n.kind == EUI_TEXT || n.kind == EUI_IMAGE;
  const bool treats = !picture && (n.tint.isValid() || n.multiply.isValid() || n.darken > 0 || n.fadeAcross);
  const bool blurs = n.blur > 0;
  const bool turned = turnsNow(n) && small;
  const bool wanted = group || cut || treats || blurs || turned;
  QObject *layer = qvariant_cast<QObject *>(it.property("layer"));
  if (!layer) return;
  if (wanted) {
    // what it holds spilling past it, where it does not clip, as raster's widget grows to hold it (and a blur spreads
    // over all its widget holds, as raster's)
    QRectF area = n.clip || (n.kind != EUI_BOX && !blurs) ? QRectF(QPointF(0, 0), n.ownF.size())
                                                         : QRectF(-n.ownF.topLeft(), QSizeF(n.widget->size()));
    // from a whole pixel of the screen where it stands now, in whole pixels, so the layer's picture is drawn pixel for
    // pixel rather than resampled a fraction of one along (re-aligned each sync: an item it is in may have moved)
    const double dpr = quick->devicePixelRatio();
    // (where what it is in turns or scales, its pixels are where the turn puts them: none to align to; its own turn is
    // the effect's, which turns the layer's picture made square to the screen, as raster turns its picture)
    bool square = true;
    for (const Node *a = node(n.parent); a && square; a = node(a->parent))
      square = rotationNow(*a) == 0 && scaleNow(*a) == QPointF(1, 1);
    // (turned or scaled, a clear pixel of the screen's round it, so its edges are smoothed as the effect turns it, as
    // raster's painter smooths a picture it turns, rather than cut on the screen's pixels)
    const bool plain = !turnsNow(n) && scaleNow(n) == QPointF(1, 1) && square;
    if (!plain) area.adjust(-1 / dpr, -1 / dpr, 1 / dpr, 1 / dpr);
    // (blurred: from the pixel of its widget's, at or before its corner, that is on one of the screen's, as raster makes
    // the picture it blurs (EuiEffect's onGrid), so the blur reads the same pixels past the same edges)
    if (blurs && plain) {
      auto onScreen = [&](double corner) {
        for (int v = 0; v > -16; v--)
          if (const double d = (corner + v) * dpr; std::abs(d - std::round(d)) < 1e-3) return double(v);
        return 0.0;
      };
      area.setLeft(area.left() + onScreen(n.ax + area.left()));
      area.setTop(area.top() + onScreen(n.ay + area.top()));
    }
    const QPointF at = (QPointF(n.ax, n.ay) + area.topLeft()) * dpr;
    const QPointF back = square ? QPointF(at.x() - std::floor(at.x() + 1e-6), at.y() - std::floor(at.y() + 1e-6)) : QPointF();
    const QSize texels(std::max(1, int(std::ceil(area.width() * dpr + back.x() - 1e-6))),
                       std::max(1, int(std::ceil(area.height() * dpr + back.y() - 1e-6))));
    const QRectF rect(area.topLeft() - back / dpr, QSizeF(texels) / dpr);
    it.layerCut = cut ? zoomNow() * n.radius : -1;
    it.setClip(n.clip && !cut);   // (the layer's own box and its cut clip it)
    it.layerTreats = treats;
    if (rect != it.layerRect || texels != it.layerTexels || !it.layered) {
      it.layerRect = rect;
      it.layerTexels = texels;
      layer->setProperty("sourceRect", rect);
      layer->setProperty("textureSize", texels);
    }
  }
  if (wanted != it.layered) {
    if (wanted) {
      layer->setProperty("effect", QVariant::fromValue<QQmlComponent *>(&effect));
      layer->setProperty("smooth", true);
    }
    layer->setProperty("enabled", wanted);
    it.layered = wanted;
    if (wanted) layers.insert(it.id);
    else layers.remove(it.id);
  }
  if (wanted) {
    blurred(it, blurs);
    // its effects drawn again only where how they draw it changed (each update a frame's work, every sync)
    const EuiEffectItem::Treatment t = treatment(it.id);
    const size_t now = qHashMulti(0, t.rect.x(), t.rect.y(), t.rect.width(), t.rect.height(), t.texels.width(),
                                  t.texels.height(), t.own.width(), t.own.height(), t.cut, t.tint.rgba(),
                                  t.tint.isValid(), t.multiply.rgba(), t.multiply.isValid(), t.darken, t.fadeStart,
                                  t.fadeEnd, t.fadeAcross, t.blur);
    if (now != it.treatedAs) {
      it.treatedAs = now;
      refreshEffect(it);
    }
  } else it.treatedAs = 0;
  // what its layer holds (and the blur's second, the same size)
  const int64_t bytes = wanted ? int64_t(it.layerTexels.width()) * it.layerTexels.height() * 4 * (blurs ? 2 : 1) : 0;
  quickCounts.heldLayerBytes += bytes - it.layerBytes;
  it.layerBytes = bytes;
}

// the effect drawing an item's layer (its first pass), and the effects drawing that one's (its second)
QQuickItem *QuickView::effectOf(QQuickItem &source) {
  if (!source.parentItem()) return nullptr;
  for (QQuickItem *c : source.parentItem()->childItems()) {
    if (c == &source || !EuiEffectItem::of(c)) continue;
    auto *from = qvariant_cast<QQuickItem *>(c->property("source"));
    if (from && qvariant_cast<QQuickItem *>(from->property("sourceItem")) == &source) return c;
  }
  return nullptr;
}

// a blur drawn in two passes: the first pass's effect blurs the item's layer across into a layer of its own, the same
// size, whose effect blurs it down onto the window (blur.frag)
void QuickView::blurred(EuiItem &it, bool blurs) {
  QQuickItem *first = effectOf(it);
  if (!first) return;
  QObject *layer = qvariant_cast<QObject *>(first->property("layer"));
  if (!layer) return;
  const bool on = layer->property("enabled").toBool();
  if (blurs) {
    if (layer->property("sourceRect").toRectF() != it.layerRect) layer->setProperty("sourceRect", it.layerRect);
    if (layer->property("textureSize").toSize() != it.layerTexels) layer->setProperty("textureSize", it.layerTexels);
  }
  if (blurs == on) return;
  if (blurs) {
    layer->setProperty("effect", QVariant::fromValue<QQmlComponent *>(&blurDown));
    layer->setProperty("smooth", true);
  }
  layer->setProperty("enabled", blurs);
}

// the effects of an item's layer drawn again: its treatment changed
void QuickView::refreshEffect(EuiItem &it) {
  if (QQuickItem *first = effectOf(it)) {
    first->update();
    if (QQuickItem *second = effectOf(*first)) second->update();
  }
}

// an item's layer drawn again from the item in the next frame: its first pass's effect, and a blur's second, whose layer
// holds the first and is drawn first (each EuiEffectItem::renew)
void QuickView::renew(EuiItem &it) {
  if (auto *first = EuiEffectItem::of(effectOf(it))) {
    first->renew();
    if (auto *second = EuiEffectItem::of(effectOf(*first))) second->renew();
  }
}

bool QuickView::holdsGuest(QQuickItem &it) const {
  for (const QPointer<QQuickItem> &g : guests)
    if (g && (g == &it || it.isAncestorOf(g))) return true;
  return false;
}

// Every layer drawn again from its item, and each web guest's items drawn again (each update()d, so Qt WebEngine's
// delegate puts its page's latest frame in the scene graph anew), once a guest has been put in the window, shown or
// restacked, or the window has come back into sight. Voidcraft's desktop (0.1.83, Qt 6.12.1, KDE, 2026-12-07) showed a
// Monaco tab's code, blurred and squeezed into the oval of the theme's glow (a picture blurred and cut round, drawn
// through its layer), where the editor stood, until the pointer moved over it: the glow's layer texture held the web
// page's frame, which neither changes in the glow (none) nor Chromium (no new frame, nothing moving) replaced. A
// layer's texture is drawn only as something in it changes, so whatever its memory came to hold stayed on the screen;
// now each layer is drawn whole again at those moments, a frame's work for each, never at every frame
void QuickView::renewAll() {
  for (uint64_t id : layers)
    if (EuiItem *it = items.value(id); it && it->parentItem()) renew(*it);
  std::function<void(QQuickItem *)> again = [&](QQuickItem *i) {
    i->update();
    for (QQuickItem *c : i->childItems()) again(c);
  };
  for (const QPointer<QQuickItem> &g : guests)
    if (g && g->window()) again(g);
}

EuiEffectItem::Treatment QuickView::treatment(uint64_t id) {
  EuiEffectItem::Treatment t;
  Node *n = node(id);
  EuiItem *it = items.value(id);
  if (!n || !it) return t;
  t.rect = it->layerRect;
  t.texels = it->layerTexels;
  t.own = QRectF(QPointF(0, 0), n->ownF.size());
  t.cut = it->layerCut;
  if (it->layerTreats) {
    t.tint = n->tint;
    t.multiply = n->multiply;
    t.darken = n->darken;
    t.fadeAcross = n->fadeAcross;
    t.fadeStart = zoomNow() * n->fadeStart;
    t.fadeEnd = zoomNow() * n->fadeEnd;
  }
  // (raster's: half the blur, in the screen's pixels, three times over)
  if (n->blur > 0) t.blur = int(std::round(zoomNow() * n->blur / 2 * quick->devicePixelRatio()));
  return t;
}

// what the node draws itself, as raster's widget for it paints
void QuickView::lookOf(Node &n, EuiItem &it) {
  EuiItem::Look &l = it.look;
  const double z = zoomNow();
  const bool isRoot = &n == node(root);
  l.own = isRoot ? QRectF(0, 0, quick->width(), quick->height()) : QRectF(QPointF(0, 0), n.ownF.size());
  const bool box = n.kind == EUI_BOX || ((n.kind == EUI_VIDEO || n.kind == EUI_AUDIO) && !media);
  l.box = box;
  if (box) {
    l.fill = n.background;
    l.paint = n.gradient;
    l.radius = z * n.radius;
    l.borderWidth = z * n.borderWidth;
    l.border = n.borderColor;
    // its figures: the SVG in the program's units over its widget, drawn into its own box, as EuiBox draws them
    if (n.figures.isEmpty()) l.figures = EuiItem::Picture();
    else {
      const double dpr = quick->devicePixelRatio();
      const QString from = QString::fromLatin1(n.figures.toBase64()) + QString(" %1 %2 %3 %4").arg(l.own.width())
                               .arg(l.own.height()).arg(dpr).arg(z);
      if (from != it.contentMadeFrom || it.remake || (l.figures.image.isNull() && !l.figures.sent)) {
        QSize size(int(std::ceil(l.own.width() * dpr)), int(std::ceil(l.own.height() * dpr)));
        QImage img(size.expandedTo(QSize(1, 1)), QImage::Format_ARGB32_Premultiplied);
        img.fill(Qt::transparent);
        QPainter p(&img);
        p.setRenderHint(QPainter::Antialiasing);
        p.scale(dpr, dpr);
        QSvgRenderer drawing(n.figures);
        drawing.setViewBox(QRectF(0, 0, n.widget->width() / z, n.widget->height() / z));
        drawing.render(&p, l.own);
        p.end();
        l.figures = {img, QRectF(QPointF(0, 0), QSizeF(size) / dpr), ++pictures};
        it.contentMadeFrom = from;
      }
    }
  }
  l.content = EuiItem::Picture();
  l.inverted = EuiItem::Picture();
  l.snapped = false;
  l.cut = -1;
  l.tint = l.multiply = QColor();
  l.darken = l.fadeStart = l.fadeEnd = 0;
  l.fadeAcross = 0;
  if (n.kind == EUI_TEXT || n.kind == EUI_IMAGE) {   // treated in their own pass, as raster's effect treats them
    l.tint = n.tint;
    l.multiply = n.multiply;
    l.darken = n.darken;
    l.fadeAcross = n.fadeAcross;
    l.fadeStart = z * n.fadeStart;
    l.fadeEnd = z * n.fadeEnd;
  }
  if (n.kind == EUI_TEXT) {
    l.content = painted(it.id, n, true);
    l.snapped = true;
  } else if (n.kind == EUI_IMAGE && (!n.pixmap.isNull() || !n.svg.isEmpty())) {
    // scaled once to its box in the screen's pixels, an SVG drawn at that size, as EuiImage draws it; cut to its
    // rounded corners
    const double dpr = quick->devicePixelRatio();
    const QSize want = (n.ownF.size() * dpr).toSize();
    // (its own pixels where they are many fewer, or not smoothed: the GPU stretches them)
    const QSize made = n.svg.isEmpty() ? pictureAt(want, n.pixmap.size(), n.smooth) : want;
    const QString from = QString("%1 %2 %3x%4").arg(n.pixmap.cacheKey()).arg(qHash(n.svg)).arg(made.width()).arg(made.height());
    if (from != it.contentMadeFrom || it.remake || (it.made.image.isNull() && !it.made.sent)) {
      QImage img;
      if (!want.isEmpty()) {
        if (!n.svg.isEmpty()) {
          img = QImage(want, QImage::Format_ARGB32_Premultiplied);
          img.fill(Qt::transparent);
          QPainter ip(&img);
          QSvgRenderer(n.svg).render(&ip, QRectF(QPointF(0, 0), QSizeF(want)));
        } else img = n.pixmap.toImage().scaled(made, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
      }
      it.made = {img, QRectF(), ++pictures};
      it.contentMadeFrom = from;
    }
    l.content = it.made;
    l.content.at = QRectF(QPointF(0, 0), n.ownF.size());
    l.cut = n.radius > 0 ? z * n.radius : -1;
    l.smooth = n.smooth;
  } else if ((n.kind == EUI_VIDEO || n.kind == EUI_AUDIO) && media) {
    // a video's frame, a texture of its own each frame (DESIGN.md: "Embeds on Quick"): fitted in its box, or covering
    // it, cut to it, as raster's player paints it
    bool cover = false;
    const QImage f = media->frame(n, cover);
    const QSizeF box = n.ownF.size(), pic = f.size();
    if (!f.isNull() && !box.isEmpty() && !pic.isEmpty()) {
      const double k = cover ? std::max(box.width() / pic.width(), box.height() / pic.height())
                             : std::min(box.width() / pic.width(), box.height() / pic.height());
      if (cover) {   // all of the frame, past its box, cut to it, as raster's player draws it
        const QSizeF shown = pic * k;
        l.content = {f, QRectF(QPointF((box.width() - shown.width()) / 2, (box.height() - shown.height()) / 2), shown),
                     ++pictures};
        l.cut = 0;
      } else {
        const QSizeF shown = pic * k;
        l.content = {f, QRectF(QPointF((box.width() - shown.width()) / 2, (box.height() - shown.height()) / 2), shown),
                     ++pictures};
      }
    }
  } else if (isEditor(n.kind)) {
    // their widgets' own paint, kept as they repaint themselves (QuickEditors; DESIGN.md: "Input and editing on Quick")
    editors.watch(it.id, n.widget);
    l.content = painted(it.id, n, false, &l.inverted);
    l.snapped = true;
  }
  it.remake = false;   // (what it let go of made again above, where it still shows it)
  decorations(n, it);
}

// the shadows and focus rings round its children, which raster's EuiBox paints over its own look and under them
void QuickView::decorations(Node &n, EuiItem &it) {
  EuiItem::Look &l = it.look;
  l.shadows.clear();
  l.rings.clear();
  const double z = zoomNow();
  for (uint64_t cid : n.children) {
    Node *c = node(cid);
    if (!c || !shownNow(*c)) continue;
    const QRectF at(QPointF(z * (c->x + c->moveX), z * (c->y + c->moveY)), c->ownF.size());
    if (c->shadow.on)
      if (EuiItem *ci = items.value(cid)) l.shadows.push_back(shadowOf(*c, *ci));
    if (c->ring.isValid()) {   // as wide and as far out as the app's focus look says, else 2 wide and 1.5 out
      const double w = c->ringWidth < 0 ? 2.0 : c->ringWidth, o = c->ringOffset < 0 ? 1.5 : c->ringOffset;
      const double r = z * (c->ringRadius > 0 ? c->ringRadius : c->radius) + o;
      l.rings.push_back({at.adjusted(-o, -o, o, o), r, w, c->ring, l.shadows.size()});
    }
  }
}

// a child's shadow: its rounded box filled and blurred, as raster's paintShadow makes it, once for its size and look
EuiItem::Picture QuickView::shadowOf(Node &c, EuiItem &ci) {
  const Shadow &s = c.shadow;
  const double z = zoomNow(), dpr = quick->devicePixelRatio();
  const int pad = int(std::ceil(z * s.blur * 2));
  const QSizeF own = c.ownF.size();
  const QSize want(int(own.width()) + 2 * pad, int(own.height()) + 2 * pad);
  const QString from = QString("%1x%2 %3 %4 %5 %6 %7").arg(want.width()).arg(want.height()).arg(dpr).arg(s.color.rgba())
                           .arg(c.radius).arg(s.blur).arg(z);
  if (from != ci.shadowMadeFrom || ci.shadow.image.isNull()) {
    QImage img(want * dpr, QImage::Format_ARGB32_Premultiplied);
    img.setDevicePixelRatio(dpr);
    img.fill(Qt::transparent);
    QPainter ip(&img);
    ip.setRenderHint(QPainter::Antialiasing);
    ip.setPen(Qt::NoPen);
    ip.setBrush(s.color);
    ip.drawRoundedRect(QRectF(pad, pad, own.width(), own.height()), z * c.radius, z * c.radius);
    ip.end();
    blurNow(img, int(std::round(z * s.blur / 2 * dpr)));
    img.setDevicePixelRatio(1);
    ci.shadow = {img, QRectF(), ++pictures};
    ci.shadowMadeFrom = from;
  }
  EuiItem::Picture p = ci.shadow;
  // (its own pixels, put on the screen's nearest as raster draws a picture: EuiItem, snapped)
  p.at = QRectF(z * (c.x + c.moveX) - pad + z * s.x, z * (c.y + c.moveY) - pad + z * s.y, p.image.width() / dpr,
                p.image.height() / dpr);
  return p;
}

// a node's widget painted into a picture on the screen's pixels as they fall where it stands now: the painter as the
// window's would be at its widget's corner (scaled to the screen's pixels, the fraction of one its corner is past a
// whole one), so what is painted is what raster paints, pixel for pixel
EuiItem::Picture QuickView::painted(uint64_t id, Node &n, bool words, EuiItem::Picture *inverted) {
  QWidget *w = n.widget;
  const double dpr = quick->devicePixelRatio();
  const QPointF corner(n.ax - n.ownF.left(), n.ay - n.ownF.top());   // its widget's, in the window
  const QPointF device = corner * dpr;
  const QPointF whole(std::floor(device.x() + 1e-6), std::floor(device.y() + 1e-6));
  const QPointF f = device - whole;
  const QSize size(int(std::ceil(w->width() * dpr + f.x())), int(std::ceil(w->height() * dpr + f.y())));
  if (size.isEmpty()) return EuiItem::Picture();
  // painted twice on an opaque ground, black and then white, as raster paints onto its window's opaque store: Qt's
  // raster engine places and blends glyphs otherwise on a picture seen through (a line at a fraction of a pixel down
  // drawn on whole ones), so what is painted is read back as colour and coverage from the two
  // (a widget's on a picture with an alpha channel, opaque, as raster's window paints the editors: Qt then draws a caret
  // in its pen's colour, where on one without it inverts what is under it, QTextLayout::drawCursor)
  auto paint = [&](const QColor &ground) {
    QImage img(size, words ? QImage::Format_RGB32 : QImage::Format_ARGB32_Premultiplied);
    img.fill(ground);
    QPainter p(&img);
    p.translate(f);
    p.scale(dpr, dpr);
    if (words) paintWordsNow(id, p);
    else w->render(&p, QPoint(), QRegion(), QWidget::DrawChildren);
    p.end();
    return img;
  };
  const QImage onBlack = paint(Qt::black), onWhite = paint(Qt::white);
  QImage img(size, QImage::Format_ARGB32_Premultiplied);
  // what inverts what is under it (an editor's caret, drawn with RasterOp_NotDestination): over black it is white as
  // far as it covers, over white black, so the white is darker than the black; at coverage c, b = c and w = 1 − c. At
  // half coverage or less it is the same as grey ink at twice that coverage over anything (g + 2c(½ − g)), which the
  // picture holds as it is; past half it is drawn apart, as an inversion of what is under it (EuiPictureNode::setInverts)
  QImage inverts;
  bool inverting = false;
  if (inverted) {
    inverts = QImage(size, QImage::Format_ARGB32_Premultiplied);
    inverts.fill(Qt::transparent);
  }
  for (int y = 0; y < size.height(); y++) {
    auto *b = reinterpret_cast<const QRgb *>(onBlack.constScanLine(y));
    auto *k = reinterpret_cast<const QRgb *>(onWhite.constScanLine(y));
    auto *out = reinterpret_cast<QRgb *>(img.scanLine(y));
    auto *inv = inverted ? reinterpret_cast<QRgb *>(inverts.scanLine(y)) : nullptr;
    for (int x = 0; x < size.width(); x++) {
      const int dr = qRed(k[x]) - qRed(b[x]), dg = qGreen(k[x]) - qGreen(b[x]), db = qBlue(k[x]) - qBlue(b[x]);
      if (inv && (dr < 0 || dg < 0 || db < 0)) {
        const int c = std::clamp((255 * 3 - dr - dg - db) / 6, 0, 255);   // (b − w + 1) / 2, the channels' mean
        inv[x] = qRgba(c, c, c, c);
        out[x] = 0;
        inverting = true;
        continue;
      }
      // over black a colour C at coverage a is C·a; over white C·a + 1 − a: a is 1 less the difference
      const int a = 255 - std::max({dr, dg, db, 0});
      out[x] = qRgba(std::min(qRed(b[x]), a), std::min(qGreen(b[x]), a), std::min(qBlue(b[x]), a), a);
    }
  }
  const QRectF at(whole / dpr - QPointF(n.ax, n.ay), QSizeF(size) / dpr);
  if (inverted) *inverted = inverting ? EuiItem::Picture{inverts, at, ++pictures} : EuiItem::Picture();
  return {img, at, ++pictures};
}

bool QuickView::seen(const Node &n) {
  if (!quick->isVisible() || !quick->isExposed() || !root) return false;
  const double z = zoomNow();
  // where it stands without what its motion moves it by, which may carry it out of view and back
  QRectF r(n.ax - z * n.moveX, n.ay - z * n.moveY, n.ownF.width(), n.ownF.height());
  const Node *top = node(root);
  for (const Node *a = &n; a != top; a = node(a->parent)) {
    if (!a || !shownNow(*a)) return false;
    const Node *p = node(a->parent);
    if (!p) return false;
    if (p != top && p->clip) {
      // (cut away whole by a box it is in: a row scrolled out of view, whose motion rests, as raster's does)
      r &= QRectF(p->ax, p->ay, p->ownF.width(), p->ownF.height());
      if (r.isEmpty()) return false;
    }
  }
  return r.adjusted(-1, -1, 1, 1).intersects(QRectF(0, 0, quick->width(), quick->height()));
}

// How the first quick window came up, for eui_start_report: how long the check took and how it was answered, and how
// long the first QuickView took to make (its QQuickWindow, whose making chooses Qt Quick's render loop and so starts
// the platform's GL: "The quick renderer's first window")
namespace {
double checkMs = -1, windowMs = -1;
QString answeredBy = "none";
}

// why Qt Quick's scene graph will not draw through a GPU API here, or nothing where it will, worked out once, as the
// first window is. Where the platform renders nothing through the RHI (Qt's offscreen, minimal, linuxfb and vnc
// platforms: no RhiBasedRendering, which Qt Quick reads from the platform's private side, offscreen even where it can
// make a GLX context on an X display) or has no GL (no driver, Wayland with no EGL), Qt Quick takes its software
// adaptation by itself, unasked, and its renderer crashed on the first frame over the layer's own materials (a null in
// its node walk, before `sceneGraphInitialized` could say it); found when quick became the default and the smoke walk
// ran offscreen. Another API asked for (QSG_RHI_BACKEND=vulkan) is Qt Quick's to start, and `sceneGraphError` says it
// where it cannot.
//
// Whether GL works is first asked of Qt itself, as Qt Quick asks it the moment its window is made, to choose its render
// loop (QSGRenderLoop::instance: the platform's ThreadedOpenGL), an answer Qt works out once and keeps: on xcb's GLX by
// making a context and making it current (QGLXContext::queryDummyContext), on Wayland by EGL coming up for its client
// buffers. Where Qt says yes, GL is up and nothing more is made here (it was a context made and dropped on the drawing
// thread, beside the one Qt makes for the same question, before the app's content was built); a context that still
// cannot be made is the scene graph's to say (`sceneGraphError`), and raster takes the window then, as for any failure.
// Where Qt says no, that may be no GL or GL Qt keeps to one thread (llvmpipe, nouveau, an old Mesa,
// QT_XCB_NO_THREADED_OPENGL), so a context is made and dropped, as before, and that answers it.
static QString noGpuHere() {
  static const QString why = [] {
    QElapsedTimer took;
    took.start();
    const QString platform = QGuiApplication::platformName();
    QString answer;
    if (platform == "offscreen" || platform == "minimal" || platform == "linuxfb" || platform == "vnc") {
      answer = "Qt's " + platform + " platform draws through no GPU API";
      answeredBy = "platform";
    } else if (QQuickWindow::graphicsApi() != QSGRendererInterface::OpenGL) {
      answeredBy = "api";
    } else if (QOpenGLContext::supportsThreadedOpenGL()) {
      answeredBy = "qt";
    } else {
      answeredBy = "probe";
      QOpenGLContext probe;
      if (!probe.create()) answer = "no OpenGL context can be made on Qt's " + platform + " platform";
    }
    checkMs = took.nsecsElapsed() / 1e6;
    return answer;
  }();
  return why;
}

// the check and the first window, in ms (eui_start_report): `check <ms> <how> window <ms>`, -1 for what was not done
QString quickStarted() {
  return QString("check %1 %2 window %3").arg(qRound(checkMs)).arg(answeredBy).arg(qRound(windowMs));
}

// the quick renderer's view of a window, where Qt Quick can draw with a GPU API here (a software adaptation asked for
// draws no custom material); its window and raster's widget tree beside it, never on the screen
View *quickView(QWidget *model, Surface **made) {
  // (asked for by the program, or by Qt's variables, which Qt Quick reads only as its scene graph starts, too late to
  // be told here: a run with QT_QUICK_BACKEND=software crashed as the offscreen platform did, below)
  const auto software = [](const QByteArray &b) { return b == "software" || b == "softwarecontext"; };
  if (software(QQuickWindow::sceneGraphBackend().toUtf8()) || software(qgetenv("QT_QUICK_BACKEND")) ||
      software(qgetenv("QMLSCENE_DEVICE")) || QQuickWindow::graphicsApi() == QSGRendererInterface::Software) {
    if (checkMs < 0) answeredBy = "asked";
    fallBack("Qt Quick is asked for its software adaptation, which draws no custom material");
    return nullptr;
  }
  const QString noGpu = noGpuHere();
  if (!noGpu.isEmpty()) {
    fallBack(noGpu);
    return nullptr;
  }
  QElapsedTimer took;
  took.start();
  model->setAttribute(Qt::WA_DontShowOnScreen);
  auto *v = new QuickView(model);
  model->installEventFilter(&v->unpainted);   // drawn only when asked for a picture of it (render), never to a store
  *made = v->surface;
  if (windowMs < 0) windowMs = took.nsecsElapsed() / 1e6;
  return v;
}

}  // namespace eui

namespace eui {

int64_t QuickView::pictureBytes() {
  QSet<qint64> seen;
  int64_t bytes = 0;
  auto count = [&](const EuiItem::Picture &p) {
    if (p.image.isNull() || seen.contains(p.image.cacheKey())) return;
    seen.insert(p.image.cacheKey());
    bytes += p.image.sizeInBytes();
  };
  for (EuiItem *it : items) {
    const EuiItem::Look &l = it->look;
    for (const EuiItem::Picture &p : l.shadows) count(p);
    count(l.figures);
    count(l.content);
    count(l.inverted);
    count(it->made);
    count(it->shadow);
  }
  return bytes;
}

}  // namespace eui
