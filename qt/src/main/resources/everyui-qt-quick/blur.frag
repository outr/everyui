#version 440
// A layer blurred as raster blurs a node (everyui_qt.cpp: `treated`, `blurImage`), one direction a pass: raster's box
// blur of `blur` pixels either side three times over, each time reading the picture's edge pixel past its edge and
// each time rounding its pixels down to whole levels (its integer division), so every pass of the three is made here
// as raster makes it, in whole levels, rounded down (one kernel of the three's weights, as this drew before, came out a
// few levels brighter, by what raster's three roundings take away). Along `texel` (a pixel of the layer's picture), the
// picture `count` pixels long that way. The first pass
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

// The line's pixels 0 to n - 1, the steps -r to r, `s` the steps a pass takes (2r + 1)
float n, r, s;

// pixel j of the line, treated where the pass treats
vec4 at(float j, vec2 dir, float t) {
  vec2 uv = vTex * (vec2(1.0) - dir) + dir * ((j + 0.5) / n);
  vec4 p = textureLod(source, uv, 0.0);
  if (treats > 0.5) p = treat(p, vLocal + reach * (j - t));
  return p;
}

// pixel k of the line, the picture's own clamped at its ends, treated and in whole levels as raster's image holds it
vec4 level(float k, vec2 dir, float t) { return floor(at(clamp(k, 0.0, n - 1.0), dir, t) * 255.0 + 0.5); }

// a pass's pixel: the sum of its 2r + 1 steps divided by them, rounded down as raster's integer division rounds it
vec4 down(vec4 sum) { return floor((sum + 0.5) / s); }

// the first pass along the line at pixel clamp(m) (`m` moved a pixel at a time), as a sliding sum of the picture's
// pixels: moved on only where its clamped pixel moves, the one leaving taken from the sum and the one coming added
struct First { float m; vec4 sum; };

First firstAt(float m, vec2 dir, float t) {
  First f;
  f.m = m;
  f.sum = vec4(0.0);
  float c = clamp(m, 0.0, n - 1.0);
  for (float k = c - r; k <= c + r; k += 1.0) f.sum += level(k, dir, t);
  return f;
}

void onward(inout First f, vec2 dir, float t) {
  float c = clamp(f.m, 0.0, n - 1.0);
  f.m += 1.0;
  if (clamp(f.m, 0.0, n - 1.0) != c) f.sum += level(c + r + 1.0, dir, t) - level(c - r, dir, t);
}

// pixel i of the line blurred as raster blurs it, three passes each rounded down, the fragment at `t` along it: the
// third pass's sum of the second's 2r + 1 pixels about i, each the second's sum of the first's, kept as a sliding sum
// moved a pixel at a time with the first's pixel leaving it and the one coming (two of `First`)
vec4 blurred(float i, vec2 dir, float t) {
  float j0 = clamp(i - r, 0.0, n - 1.0);
  // the second pass's sum at clamp(i - r), and `coming` the first's pixel after its last
  First coming = firstAt(j0 - r, dir, t);
  vec4 second = vec4(0.0);
  for (float q = j0 - r; q <= j0 + r; q += 1.0) {
    second += down(coming.sum);
    onward(coming, dir, t);
  }
  First leaving = firstAt(j0 - r, dir, t);
  vec4 third = vec4(0.0);
  for (float j = i - r; j <= i + r; j += 1.0) {
    third += down(second);
    if (clamp(j + 1.0, 0.0, n - 1.0) != clamp(j, 0.0, n - 1.0)) {
      second += down(coming.sum) - down(leaving.sum);
      onward(coming, dir, t);
      onward(leaving, dir, t);
    }
  }
  return down(third) / 255.0;
}

void main() {
  vec2 dir = texel.x > 0.0 ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
  n = floor(1.0 / max(texel.x, texel.y) + 0.5);
  r = floor(blur + 0.5);
  s = 2.0 * r + 1.0;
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
