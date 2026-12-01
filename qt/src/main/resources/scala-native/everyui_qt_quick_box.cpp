// A box as the quick renderer draws it: everyui_qt_quick_box.h.
#include "everyui_qt_quick_box.h"
#include "everyui_qt_view.h"

#include <QLinearGradient>
#include <QPainter>
#include <QSGMaterialShader>
#include <cmath>
#include <cstring>

namespace eui {

namespace {

// a colour as the shaders take it: premultiplied, 0 to 1
void premultiplied(const QColor &c, float *out) {
  const float a = c.isValid() ? float(c.alphaF()) : 0.0f;
  out[0] = c.isValid() ? float(c.redF()) * a : 0.0f;
  out[1] = c.isValid() ? float(c.greenF()) * a : 0.0f;
  out[2] = c.isValid() ? float(c.blueF()) * a : 0.0f;
  out[3] = a;
}

class BoxShader : public QSGMaterialShader {
public:
  BoxShader() {
    setShaderFileName(VertexStage, QStringLiteral(":/everyui/quick/box.vert.qsb"));
    setShaderFileName(FragmentStage, QStringLiteral(":/everyui/quick/box.frag.qsb"));
  }
  // box.frag's block: the matrix, opacity, radius, border, ring, the box, the paint, its kind, the fill and the stroke
  bool updateUniformData(RenderState &state, QSGMaterial *now, QSGMaterial *) override {
    auto *m = static_cast<EuiBoxNode::Material *>(now);
    char *b = state.uniformData()->data();
    const QMatrix4x4 matrix = state.combinedMatrix();
    std::memcpy(b, matrix.constData(), 64);
    const float numbers[] = {float(state.opacity()), float(m->radius), float(m->width), m->ring ? 1.0f : 0.0f,
                             float(m->box.x()), float(m->box.y()), float(m->box.width()), float(m->box.height()),
                             m->paint[0], m->paint[1], m->paint[2], m->paint[3], float(m->paintKind), 0, 0, 0};
    std::memcpy(b + 64, numbers, sizeof numbers);
    float colours[8];
    premultiplied(m->fill, colours);
    premultiplied(m->stroke, colours + 4);
    std::memcpy(b + 128, colours, sizeof colours);
    return true;
  }
  void updateSampledImage(RenderState &state, int binding, QSGTexture **texture, QSGMaterial *now, QSGMaterial *) override {
    auto *m = static_cast<EuiBoxNode::Material *>(now);
    if (binding != 1 || !m->ramp) return;
    m->ramp->commitTextureOperations(state.rhi(), state.resourceUpdateBatch());
    *texture = m->ramp;
  }
};

}  // namespace

QSGMaterialType *EuiBoxNode::Material::type() const {
  static QSGMaterialType kind;
  return &kind;
}

QSGMaterialShader *EuiBoxNode::Material::createShader(QSGRendererInterface::RenderMode) const { return new BoxShader; }

// never one batch with another: each box is measured in its own item's coordinates
int EuiBoxNode::Material::compare(const QSGMaterial *other) const { return this == other ? 0 : this < other ? -1 : 1; }

EuiBoxNode::EuiBoxNode() : geometry(QSGGeometry::defaultAttributes_Point2D(), 4) {
  geometry.setDrawingMode(QSGGeometry::DrawTriangleStrip);
  // its own matrix whole, so its corners stay in its item's coordinates (the batch renderer merges none of it)
  material.setFlag(QSGMaterial::Blending | QSGMaterial::RequiresFullMatrix);
  setGeometry(&geometry);
  setMaterial(&material);
}

EuiBoxNode::~EuiBoxNode() { delete material.ramp; }

void EuiBoxNode::setBox(const QRectF &box, double radius, double reach) {
  material.box = box;
  material.radius = std::max(0.0, radius);
  const QRectF quad = box.adjusted(-reach, -reach, reach, reach);
  QSGGeometry::updateRectGeometry(&geometry, quad);
  markDirty(DirtyGeometry | DirtyMaterial);
}

void EuiBoxNode::setFill(const QColor &fill, const Paint &paint, QQuickWindow *window) {
  material.fill = fill;
  material.paintKind = paint.kind;
  const QRectF &r = material.box;
  const double zoom = zoomNow();
  if (paint.kind == 1) {   // by a CSS angle (0 up, 90 right) across the box, as brushOf lays it
    const double rad = paint.angle * M_PI / 180.0, dx = std::sin(rad) / 2, dy = -std::cos(rad) / 2;
    material.paint[0] = float(r.x() + (0.5 - dx) * r.width());
    material.paint[1] = float(r.y() + (0.5 - dy) * r.height());
    material.paint[2] = float(r.x() + (0.5 + dx) * r.width());
    material.paint[3] = float(r.y() + (0.5 + dy) * r.height());
  } else if (paint.kind == 2) {   // from a centre, out to its radius
    material.paint[0] = float(r.x() + paint.x * zoom);
    material.paint[1] = float(r.y() + paint.y * zoom);
    material.paint[2] = float(std::max(0.01, paint.radius * zoom));
    material.paint[3] = 0;
  }
  // the ramp: the paint's colours along it, made as Qt's gradients make their table (premultiplied, its stops' colours
  // between them); a sliver of the fill where there is no paint, for the sampler the shader always has
  QVector<QPair<double, QColor>> stops;
  for (const auto &[at, c] : paint.stops) stops.append({at, c});
  if (paint.kind == 0) stops = {{0.0, fill}};
  if (!material.ramp || stops != rampStops || rampKind != paint.kind) {
    QImage ramp(paint.kind ? 256 : 1, 1, QImage::Format_ARGB32_Premultiplied);
    ramp.fill(Qt::transparent);
    if (paint.kind) {
      QLinearGradient g(0, 0, 256, 0);
      for (const auto &[at, c] : stops) g.setColorAt(std::clamp(at, 0.0, 1.0), c);
      QPainter p(&ramp);
      p.fillRect(ramp.rect(), g);
    }
    delete material.ramp;
    material.ramp = window->createTextureFromImage(ramp);
    material.ramp->setFiltering(QSGTexture::Linear);
    rampStops = stops;
    rampKind = paint.kind;
  }
  markDirty(DirtyMaterial);
}

void EuiBoxNode::setStroke(double width, const QColor &colour, bool ring) {
  material.width = width;
  material.stroke = colour;
  material.ring = ring;
  markDirty(DirtyMaterial);
}

}  // namespace eui
