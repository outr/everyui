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
  explicit EuiQuickWindow(QWidget *model);
  QWidget *const model;
  // its frame's corner and content's size as it was last neither maximised nor full screen
  QRect normal;
  // the size the program last asked for, until the window has it (what it is restored to meanwhile is that)
  QSize asked;

protected:
  bool event(QEvent *e) override;
  void resizeEvent(QResizeEvent *e) override;
  void moveEvent(QMoveEvent *e) override;

public:
  // an event handed to its items as Qt Quick delivers it (an embed's guest's), past what this window does with it first
  bool deliver(QEvent *e) { return QQuickWindow::event(e); }

private:
  bool keeping = false;   // `normal` to be read
  bool wasAway = false;   // minimised, as last told
  void keepNormal();
};

}  // namespace eui

#endif
