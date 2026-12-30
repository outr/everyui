// A picture as the quick renderer draws it (DESIGN.md: "The Qt layer's two renderers"): a scene-graph node of one
// textured quad (everyui-qt-quick/picture.frag): a picture's pixels, words painted, a shadow, figures, or a layer's
// texture (what a box holds, drawn apart), tinted, darkened, multiplied, faded and cut to a rounded box in one pass.
#ifndef EVERYUI_QT_QUICK_PICTURE_H
#define EVERYUI_QT_QUICK_PICTURE_H

#include "everyui_qt.h"

#include <QSGGeometryNode>
#include <QSGMaterial>
#include <QSGTexture>
#include <QVector2D>

namespace eui {

class EuiPictureNode : public QSGGeometryNode {
public:
  EuiPictureNode();
  ~EuiPictureNode() override;
  // its texture: owned (a picture made for it), or another's (a layer's, brought up to date before it is drawn)
  void setTexture(QSGTexture *texture, bool owned);
  QSGTexture *texture() const { return material.texture; }
  // where it is drawn, in its item's coordinates
  void setRect(const QRectF &rect);
  // cut to `box` with its corners rounded by `radius` (below 0: not cut)
  void setCut(const QRectF &box, double radius);
  // tinted (SourceAtop), darkened, multiplied, and faded at its edges along `fadeAcross` (1 across, 2 down) as far as
  // `fadeStart` and `fadeEnd` from each end of the cut's box
  void setTreated(const QColor &tint, double darken, const QColor &multiply, int fadeAcross, double fadeStart, double fadeEnd);
  // each corner put on the screen's nearest whole pixel: a picture made on the screen's pixels
  void setSnapped(bool snapped);
  // its pixels smoothed as it is drawn larger than it is, or each a square
  void setSmooth(bool smooth);
  // drawn as an inversion of what is under it, its alpha how far (a widget's raster op, RasterOp_NotDestination: an
  // editor's caret, as QTextLayout::drawCursor paints it), rather than over it
  void setInverts(bool inverts);
  // blurred as raster blurs a node, `radius` pixels of its picture either side, three times over, along `texel` (a pixel
  // of its picture, in its coordinates; `reach` the same in the item's), its pixels treated first where `treats` (the
  // first of two passes, across then down: blur.frag); 0: not blurred
  void setBlur(int radius, const QVector2D &texel, const QVector2D &reach, bool treats);
  // what it holds now (whoever made it numbers its pictures), so the same picture is not made into a texture again
  quint64 key = 0;

  void preprocess() override;

  class Material : public QSGMaterial {
  public:
    QSGTexture *texture = nullptr;
    bool owned = false;
    QRectF box;
    double radius = -1, darken = 0, fadeStart = 0, fadeEnd = 0;
    int fadeAcross = 0;
    QColor tint, multiply;
    bool snapped = false;
    bool inverts = false;
    int blur = 0;
    QVector2D texel, reach;
    bool treats = false;
    QSGMaterialType *type() const override;
    QSGMaterialShader *createShader(QSGRendererInterface::RenderMode) const override;
    int compare(const QSGMaterial *other) const override;
  };

private:
  Material material;
  QSGGeometry geometry;
};

}  // namespace eui

#endif
