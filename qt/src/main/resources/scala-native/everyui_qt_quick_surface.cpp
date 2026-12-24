// The quick renderer's window as a surface: everyui_qt_quick_surface.h.
#include "everyui_qt_quick_surface.h"

#include <QSGRendererInterface>

namespace eui {

// (where it is neither maximised nor full screen, what it goes back to as well, at once: the system tells the size it
// takes later, maybe after the program has maximised it)
static bool normalNow(QWindow *w) { return !(w->windowStates() & (Qt::WindowMaximized | Qt::WindowFullScreen)); }

void QuickSurface::move(int x, int y) {
  quick->setFramePosition(QPoint(x, y));
  if (normalNow(quick)) quick->normal.moveTopLeft(QPoint(x, y));
}

void QuickSurface::resize(int width, int height) {
  if (normalNow(quick)) quick->normal.setSize(QSize(width, height));
  quick->asked = QSize(width, height);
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
  else if (shown == 4) {
    quick->model->show();
    quick->showMaximized();
  }
}

// the window drawn now, its items brought up to date first (a spec runs no loop that would polish them)
QImage QuickSurface::grab() {
  sync();
  const QImage taken = quick->grabWindow();
  // (a window not on the screen yet is drawn in a scene graph made for the picture and let go with it, and the items'
  // pictures, whose pixels are held only in its textures, go too: the next picture finds them gone, and is taken again
  // once they are made again, not a turn of the loop later)
  if (!remake()) return taken;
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
