#version 440
// A picture's quad (EuiPictureMaterial): its corners in the item's own coordinates and in the picture. A picture made
// on the screen's pixels (words, a widget's paint) is put on them (`snap` 1): each corner on the nearest whole pixel of
// the screen, so the picture's pixels are the screen's, however the boxes it is in have moved.
layout(location = 0) in vec4 qt_Vertex;
layout(location = 1) in vec2 qt_TexCoord;
layout(location = 0) out vec2 vTex;
layout(location = 1) out vec2 vLocal;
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
void main() {
  vTex = qt_TexCoord;
  vLocal = qt_Vertex.xy;
  vec4 at = qt_Matrix * qt_Vertex;
  // (only where it stands square to the screen: turned, its corners are where the turn puts them)
  if (snap > 0.5 && abs(qt_Matrix[0][1]) < 1e-6 && abs(qt_Matrix[1][0]) < 1e-6) {
    vec2 screen = (at.xy / at.w * 0.5 + 0.5) * viewport;
    at.xy = ((floor(screen + 0.5) / viewport) * 2.0 - 1.0) * at.w;
  }
  gl_Position = at;
}
