// What raster draws through an EuiEffect, drawn through a layer: everyui_qt_quick_effect.h.
#include "everyui_qt_quick_effect.h"
#include "everyui_qt_quick_picture.h"

#include <QPointer>
#include <QQuickWindow>
#include <QSGTextureProvider>

namespace eui {

std::function<EuiEffectItem::Treatment(uint64_t)> EuiEffectItem::treatment;

EuiEffectItem::EuiEffectItem() { setFlag(ItemHasContents); }

namespace {

// the layer's own picture of the item (its ShaderEffectSource, the layer's "source"), and the node it is of
QQuickItem *sourceOf(const QQuickItem *effect) { return qvariant_cast<QQuickItem *>(effect->property("source")); }

uint64_t nodeOf(const QQuickItem *source) {
  auto *item = source ? qvariant_cast<QQuickItem *>(source->property("sourceItem")) : nullptr;
  return item ? item->property("eui").toULongLong() : 0;
}

// an effect's piece: the layer's texture taken as the frame is drawn, after every item has been brought up to date
// (the layer's source may be brought up to date after the effect, and has made no texture yet as the effect is: taken
// then, the first frame of a layer drew nothing of it); a clear pixel until it has one
class Drawn : public EuiPictureNode {
public:
  QPointer<QSGTextureProvider> heard;
  QSGTexture *blank = nullptr;
  Drawn() { setFlag(UsePreprocess); }
  ~Drawn() override {
    setTexture(nullptr, false);
    delete blank;
  }
  void preprocess() override {
    QSGTexture *now = heard ? heard->texture() : nullptr;
    setTexture(now ? now : blank, false);
    setFlag(UsePreprocess);   // (setTexture leaves it as it found an owned texture)
    EuiPictureNode::preprocess();
  }
};

}  // namespace

QSGNode *EuiEffectItem::updatePaintNode(QSGNode *old, UpdatePaintNodeData *) {
  QQuickItem *source = sourceOf(this);
  QSGTextureProvider *provider = source ? source->textureProvider() : nullptr;
  const uint64_t id = nodeOf(source);
  if (!provider || !id || !treatment) {
    delete old;
    return nullptr;
  }
  auto *drawn = old ? static_cast<Drawn *>(old) : new Drawn;
  if (!drawn->blank) {
    QImage clear(1, 1, QImage::Format_ARGB32_Premultiplied);
    clear.fill(Qt::transparent);
    drawn->blank = window()->createTextureFromImage(clear);
  }
  if (drawn->heard != provider) {   // drawn again as the layer draws its picture again
    QObject::connect(provider, &QSGTextureProvider::textureChanged, this, &QQuickItem::update, Qt::QueuedConnection);
    drawn->heard = provider;
  }
  if (!drawn->texture()) drawn->setTexture(provider->texture() ? provider->texture() : drawn->blank, false);
  const Treatment t = treatment(id);
  drawn->setRect(QRectF(0, 0, width(), height()));
  drawn->setCut(t.own, t.cut);
  drawn->setTreated(t.tint, t.darken, t.multiply, t.fadeAcross, t.fadeStart, t.fadeEnd);
  drawn->setSnapped(false);   // (its picture made on the screen's pixels where it stands: QuickView::layer)
  return drawn;
}

}  // namespace eui
