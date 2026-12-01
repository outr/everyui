#version 440
// A box as raster's EuiBox paints it (everyui_qt_quick_material.cpp: EuiBoxMaterial), by the signed distance to its
// rounded edge, anti-aliased by the distance's own slope on the screen at any scale or turn: its fill (a colour, or a
// gradient's ramp: linear from `paint.xy` to `paint.zw`, radial about `paint.xy` to `paint.z`), and its border over it,
// `border` wide inside its edge; or a focus ring (`ring` 1): a stroke `border` wide on its edge. Colours premultiplied.
layout(location = 0) in vec2 vLocal;
layout(location = 0) out vec4 fragColor;
layout(std140, binding = 0) uniform buf {
  mat4 qt_Matrix;
  float qt_Opacity;
  float radius;
  float border;
  float ring;
  vec4 box;
  vec4 paint;
  float paintKind;
  float pad0;
  float pad1;
  float pad2;
  vec4 fill;
  vec4 stroke;
};
layout(binding = 1) uniform sampler2D ramp;

// the distance from `p` to a box `hs` from its middle each way, its corners rounded by `r` (below 0 inside)
float rounded(vec2 p, vec2 hs, float r) {
  vec2 q = abs(p) - hs + vec2(r);
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

void main() {
  vec2 hs = box.zw * 0.5;
  vec2 p = vLocal - box.xy - hs;
  float r = min(radius, min(hs.x, hs.y));
  float d = rounded(p, hs, r);
  // a screen pixel in the item's units, along the distance's slope
  float px = max(length(vec2(dFdx(d), dFdy(d))), 1e-4);
  if (ring > 0.5) {
    float cover = clamp(0.5 - (abs(d) - border * 0.5) / px, 0.0, 1.0);
    fragColor = stroke * cover * qt_Opacity;
    return;
  }
  float outer = clamp(0.5 - d / px, 0.0, 1.0);
  vec4 colour = fill;
  if (paintKind > 0.5) {
    float t;
    if (paintKind < 1.5) {
      vec2 axis = paint.zw - paint.xy;
      t = dot(vLocal - paint.xy, axis) / max(dot(axis, axis), 1e-6);
    } else t = length(vLocal - paint.xy) / max(paint.z, 1e-4);
    colour = texture(ramp, vec2(clamp(t, 0.0, 1.0), 0.5));
  }
  vec4 result = colour * outer;
  if (border > 0.0) {
    float inner = clamp(0.5 - rounded(p, hs - vec2(border), max(r - border, 0.0)) / px, 0.0, 1.0);
    float band = outer * (1.0 - inner);
    result = stroke * band + result * (1.0 - stroke.a * band);
  }
  fragColor = result * qt_Opacity;
}
