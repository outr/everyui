// A picture as the quick renderer draws it: everyui_qt_quick_picture.h.
#include "everyui_qt_quick_picture.h"
#include "everyui_qt_view.h"

#include <QSGDynamicTexture>
#include <QSGMaterialShader>
#include <cstring>

namespace eui {

namespace {

void premultiplied(const QColor &c, float *out) {
  const float a = c.isValid() ? float(c.alphaF()) : 0.0f;
  out[0] = c.isValid() ? float(c.redF()) * a : 0.0f;
  out[1] = c.isValid() ? float(c.greenF()) * a : 0.0f;
  out[2] = c.isValid() ? float(c.blueF()) * a : 0.0f;
  out[3] = a;
}

class PictureShader : public QSGMaterialShader {
public:
  explicit PictureShader(bool inverts) : inverts(inverts) {
    if (inverts) setFlag(UpdatesGraphicsPipelineState);
    setShaderFileName(VertexStage, QStringLiteral(":/everyui/quick/picture.vert.qsb"));
    setShaderFileName(FragmentStage, QStringLiteral(":/everyui/quick/picture.frag.qsb"));
  }
  // picture.frag's block: the matrix, opacity, radius, darken, fadeAcross, the box, tint, multiply, the fade's ends,
  // the viewport and whether it is snapped
  bool updateUniformData(RenderState &state, QSGMaterial *now, QSGMaterial *) override {
    auto *m = static_cast<EuiPictureNode::Material *>(now);
    char *b = state.uniformData()->data();
    const QMatrix4x4 matrix = state.combinedMatrix();
    std::memcpy(b, matrix.constData(), 64);
    const float numbers[] = {float(state.opacity()), float(m->radius), float(m->darken), float(m->fadeAcross),
                             float(m->box.x()), float(m->box.y()), float(m->box.width()), float(m->box.height())};
    std::memcpy(b + 64, numbers, sizeof numbers);
    float colours[8];
    premultiplied(m->tint, colours);
    premultiplied(m->multiply, colours + 4);
    std::memcpy(b + 96, colours, sizeof colours);
    const QRect viewport = state.viewportRect();
    const float rest[] = {float(m->fadeStart), float(m->fadeEnd), float(viewport.width()), float(viewport.height()),
                          m->snapped ? 1.0f : 0.0f, 0, 0, 0};
    std::memcpy(b + 128, rest, sizeof rest);
    return true;
  }
  // an inversion: the colour under it turned to its opposite as far as the picture's alpha, as the raster engine's
  // RasterOp_NotDestination does (premultiplied white at coverage c: c·(1 − under) + under·(1 − c)), its alpha kept
  bool updateGraphicsPipelineState(RenderState &, GraphicsPipelineState *ps, QSGMaterial *, QSGMaterial *) override {
    if (!inverts) return false;
    ps->blendEnable = true;
    ps->srcColor = GraphicsPipelineState::OneMinusDstColor;
    ps->dstColor = GraphicsPipelineState::OneMinusSrcAlpha;
#if QT_VERSION >= QT_VERSION_CHECK(6, 5, 0)
    ps->separateBlendFactors = true;
    ps->srcAlpha = GraphicsPipelineState::Zero;
    ps->dstAlpha = GraphicsPipelineState::One;
#endif
    return true;
  }
  void updateSampledImage(RenderState &state, int binding, QSGTexture **texture, QSGMaterial *now, QSGMaterial *) override {
    auto *m = static_cast<EuiPictureNode::Material *>(now);
    if (binding != 1 || !m->texture) return;
    m->texture->commitTextureOperations(state.rhi(), state.resourceUpdateBatch());
    *texture = m->texture;
  }

private:
  const bool inverts;
};

// a layer blurred (blur.frag): the same block as picture.frag's to its colours, then the fade's ends, a pixel of the
// picture, the same in the item, the blur's pixels and whether it treats what it reads
class BlurShader : public QSGMaterialShader {
public:
  BlurShader() {
    setShaderFileName(VertexStage, QStringLiteral(":/everyui/quick/blur.vert.qsb"));
    setShaderFileName(FragmentStage, QStringLiteral(":/everyui/quick/blur.frag.qsb"));
  }
  bool updateUniformData(RenderState &state, QSGMaterial *now, QSGMaterial *) override {
    auto *m = static_cast<EuiPictureNode::Material *>(now);
    char *b = state.uniformData()->data();
    const QMatrix4x4 matrix = state.combinedMatrix();
    std::memcpy(b, matrix.constData(), 64);
    const float numbers[] = {float(state.opacity()), float(m->radius), float(m->darken), float(m->fadeAcross),
                             float(m->box.x()), float(m->box.y()), float(m->box.width()), float(m->box.height())};
    std::memcpy(b + 64, numbers, sizeof numbers);
    float colours[8];
    premultiplied(m->tint, colours);
    premultiplied(m->multiply, colours + 4);
    std::memcpy(b + 96, colours, sizeof colours);
    const float rest[] = {float(m->fadeStart), float(m->fadeEnd), m->texel.x(), m->texel.y(),
                          m->reach.x(), m->reach.y(), float(m->blur), m->treats ? 1.0f : 0.0f};
    std::memcpy(b + 128, rest, sizeof rest);
    return true;
  }
  void updateSampledImage(RenderState &state, int binding, QSGTexture **texture, QSGMaterial *now, QSGMaterial *) override {
    auto *m = static_cast<EuiPictureNode::Material *>(now);
    if (binding != 1 || !m->texture) return;
    m->texture->commitTextureOperations(state.rhi(), state.resourceUpdateBatch());
    *texture = m->texture;
  }
};

}  // namespace

QSGMaterialType *EuiPictureNode::Material::type() const {
  static QSGMaterialType kind, inversion, blurring;   // (a pipeline of its own: its blending; a shader of its own)
  return blur > 0 ? &blurring : inverts ? &inversion : &kind;
}

QSGMaterialShader *EuiPictureNode::Material::createShader(QSGRendererInterface::RenderMode) const {
  if (blur > 0) return new BlurShader;
  return new PictureShader(inverts);
}

int EuiPictureNode::Material::compare(const QSGMaterial *other) const { return this == other ? 0 : this < other ? -1 : 1; }

EuiPictureNode::EuiPictureNode() : geometry(QSGGeometry::defaultAttributes_TexturedPoint2D(), 4) {
  geometry.setDrawingMode(QSGGeometry::DrawTriangleStrip);
  material.setFlag(QSGMaterial::Blending | QSGMaterial::RequiresFullMatrix);
  setGeometry(&geometry);
  setMaterial(&material);
}

// what an owned texture holds, counted while it is held (QuickCounts)
namespace {
int64_t bytesOf(const QSGTexture *t) { return t ? int64_t(t->textureSize().width()) * t->textureSize().height() * 4 : 0; }
void held(const QSGTexture *t, int sign) {
  if (!t) return;
  quickCounts.heldTextures += sign;
  quickCounts.heldTextureBytes += sign * bytesOf(t);
}
}  // namespace

EuiPictureNode::~EuiPictureNode() {
  if (material.owned) {
    held(material.texture, -1);
    delete material.texture;
  }
}

void EuiPictureNode::setTexture(QSGTexture *texture, bool owned) {
  if (material.texture == texture) return;
  if (material.owned) {
    held(material.texture, -1);
    delete material.texture;
  }
  material.texture = texture;
  material.owned = owned;
  if (owned) held(texture, 1);
  // a layer's texture is drawn anew before it is used (preprocess)
  setFlag(UsePreprocess, !owned);
  markDirty(DirtyMaterial);
}

void EuiPictureNode::setRect(const QRectF &rect) {
  QSGGeometry::updateTexturedRectGeometry(&geometry, rect, QRectF(0, 0, 1, 1));
  markDirty(DirtyGeometry);
}

void EuiPictureNode::setCut(const QRectF &box, double radius) {
  material.box = box;
  material.radius = radius;
  markDirty(DirtyMaterial);
}

void EuiPictureNode::setTreated(const QColor &tint, double darken, const QColor &multiply, int fadeAcross,
                                double fadeStart, double fadeEnd) {
  material.tint = tint;
  material.darken = std::clamp(darken, 0.0, 1.0);
  material.multiply = multiply;
  material.fadeAcross = fadeAcross;
  material.fadeStart = fadeStart;
  material.fadeEnd = fadeEnd;
  markDirty(DirtyMaterial);
}

void EuiPictureNode::setSnapped(bool snapped) {
  material.snapped = snapped;
  markDirty(DirtyMaterial);
}

void EuiPictureNode::setSmooth(bool smooth) {
  const auto filtering = smooth ? QSGTexture::Linear : QSGTexture::Nearest;
  if (!material.texture || material.texture->filtering() == filtering) return;
  material.texture->setFiltering(filtering);
  markDirty(DirtyMaterial);
}

void EuiPictureNode::setInverts(bool inverts) {
  if (material.inverts == inverts) return;
  material.inverts = inverts;
  markDirty(DirtyMaterial);
}

void EuiPictureNode::setBlur(int radius, const QVector2D &texel, const QVector2D &reach, bool treats) {
  if (material.blur == radius && material.texel == texel && material.reach == reach && material.treats == treats) return;
  material.blur = std::max(0, radius);
  material.texel = texel;
  material.reach = reach;
  material.treats = treats;
  markDirty(DirtyMaterial);
}

void EuiPictureNode::preprocess() {
  // (a layer's texture drawn again where what it holds changed: counted for the audit)
  if (auto *t = qobject_cast<QSGDynamicTexture *>(material.texture); t && t->updateTexture()) {
    quickCounts.layers++;
    quickCounts.layerPixels += uint64_t(t->textureSize().width()) * t->textureSize().height();
  }
}

}  // namespace eui
