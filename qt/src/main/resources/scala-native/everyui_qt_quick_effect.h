// What raster draws through an EuiEffect, the quick renderer draws through the item's layer (DESIGN.md: "The Qt layer's
// two renderers"): the item drawn apart into a texture by its QQuickItemLayer (reached by its properties: public, with no
// private header), and that texture drawn by an effect item of the layer's own, this, which a C++ component makes in
// place of a QML one (no QML engine is made): seen through as a whole, cut to its rounded corners, tinted, darkened,
// multiplied and faded as raster treats it.
#ifndef EVERYUI_QT_QUICK_EFFECT_H
#define EVERYUI_QT_QUICK_EFFECT_H

#include "everyui_qt.h"

#include <QQmlComponent>
#include <QQuickItem>
#include <functional>

namespace eui {

class EuiEffectItem : public QQuickItem {
public:
  // how the layer of the item for `node` is drawn, as the view has it now (QuickView::treatment)
  struct Treatment {
    QRectF own;            // its own box, in the layer's coordinates
    double cut = -1;       // cut to it, its corners rounded by this (below 0: not cut)
    QColor tint, multiply;
    double darken = 0, fadeStart = 0, fadeEnd = 0;
    int fadeAcross = 0;
  };
  // what the view says of a node's layer, asked on the render thread while the GUI thread waits
  static std::function<Treatment(uint64_t node)> treatment;

  EuiEffectItem();

protected:
  QSGNode *updatePaintNode(QSGNode *old, UpdatePaintNodeData *) override;
};

// the component a layer makes its effect from: an EuiEffectItem, made in C++
class EuiEffectComponent : public QQmlComponent {
public:
  EuiEffectComponent() : QQmlComponent(static_cast<QQmlEngine *>(nullptr)) {}
  QObject *beginCreate(QQmlContext *) override { return new EuiEffectItem; }
  void completeCreate() override {}
};

}  // namespace eui

#endif
