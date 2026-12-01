// A node's turn and scale as the quick renderer applies them (DESIGN.md: "The Qt layer's two renderers"): about its own
// box's middle, as the web, JavaFX and raster's EuiEffect turn it; scaled across and down apart (a QQuickItem's own
// scale is one number).
#ifndef EVERYUI_QT_QUICK_TRANSFORM_H
#define EVERYUI_QT_QUICK_TRANSFORM_H

#include <QMatrix4x4>
#include <QPointF>
#include <QQuickItem>

namespace eui {

class EuiTransform : public QQuickTransform {
public:
  explicit EuiTransform(QObject *parent) : QQuickTransform(parent) {}
  // turned `radians` and scaled by `k` about `middle` (its item's coordinates)
  void set(const QPointF &middle, double radians, const QPointF &k) {
    if (middle == centre && radians == turn && k == scale) return;
    centre = middle;
    turn = radians;
    scale = k;
    update();
  }
  bool identity() const { return turn == 0 && scale == QPointF(1, 1); }
  void applyTo(QMatrix4x4 *matrix) const override {
    if (identity()) return;
    matrix->translate(float(centre.x()), float(centre.y()));
    matrix->rotate(float(turn * 180.0 / M_PI), 0, 0, 1);
    matrix->scale(float(scale.x()), float(scale.y()));
    matrix->translate(float(-centre.x()), float(-centre.y()));
  }

private:
  QPointF centre, scale{1, 1};
  double turn = 0;
};

}  // namespace eui

#endif
