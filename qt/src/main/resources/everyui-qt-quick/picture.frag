#version 440
// A picture as raster draws one (everyui_qt_quick_material.cpp: EuiPictureMaterial): a picture's pixels, a node's words
// painted, or a layer's (what a box holds, drawn apart): tinted (SourceAtop), darkened, multiplied (every channel
// scaled), faded at its edges along `fadeAcross` (1 across, 2 down) as far as `fade` from each end, cut to `box` with
// its corners rounded by `radius`, as raster's `treated` and EuiEffect's cut make it. Premultiplied throughout.
layout(location = 0) in vec2 vTex;
layout(location = 1) in vec2 vLocal;
layout(location = 0) out vec4 fragColor;
layout(std140, binding = 0) uniform buf {
  mat4 qt_Matrix;
  float qt_Opacity;
  float radius;
  float darken;
  float fadeAcross;
  vec4 box;
  vec4 tint;
  vec4 multiply;
  vec2 fade;
  vec2 viewport;
  float snap;
  float pad0;
  float pad1;
  float pad2;
};
layout(binding = 1) uniform sampler2D source;

float rounded(vec2 p, vec2 hs, float r) {
  vec2 q = abs(p) - hs + vec2(r);
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

void main() {
  vec4 c = texture(source, vTex);
  if (tint.a > 0.0) c.rgb = tint.rgb * c.a + c.rgb * (1.0 - tint.a);
  if (darken > 0.0) c.rgb = c.rgb * (1.0 - darken);
  if (multiply.a > 0.0) c = multiply * c + multiply * (1.0 - c.a) + c * (1.0 - multiply.a);
  if (fadeAcross > 0.5) {
    float along = fadeAcross < 1.5 ? vLocal.x - box.x : vLocal.y - box.y;
    float extent = max(fadeAcross < 1.5 ? box.z : box.w, 1.0);
    float k = 1.0;
    if (fade.x > 0.0) k = min(k, clamp(along / fade.x, 0.0, 1.0));
    if (fade.y > 0.0) k = min(k, clamp((extent - along) / fade.y, 0.0, 1.0));
    c *= k;
  }
  if (radius >= 0.0) {
    vec2 hs = box.zw * 0.5;
    float d = rounded(vLocal - box.xy - hs, hs, min(radius, min(hs.x, hs.y)));
    float px = max(length(vec2(dFdx(d), dFdy(d))), 1e-4);
    c *= clamp(0.5 - d / px, 0.0, 1.0);
  }
  fragColor = c * qt_Opacity;
}
