#version 440
// A box's quad (EuiBoxMaterial): its corners in the item's own coordinates, which the fragment shader measures the
// rounded box against.
layout(location = 0) in vec4 qt_Vertex;
layout(location = 0) out vec2 vLocal;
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
void main() {
  vLocal = qt_Vertex.xy;
  gl_Position = qt_Matrix * qt_Vertex;
}
