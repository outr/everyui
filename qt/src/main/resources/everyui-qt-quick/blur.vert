#version 440
// A blurred layer's quad (EuiPictureNode, blurring): its corners in the item's own coordinates and in the layer's
// picture. Its block is blur.frag's.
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
  vec2 texel;
  vec2 reach;
  float blur;
  float treats;
};
void main() {
  vTex = qt_TexCoord;
  vLocal = qt_Vertex.xy;
  gl_Position = qt_Matrix * qt_Vertex;
}
