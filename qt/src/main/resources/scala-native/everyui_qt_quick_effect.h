// What raster draws through an EuiEffect, the quick renderer draws through the item's layer (DESIGN.md: "The Qt layer's
// two renderers"): the item drawn apart into a texture by its QQuickItemLayer (reached by its properties: public, with no
// private header), and that texture drawn by an effect item of the layer's own, this, which a C++ component makes in
// place of a QML one (no QML engine is made): seen through as a whole, cut to its rounded corners, tinted, darkened,
// multiplied, faded and blurred as raster treats it. A blur is two passes: the effect blurs across into a layer of its
// own (the view enables it), whose effect, another of these (`pass` 2), blurs that down onto the window.
#ifndef EVERYUI_QT_QUICK_EFFECT_H
#define EVERYUI_QT_QUICK_EFFECT_H

#include "everyui_qt.h"

#include <QQmlComponent>
#include <QQuickItem>
#include <atomic>
#include <functional>
#include <memory>

namespace eui {

class EuiEffectItem : public QQuickItem {
public:
  // how the layer of the item for `node` is drawn, as the view has it now (QuickView::treatment)
  struct Treatment {
    QRectF rect;           // where the layer's picture is drawn, in the item's coordinates (its own box, and what spills)
    QSize texels;          // the picture's pixels
    QRectF own;            // its own box, in the item's coordinates
    double cut = -1;       // cut to it, its corners rounded by this (below 0: not cut)
    QColor tint, multiply;
    double darken = 0, fadeStart = 0, fadeEnd = 0;
    int fadeAcross = 0;
    int blur = 0;          // blurred this many of the picture's pixels either side, three times over (0: not)
  };
  // what the view says of a node's layer, asked on the render thread while the GUI thread waits
  static std::function<Treatment(uint64_t node)> treatment;

  explicit EuiEffectItem(int pass = 1);
  // the first pass draws the item's layer (treated, cut, and blurred across where it is blurred); the second, the first
  // pass's own layer blurred down
  const int pass;
  // the node whose layer an effect draws, through the passes before it: 0 for none
  static uint64_t nodeOf(const QQuickItem *effect);
  // the item as one of these, or null
  static EuiEffectItem *of(QQuickItem *item);
  // what the item and its node say to each other across the two threads. Held by both: an item is let go on the GUI
  // thread while the render thread may still be drawing its node, which goes only at the next sync, so a node writing
  // into its item wrote into whatever had the item's memory by then (a widget's pointer, and the app ended)
  struct Asked {
    // drawn with no picture of its layer's yet, to be drawn again once the layer has one (set on the render thread)
    std::atomic<bool> waiting{false};
    // its layer's picture rendered anew from what the layer holds before it is next drawn, whether or not anything in it
    // changed (`renew`, on the GUI thread; taken on the render thread as the effect is drawn)
    std::atomic<bool> fresh{false};
  };
  const std::shared_ptr<Asked> asked = std::make_shared<Asked>();
  // its layer drawn again from its item in the next frame, every pixel of its texture its own: asked as the item is
  // restacked, shown, or a web guest comes into the window, so a texture holds nothing of another's (DESIGN.md: "Groups,
  // clips and effects")
  void renew() {
    asked->fresh = true;
    update();
  }

protected:
  QSGNode *updatePaintNode(QSGNode *old, UpdatePaintNodeData *) override;
};

// the component a layer makes its effect from: an EuiEffectItem of a pass, made in C++
class EuiEffectComponent : public QQmlComponent {
public:
  explicit EuiEffectComponent(int pass = 1) : QQmlComponent(static_cast<QQmlEngine *>(nullptr)), pass(pass) {}
  QObject *beginCreate(QQmlContext *) override { return new EuiEffectItem(pass); }
  void completeCreate() override {}

private:
  const int pass;
};

}  // namespace eui

#endif
