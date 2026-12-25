// What raster draws through an EuiEffect, drawn through a layer: everyui_qt_quick_effect.h.
#include "everyui_qt_quick_effect.h"
#include "everyui_qt_view.h"
#include "everyui_qt_quick_picture.h"

#include <QPointer>
#include <QQuickWindow>
#include <QSGDynamicTexture>
#include <QSGTextureProvider>

namespace eui {

std::function<EuiEffectItem::Treatment(uint64_t)> EuiEffectItem::treatment;

EuiEffectItem::EuiEffectItem(int pass) : pass(pass) {
  setFlag(ItemHasContents);
  setProperty("euiPass", pass);   // (what says an item is one of these: the layer is built with no RTTI)
}

EuiEffectItem *EuiEffectItem::of(QQuickItem *item) {
  return item && item->property("euiPass").isValid() ? static_cast<EuiEffectItem *>(item) : nullptr;
}

namespace {

// the layer's own picture of the item (its ShaderEffectSource, the layer's "source")
QQuickItem *sourceOf(const QQuickItem *effect) { return qvariant_cast<QQuickItem *>(effect->property("source")); }

// an effect's piece: the layer's texture taken as the frame is drawn, after every item has been brought up to date
// (the layer's source may be brought up to date after the effect, and has made no texture yet as the effect is: taken
// then, the first frame of a layer drew nothing of it); a clear pixel until it has one. The layer's picture is drawn
// again as it is taken (`updateTexture`), in the frame that changed what it holds; its ShaderEffectSource asking for
// a frame more each time its layer is to be drawn again (its `updateRequested`, heard as an update of its own) is not
// heard, so a motion inside a layer draws one frame a step, not two
class Drawn : public EuiPictureNode {
public:
  QPointer<QSGTextureProvider> heard;
  QPointer<QQuickItem> source;   // the layer's ShaderEffectSource
  // the layer's picture whose asking for frames it no longer hears (guarded: a layer made where one was let go, at the
  // same address, is another, and is quieted again)
  QPointer<QSGTexture> quieted;
  QSGTexture *blank = nullptr;
  std::shared_ptr<EuiEffectItem::Asked> asked;   // its item's too, which may be let go before this is
  // a blur's second pass: the first pass's layer, the item's own picture, which its own layer holds through the first
  // pass's effect
  QPointer<QSGTextureProvider> inner;
  Drawn() { setFlag(UsePreprocess); }
  ~Drawn() override {
    setTexture(nullptr, false);
    delete blank;
  }
  void preprocess() override {
    QSGTexture *now = heard ? heard->texture() : nullptr;
    if (!now && asked) asked->waiting = true;
    if (QQuickItem *from = source.data(); from && now && now != quieted) {
      // (by its address alone, never read: the source may be let go on the GUI thread as this is drawn)
      static const int update = QQuickItem::staticMetaObject.indexOfSlot("update()");
      const int asks = now->metaObject()->indexOfSignal("updateRequested()");
      if (asks >= 0 && update >= 0) QMetaObject::disconnect(now, asks, from, update);
      quieted = now;
    }
    // renewed: the layer marked to be drawn again from its item (QSGLayer's markDirtyTexture, a slot of its meta-object,
    // reached with no private header), which EuiPictureNode::preprocess's updateTexture below does in this frame, so its
    // texture holds its own item's pixels whatever its memory held before, not only once something in the layer changes.
    // (A blur's first pass is drawn inside its second's layer: renewing both, the second's grab runs this for the first)
    if (now && asked && asked->fresh.exchange(false)) QMetaObject::invokeMethod(now, "markDirtyTexture", Qt::DirectConnection);
    // a blur's second pass: the first pass's layer drawn again where what the item holds changed, and then this pass's
    // layer too, which holds that picture through the first pass's effect. A layer is drawn again only as something in
    // it changes, and nothing in the second's does as the first's picture is drawn anew (the first pass's effect draws
    // the same texture): a picture decoded after the blur's first frame (QtQuickParitySpec's, under load) stayed blank,
    // as did any change in a blurred box, until something renewed both passes
    if (inner)
      if (auto *first = qobject_cast<QSGDynamicTexture *>(inner->texture()); first && first->updateTexture()) {
        quickCounts.layers++;
        quickCounts.layerPixels += uint64_t(first->textureSize().width()) * first->textureSize().height();
        if (now) QMetaObject::invokeMethod(now, "markDirtyTexture", Qt::DirectConnection);
      }
    setTexture(now ? now : blank, false);
    setFlag(UsePreprocess);   // (setTexture leaves it as it found an owned texture)
    EuiPictureNode::preprocess();
  }
};

}  // namespace

uint64_t EuiEffectItem::nodeOf(const QQuickItem *effect) {
  // (an item of the view's says its node; a pass's effect is of the item whose layer the pass before draws)
  for (int depth = 0; effect && depth < 4; depth++) {
    QQuickItem *source = sourceOf(effect);
    auto *item = source ? qvariant_cast<QQuickItem *>(source->property("sourceItem")) : nullptr;
    if (!item) return 0;
    if (auto *before = of(item)) effect = before;
    else return item->property("eui").toULongLong();
  }
  return 0;
}

QSGNode *EuiEffectItem::updatePaintNode(QSGNode *old, UpdatePaintNodeData *) {
  QQuickItem *source = sourceOf(this);
  QSGTextureProvider *provider = source ? source->textureProvider() : nullptr;
  const uint64_t id = nodeOf(this);
  if (!provider || !id || !treatment) {
    delete old;
    return nullptr;
  }
  quickCounts.drawn++;
  auto *drawn = old ? static_cast<Drawn *>(old) : new Drawn;
  if (!drawn->blank) {
    QImage clear(1, 1, QImage::Format_ARGB32_Premultiplied);
    clear.fill(Qt::transparent);
    drawn->blank = window()->createTextureFromImage(clear);
  }
  // drawn again once the layer has a picture, where it was drawn before it had one (a frame taking the layer's picture
  // again as it is drawn again draws it already: a frame more for each would double a motion's frames)
  if (drawn->heard != provider) {
    QObject::connect(provider, &QSGTextureProvider::textureChanged, this, [this] {
      if (asked->waiting.exchange(false)) update();
    }, Qt::QueuedConnection);
    drawn->heard = provider;
  }
  drawn->asked = asked;
  drawn->source = source;
  // (the second pass's source item is the first pass's effect, whose source is the item's own layer)
  QQuickItem *first = pass == 2 ? qvariant_cast<QQuickItem *>(source->property("sourceItem")) : nullptr;
  QQuickItem *firstSource = of(first) ? sourceOf(first) : nullptr;
  drawn->inner = firstSource ? firstSource->textureProvider() : nullptr;
  if (!provider->texture()) asked->waiting = true;
  if (!drawn->texture()) drawn->setTexture(provider->texture() ? provider->texture() : drawn->blank, false);
  const Treatment t = treatment(id);
  // where its picture stands in the item, its own box and what spills past it (the effect stands on the item's box)
  drawn->setRect(t.rect.isEmpty() ? QRectF(0, 0, width(), height()) : t.rect);
  const bool blurs = t.blur > 0 && !t.texels.isEmpty() && !t.rect.isEmpty();
  if (pass == 1) {
    // treated (and blurred across, its pixels treated as it reads them); cut where it is not blurred down after
    drawn->setCut(t.own, blurs ? -1 : t.cut);
    drawn->setTreated(t.tint, t.darken, t.multiply, t.fadeAcross, t.fadeStart, t.fadeEnd);
    drawn->setBlur(blurs ? t.blur : 0, QVector2D(1.0f / t.texels.width(), 0),
                   QVector2D(float(t.rect.width() / t.texels.width()), 0), blurs);
  } else {
    // blurred down, then cut
    drawn->setCut(t.own, t.cut);
    drawn->setTreated(QColor(), 0, QColor(), 0, 0, 0);
    drawn->setBlur(blurs ? t.blur : 0, QVector2D(0, 1.0f / std::max(1, t.texels.height())),
                   QVector2D(0, float(t.rect.height() / std::max(1, t.texels.height()))), false);
  }
  drawn->setSnapped(false);   // (its picture made on the screen's pixels where it stands: QuickView::layer)
  return drawn;
}

}  // namespace eui
