// A node as the quick renderer draws it: everyui_qt_quick_item.h.
#include "everyui_qt_quick_item.h"
#include "everyui_qt_view.h"
#include "everyui_qt_quick_box.h"
#include "everyui_qt_quick_picture.h"

#include <QCoreApplication>
#include <QQuickWindow>
#include <QSGNode>

namespace eui {

namespace {

// what an item has drawn, piece by piece, in the order they are drawn: kept between frames, so a picture already made
// into a texture is not made again
class Drawn : public QSGNode {
public:
  std::vector<EuiPictureNode *> shadows;
  std::vector<EuiBoxNode *> rings;
  EuiBoxNode *box = nullptr, *border = nullptr;
  EuiPictureNode *figures = nullptr, *content = nullptr, *inverted = nullptr;
  ~Drawn() override { drop(); }
  // every piece taken out, those not wanted again let go
  void drop() {
    removeAllChildNodes();
    for (auto *n : shadows) delete n;
    for (auto *n : rings) delete n;
    delete box;
    delete border;
    delete figures;
    delete content;
    delete inverted;
    shadows.clear();
    rings.clear();
    box = border = nullptr;
    figures = content = inverted = nullptr;
  }
};

// a picture's piece: made into a texture once for its key, at its place. Where `letGo`, its pixels are let go once they
// are in the texture (Qt's texture lets go of its own copy as it uploads it), so what the window shows is held once, on
// the GPU, and not again in the item: a piece already made for its key is kept as it is; one whose texture went with its
// node (its scene graph made again) is `lost`, and its item makes it again
EuiPictureNode *picture(EuiPictureNode *&piece, EuiItem::Picture &p, QQuickWindow *window, bool letGo, bool &lost) {
  if (p.image.isNull()) {
    if (p.sent && piece && piece->key == p.key && piece->texture()) {
      piece->setRect(p.at);
      return piece;
    }
    if (p.sent) lost = true;
    delete piece;
    piece = nullptr;
    return nullptr;
  }
  if (!piece) piece = new EuiPictureNode;
  if (piece->key != p.key || !piece->texture()) {
    QSGTexture *t = window->createTextureFromImage(p.image);
    quickCounts.textures++;
    quickCounts.texturePixels += uint64_t(p.image.width()) * p.image.height();
    t->setFiltering(QSGTexture::Linear);
    piece->setTexture(t, true);
    piece->key = p.key;
  }
  piece->setRect(p.at);
  if (letGo) {
    p.image = QImage();
    p.sent = true;
  }
  return piece;
}

}  // namespace

EuiItem::EuiItem(uint64_t id) : id(id), turn(new EuiTransform(this)) {
  setFlag(ItemHasContents);
  setProperty("eui", QVariant::fromValue<qulonglong>(id));
  turn->appendToItem(this);
}

void EuiItem::remade() {
  remake = true;
  const uint64_t node = id;
  QMetaObject::invokeMethod(qApp, [node] {
    if (View *v = viewOf(node)) v->touched(node);
  }, Qt::QueuedConnection);
}

QSGNode *EuiItem::updatePaintNode(QSGNode *old, UpdatePaintNodeData *) {
  quickCounts.drawn++;
  bool lost = false;   // (a picture let go whose texture went with its node: made again)
  Picture none;
  auto *drawn = old ? static_cast<Drawn *>(old) : new Drawn;
  QQuickWindow *w = window();
  drawn->removeAllChildNodes();
  // its fill, corners and border (the border over its figures where it has some, as raster draws them)
  const bool fills = look.box && (look.paint.kind || (look.fill.isValid() && look.fill.alpha() > 0));
  const bool borders = look.box && look.borderWidth > 0 && look.border.isValid();
  const bool figured = look.box && (!look.figures.image.isNull() || look.figures.sent);
  if (fills || (borders && !figured)) {
    if (!drawn->box) drawn->box = new EuiBoxNode;
    drawn->box->setBox(look.own, look.radius, 1);
    drawn->box->setFill(fills ? look.fill : QColor(Qt::transparent), fills ? look.paint : Paint(), w);
    drawn->box->setStroke(borders && !figured ? look.borderWidth : 0, look.border, false);
    drawn->appendChildNode(drawn->box);
  } else {
    delete drawn->box;
    drawn->box = nullptr;
  }
  if (auto *n = picture(drawn->figures, look.box ? look.figures : none, w, true, lost)) {
    n->setCut(QRectF(), -1);
    n->setTreated(QColor(), 0, QColor(), 0, 0, 0);
    n->setSnapped(true);
    drawn->appendChildNode(n);
  }
  if (borders && figured) {
    if (!drawn->border) drawn->border = new EuiBoxNode;
    drawn->border->setBox(look.own, look.radius, 1);
    drawn->border->setFill(QColor(Qt::transparent), Paint(), w);
    drawn->border->setStroke(look.borderWidth, look.border, false);
    drawn->appendChildNode(drawn->border);
  } else {
    delete drawn->border;
    drawn->border = nullptr;
  }
  // its picture: words, a picture, a widget's paint
  if (auto *n = picture(drawn->content, look.content, w, true, lost)) {
    if (made.key == look.content.key) {   // (its pixels let go here as well)
      made.image = QImage();
      made.sent = true;
    }
    n->setCut(look.own, look.cut);
    n->setTreated(look.tint, look.darken, look.multiply, look.fadeAcross, look.fadeStart, look.fadeEnd);
    n->setSnapped(look.snapped);
    n->setSmooth(look.smooth);
    drawn->appendChildNode(n);
  }
  // and what of it inverts what is under it, over all of it (an editor's caret, painted last)
  if (auto *n = picture(drawn->inverted, look.inverted, w, true, lost)) {
    n->setCut(look.own, look.cut);
    n->setTreated(QColor(), 0, QColor(), 0, 0, 0);
    n->setSnapped(look.snapped);
    n->setInverts(true);
    drawn->appendChildNode(n);
  }
  // the children's shadows and focus rings, child by child (a child's shadow, then its ring), over all it draws itself
  // and under the children (their own items, drawn after this), as raster's EuiBox paints them: a later child's shadow
  // falls over an earlier one's ring
  for (size_t i = look.shadows.size(); i < drawn->shadows.size(); i++) delete drawn->shadows[i];
  drawn->shadows.resize(look.shadows.size(), nullptr);
  for (size_t i = look.rings.size(); i < drawn->rings.size(); i++) delete drawn->rings[i];
  drawn->rings.resize(look.rings.size(), nullptr);
  size_t shadowed = 0;
  auto shadowsTo = [&](size_t end) {
    for (; shadowed < end && shadowed < look.shadows.size(); shadowed++)
      if (auto *n = picture(drawn->shadows[shadowed], look.shadows[shadowed], w, false, lost)) {
        n->setCut(QRectF(), -1);
        n->setTreated(QColor(), 0, QColor(), 0, 0, 0);
        n->setSnapped(true);
        drawn->appendChildNode(n);
      }
  };
  for (size_t i = 0; i < look.rings.size(); i++) {
    const Ring &r = look.rings[i];
    shadowsTo(r.shadowsBefore);
    auto *&n = drawn->rings[i];
    if (!n) n = new EuiBoxNode;
    n->setBox(r.box, r.radius, r.width / 2 + 2);
    n->setFill(QColor(), Paint(), w);
    n->setStroke(r.width, r.colour, true);
    drawn->appendChildNode(n);
  }
  shadowsTo(look.shadows.size());
  if (lost) remade();
  if (!drawn->childCount()) {
    delete drawn;
    return nullptr;
  }
  return drawn;
}

}  // namespace eui
