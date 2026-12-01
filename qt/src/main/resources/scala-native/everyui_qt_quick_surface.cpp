// The quick renderer's window as a surface: everyui_qt_quick_surface.h.
#include "everyui_qt_quick_surface.h"

#include <QSGRendererInterface>

namespace eui {

void QuickSurface::resize(int width, int height) {
  quick->resize(width, height);
  quick->model->resize(width, height);
}

void QuickSurface::show(int shown) {
  if (shown == 0) {
    quick->hide();
    quick->model->hide();
  } else if (shown == 1) {
    quick->model->show();   // (never on the screen: WA_DontShowOnScreen)
    quick->show();
  } else if (shown == 2) {
    quick->model->show();
    quick->showNormal();
    quick->raise();
    quick->requestActivate();
  } else if (shown == 3) quick->close();
}

// the window drawn now, its items brought up to date first (a spec runs no loop that would polish them)
QImage QuickSurface::grab() {
  sync();
  return quick->grabWindow();
}

QString QuickSurface::describe() {
  QString api = "unknown";
  if (QSGRendererInterface *r = quick->rendererInterface()) {
    switch (r->graphicsApi()) {
      case QSGRendererInterface::OpenGL: api = "OpenGL"; break;
      case QSGRendererInterface::Vulkan: api = "Vulkan"; break;
      case QSGRendererInterface::Software: api = "software"; break;
      case QSGRendererInterface::Null: api = "null"; break;
      default: api = "RHI " + QString::number(int(r->graphicsApi())); break;
    }
  }
  return "Quick (" + api + ")";
}

}  // namespace eui
