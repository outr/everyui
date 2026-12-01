// The quick renderer's window: everyui_qt_quick_window.h.
#include "everyui_qt_quick_window.h"

#include <QApplication>
#include <QCloseEvent>
#include <QResizeEvent>

namespace eui {

bool EuiQuickWindow::event(QEvent *e) {
  switch (e->type()) {
    case QEvent::UpdateRequest:
      frameDueNow();   // the program's frame first, then the scene graph's, which draws what it changed
      break;
    case QEvent::Close:   // asked first: the program may hold it (Platform.leaveGuard); then closing for good
      if (!closingNow()) {
        e->ignore();
        return true;
      }
      model->hide();
      if (!keepsRunningNow()) QApplication::quit();   // with a tray icon shown, the app goes on
      break;
    case QEvent::FocusIn:
    case QEvent::FocusOut:
      emitEvent(0, EUI_WINDOW_FOCUS, e->type() == QEvent::FocusIn ? 1 : 0, 0);
      break;
    case QEvent::WindowStateChange:
      emitEvent(0, EUI_PRESENCE, (windowStates() & Qt::WindowMinimized) ? 0 : 1, 0);
      motionsNow();
      break;
    case QEvent::Expose:
    case QEvent::Show:
    case QEvent::Hide:
      motionsNow();   // shown, covered or minimised: its motions run or rest
      break;
    default:
      break;
  }
  return QQuickWindow::event(e);
}

// raster's tree sized with it: its root's widget, and the program told (EuiWindow's own resize does both)
void EuiQuickWindow::resizeEvent(QResizeEvent *e) {
  QQuickWindow::resizeEvent(e);
  if (model->size() != e->size()) model->resize(e->size());
  if (view) view->touched(0);
}

}  // namespace eui
