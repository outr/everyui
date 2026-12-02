#version 440
// A layer blurred as raster blurs a node (everyui_qt.cpp: `treated`, `blurImage`), one direction a pass: raster's box
// blur of `blur` pixels either side three times over, each time reading the picture's edge pixel past its edge. Near
// an edge that is not one kernel (a kernel clamped once reads the edge less than three passes clamped each time do),
// so the weight each pixel along the line gets is counted exactly: how many of the three passes' steps (a, b, c, each
// -blur to blur) lead from this pixel to it, clamping at each pass, from where the first two passes' steps can lead
// (`landed`). Along `texel` (a pixel of the layer's picture), the picture `count` pixels long that way. The first pass
// (`treats` 1) tints, darkens, multiplies and fades each pixel it reads first, as raster treats a node before it blurs
// it (`reach`: a pixel in the item's coordinates); the second (`radius` 0 or more) cuts what it draws to `box` with its
// corners rounded by `radius`, as raster's effect cuts it. Premultiplied throughout.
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
  vec2 texel;
  vec2 reach;
  float blur;
  float treats;
};
layout(binding = 1) uniform sampler2D source;

float rounded(vec2 p, vec2 hs, float r) {
  vec2 q = abs(p) - hs + vec2(r);
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

// a pixel treated as raster's `treated` treats it, at `local` in the item
vec4 treat(vec4 c, vec2 local) {
  if (tint.a > 0.0) c.rgb = tint.rgb * c.a + c.rgb * (1.0 - tint.a);
  if (darken > 0.0) c.rgb = c.rgb * (1.0 - darken);
  if (multiply.a > 0.0) c = multiply * c + multiply * (1.0 - c.a) + c * (1.0 - multiply.a);
  if (fadeAcross > 0.5) {
    float along = fadeAcross < 1.5 ? local.x - box.x : local.y - box.y;
    float extent = max(fadeAcross < 1.5 ? box.z : box.w, 1.0);
    float k = 1.0;
    if (fade.x > 0.0) k = min(k, clamp(along / fade.x, 0.0, 1.0));
    if (fade.y > 0.0) k = min(k, clamp((extent - along) / fade.y, 0.0, 1.0));
    c *= k;
  }
  return c;
}

// The line's pixels 0 to n - 1, the steps -r to r. Where the first pass's step `a` leads from pixel i (clamped): m0
// of them to 0, m1 to n - 1, one to each of lo to hi between. Where the second's then leads (`landed`, how many ways
// to pixel y), and how many of the third's lead from y to 0 (r - y + 1) or to n - 1 (y + r - n + 2).
float n, r, m0, m1, lo, hi;

float overlap(float a0, float a1, float b0, float b1) { return max(0.0, min(a1, b1) - max(a0, b0) + 1.0); }

// the steps b from each of lo..hi that end at or before 0, and at or past n - 1 (series of r - x + 1, x + r - n + 2)
float toFirst() {
  float u = min(hi, r);
  if (u < lo) return 0.0;
  float k = u - lo + 1.0;
  return k * (r + 1.0) - (lo + u) * k / 2.0;
}
float toLast() {
  float v = max(lo, n - 1.0 - r);
  if (hi < v) return 0.0;
  float k = hi - v + 1.0;
  return k * (r - n + 2.0) + (v + hi) * k / 2.0;
}

float landed(float y) {
  if (y <= 0.0) return m0 * (r + 1.0) + m1 * max(0.0, r - n + 2.0) + toFirst();
  if (y >= n - 1.0) return m0 * max(0.0, r - n + 2.0) + m1 * (r + 1.0) + toLast();
  return (y <= r ? m0 : 0.0) + (y >= n - 1.0 - r ? m1 : 0.0) + overlap(lo, hi, y - r, y + r);
}

vec4 at(float j, vec2 dir, float t) {
  vec2 uv = vTex * (vec2(1.0) - dir) + dir * ((j + 0.5) / n);
  vec4 p = textureLod(source, uv, 0.0);
  if (treats > 0.5) p = treat(p, vLocal + reach * (j - t));
  return p;
}

// pixel i of the line blurred, the fragment at `t` along it
vec4 blurred(float i, vec2 dir, float t) {
  m0 = max(0.0, r - i + 1.0);
  m1 = max(0.0, i + r - n + 2.0);
  lo = max(1.0, i - r);
  hi = min(n - 2.0, i + r);
  vec4 c = vec4(0.0);
  // the ends, which the third pass's steps past them reach too
  float first = 0.0, last = 0.0;
  for (float y = 0.0; y <= min(2.0 * r + 1.0, n - 1.0); y += 1.0) first += landed(y) * max(0.0, r - y + 1.0);
  for (float y = max(0.0, n - 2.0 - 2.0 * r); y <= n - 1.0; y += 1.0) last += landed(y) * max(0.0, y + r - n + 2.0);
  // and each pixel between, from the ways to those within r of it (a window moved along, a pixel at a time)
  float from = max(1.0, i - 3.0 * r), to = min(n - 2.0, i + 3.0 * r);
  float window = 0.0;
  for (float y = from - r; y <= from + r; y += 1.0) if (y >= 0.0 && y <= n - 1.0) window += landed(y);
  for (float j = from; j <= to; j += 1.0) {
    if (window > 0.0) c += at(j, dir, t) * window;
    float out_ = j - r, in_ = j + r + 1.0;
    if (out_ >= 0.0 && out_ <= n - 1.0) window -= landed(out_);
    if (in_ >= 0.0 && in_ <= n - 1.0) window += landed(in_);
  }
  if (first > 0.0) c += at(0.0, dir, t) * first;
  if (last > 0.0 && n > 1.0) c += at(n - 1.0, dir, t) * last;
  float s = 2.0 * r + 1.0;
  return c / (s * s * s);
}

void main() {
  vec2 dir = texel.x > 0.0 ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
  n = floor(1.0 / max(texel.x, texel.y) + 0.5);
  r = floor(blur + 0.5);
  vec4 c;
  if (n < 2.0) c = at(0.0, dir, 0.0);
  else {
    // the fragment between two of the picture's pixels where the effect is turned or scaled: both, mixed
    float t = dot(vTex, dir) * n - 0.5;
    float i = clamp(floor(t), 0.0, n - 1.0);
    float f = clamp(t - floor(t), 0.0, 1.0);
    if (t < 0.0) f = 0.0;
    c = blurred(i, dir, t);
    if (f > 1e-3 && i + 1.0 <= n - 1.0) c = mix(c, blurred(i + 1.0, dir, t), f);
  }
  if (radius >= 0.0) {
    vec2 hs = box.zw * 0.5;
    float d = rounded(vLocal - box.xy - hs, hs, min(radius, min(hs.x, hs.y)));
    float px = max(length(vec2(dFdx(d), dFdy(d))), 1e-4);
    c *= clamp(0.5 - d / px, 0.0, 1.0);
  }
  fragColor = c * qt_Opacity;
}
