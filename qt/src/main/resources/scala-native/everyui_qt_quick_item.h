// A node as the quick renderer draws it (DESIGN.md: "The Qt layer's two renderers"): a QQuickItem placed, shown, turned
// and seen through as the node is, and what it draws itself, its `Look`, made on the GUI thread as the view syncs it
// (QuickView) and read by `updatePaintNode` on the render thread while the GUI thread waits.
#ifndef EVERYUI_QT_QUICK_ITEM_H
#define EVERYUI_QT_QUICK_ITEM_H

#include "everyui_qt.h"
#include "everyui_qt_quick_transform.h"

#include <QImage>
#include <QQuickItem>
#include <vector>

namespace eui {

class EuiItem : public QQuickItem {
public:
  // a picture made for the item (words painted, a picture scaled, figures, a shadow), numbered as it is made, so the
  // render thread makes a texture of each once
  struct Picture {
    QImage image;
    QRectF at;   // in the item's coordinates
    quint64 key = 0;
    bool sent = false;   // its pixels let go, in its texture alone (EuiItem::updatePaintNode)
  };
  // a focus ring round a child: a stroke on its rounded box, outside it, drawn after the first `shadowsBefore` shadows
  // (those of the children before it, and its own)
  struct Ring {
    QRectF box;
    double radius = 0, width = 0;
    QColor colour;
    size_t shadowsBefore = 0;
  };
  // what it draws itself, under its children: its children's shadows and focus rings, its fill, corners and border, its
  // figures, its picture (words, a picture, a widget's paint), treated as raster treats a node
  struct Look {
    std::vector<Picture> shadows;
    std::vector<Ring> rings;
    bool box = false;
    QRectF own;
    QColor fill, border;
    Paint paint;
    double radius = 0, borderWidth = 0;
    Picture figures;
    Picture content;
    Picture inverted;         // what of its content inverts what is under it (an editor's caret: RasterOp_NotDestination)
    bool snapped = false;     // the content made on the screen's pixels: words, a widget's paint
    bool smooth = true;       // its picture smoothed as it is drawn larger than it is (EUI_IMAGE_SMOOTH)
    double cut = -1;          // the content cut to its own box, its corners rounded by this (below 0: not cut)
    QColor tint, multiply;
    double darken = 0, fadeStart = 0, fadeEnd = 0;
    int fadeAcross = 0;
  };

  explicit EuiItem(uint64_t id);
  const uint64_t id;
  Look look;
  EuiTransform *turn;
  // what of a picture the item holds was made from (its signature), so it is made again only when that changes
  QString contentMadeFrom, shadowMadeFrom;
  Picture made;     // its picture scaled to its box (a picture node's), made from contentMadeFrom
  Picture shadow;   // its own box's shadow, which its parent draws (made from shadowMadeFrom)
  bool decorated = false;   // drew a shadow or a focus ring the last time, which its parent draws
  bool layered = false;     // drawn through its layer (QQuickItemLayer) and an effect of its own
  QRectF layerRect;         // what of it the layer draws, in its coordinates
  QSize layerTexels;        // and its picture's pixels
  int64_t layerBytes = 0;   // what its layer's textures hold (QuickCounts)
  size_t treatedAs = 0;     // how its layer's effects draw it, as they last drew it (a hash of its treatment)
  double layerCut = -1;     // the layer cut to its own box, its corners rounded by this (below 0: not cut)
  bool layerTreats = false; // the layer tinted, darkened, multiplied or faded as the node asks
  bool remake = false;      // a picture it let go of to be made again: its texture went with its node
  // (on the render thread, the GUI thread waiting) its pictures made again as the view next syncs it
  void remade();

protected:
  QSGNode *updatePaintNode(QSGNode *old, UpdatePaintNodeData *) override;
};

}  // namespace eui

#endif
