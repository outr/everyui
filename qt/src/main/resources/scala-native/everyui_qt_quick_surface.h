// The quick renderer's window as the layer's window model has one (everyui_qt_view.h: Surface): its QQuickWindow, and
// raster's widget tree beside it, never on the screen (WA_DontShowOnScreen), shown and sized with it.
#ifndef EVERYUI_QT_QUICK_SURFACE_H
#define EVERYUI_QT_QUICK_SURFACE_H

#include "everyui_qt_quick_window.h"
#include "everyui_qt_view.h"

#include <functional>

namespace eui {

class QuickSurface : public Surface {
public:
  // `before` brings what the window draws up to date, before a picture is taken of it; `lost` has what the last picture
  // found no texture for made again, and says whether there was any
  QuickSurface(EuiQuickWindow *window, std::function<void()> before, std::function<bool()> lost)
      : quick(window), sync(std::move(before)), remake(std::move(lost)) {}
  EuiQuickWindow *const quick;
  QWindow *native() override { return quick; }
  void resize(int width, int height) override;
  void show(int shown) override;
  void move(int x, int y) override;
  QRect frame() override { return quick->frameGeometry(); }
  QSize size() override { return quick->size(); }
  QRect restored() override { return quick->normal; }
  bool visible() override { return quick->isVisible(); }
  bool active() override { return quick->isActive(); }
  void title(const QString &t) override { quick->setTitle(t); }
  void icon(const QIcon &i) override { quick->setIcon(i); }
  double ratio() override { return quick->devicePixelRatio(); }
  QScreen *screen() override { return quick->screen(); }
  void requestFrame() override { quick->requestUpdate(); }
  QImage grab() override;
  QImage shown() override { return grab(); }
  QString describe() override;

private:
  std::function<void()> sync;
  std::function<bool()> remake;
};

}  // namespace eui

#endif
