// The quick renderer's window (DESIGN.md: "The Qt layer's two renderers"): a QQuickWindow that hears what raster's
// EuiWindow hears (closing, its size, its focus, minimised, exposed) and runs the frame clock's tick at the head of each
// frame it draws, so the program's changes of the tick land in that frame; and raster's widget tree beside it, kept
// sized as it is (the model of input, editors and accessibility until D, E and F).
#ifndef EVERYUI_QT_QUICK_WINDOW_H
#define EVERYUI_QT_QUICK_WINDOW_H

#include "everyui_qt_view.h"

#include <QQuickWindow>
#include <QWidget>

namespace eui {

class EuiQuickWindow : public QQuickWindow {
public:
  explicit EuiQuickWindow(QWidget *model) : model(model) {}
  QWidget *const model;

protected:
  bool event(QEvent *e) override;
  void resizeEvent(QResizeEvent *e) override;
};

}  // namespace eui

#endif
