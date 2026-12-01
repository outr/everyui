// A box as the quick renderer draws it (DESIGN.md: "The Qt layer's two renderers"): a scene-graph node of one quad and
// one SDF pass (everyui-qt-quick/box.frag), for a box's fill, rounded corners and border, or a focus ring.
#ifndef EVERYUI_QT_QUICK_BOX_H
#define EVERYUI_QT_QUICK_BOX_H

#include "everyui_qt.h"

#include <QQuickWindow>
#include <QSGGeometryNode>
#include <QSGMaterial>
#include <QSGTexture>

namespace eui {

class EuiBoxNode : public QSGGeometryNode {
public:
  EuiBoxNode();
  ~EuiBoxNode() override;
  // the box (in its item's coordinates) and its corners' radius; drawn `reach` past it all round (the smoothed edge, a
  // ring's stroke)
  void setBox(const QRectF &box, double radius, double reach);
  // filled with a colour, or with a paint (a gradient's ramp made on `window`) where it has one
  void setFill(const QColor &fill, const Paint &paint, QQuickWindow *window);
  // its border, `width` inside its edge, over the fill; or (`ring`) a stroke `width` wide on its edge alone
  void setStroke(double width, const QColor &colour, bool ring);

  // what the shader is given (box.frag's uniform block)
  class Material : public QSGMaterial {
  public:
    QRectF box;
    double radius = 0, width = 0;
    bool ring = false;
    QColor fill, stroke;
    int paintKind = 0;   // 0 none, 1 linear, 2 radial
    float paint[4] = {0, 0, 0, 0};
    QSGTexture *ramp = nullptr;   // the paint's colours along it, 256 across (owned)
    QSGMaterialType *type() const override;
    QSGMaterialShader *createShader(QSGRendererInterface::RenderMode) const override;
    int compare(const QSGMaterial *other) const override;
  };

private:
  Material material;
  QSGGeometry geometry;
  QVector<QPair<double, QColor>> rampStops;
  int rampKind = -1;
};

}  // namespace eui

#endif
