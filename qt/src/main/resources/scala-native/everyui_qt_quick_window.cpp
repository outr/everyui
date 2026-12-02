// The quick renderer's window: everyui_qt_quick_window.h.
#include "everyui_qt_quick_window.h"

#include <QApplication>
#include <QCloseEvent>
#include <QResizeEvent>
#include <QTimer>

namespace eui {

EuiQuickWindow::EuiQuickWindow(QWidget *model) : model(model) {
  // minimised, maximised or restored, by the system or the program (which Qt tells by this alone, with no event): its
  // being away and its place may have changed (EUI_PRESENCE, EUI_PLACED)
  QObject::connect(this, &QWindow::windowStateChanged, this, [this](Qt::WindowState s) {
    if (property("euiPopup").isValid()) return;
    const uint64_t r = rootNow(this->model);
    const bool away = s == Qt::WindowMinimized;
    if (away != wasAway) {
      wasAway = away;
      emitEvent(r, EUI_PRESENCE, away ? 0 : 1, 0);
    }
    emitEvent(r, EUI_PLACED, 0, 0);
    motionsNow();
  });
}

// where it is while neither maximised nor full screen, what it is restored to: read once the system's events of the
// moment are handled, as a system that maximises a window may resize it before it says it is maximised
void EuiQuickWindow::keepNormal() {
  if (keeping) return;
  keeping = true;
  QTimer::singleShot(0, this, [this] {
    keeping = false;
    if (asked.isValid()) {   // (its own resize asked, and not yet had: kept as asked)
      if (size() != asked) return;
      asked = QSize();
    }
    if (!(windowStates() & (Qt::WindowMaximized | Qt::WindowFullScreen | Qt::WindowMinimized)))
      normal = QRect(frameGeometry().topLeft(), size());
  });
}

bool EuiQuickWindow::event(QEvent *e) {
  // a popup's (eui_popup): no window of the app's, told nothing of a window's; losing the focus is its node's
  // EUI_POPUP, as raster's popup is told
  if (const QVariant p = property("euiPopup"); p.isValid()) {
    if (e->type() == QEvent::UpdateRequest) frameDueNow();
    if (e->type() == QEvent::FocusOut) emitEvent(p.toULongLong(), EUI_POPUP, 0, 0);
    if (e->type() == QEvent::Close) {   // (not the app's to close: let go as the popup closes)
      e->ignore();
      return true;
    }
    if (e->type() == QEvent::Expose || e->type() == QEvent::Show || e->type() == QEvent::Hide) motionsNow();
    return QQuickWindow::event(e);
  }
  // each told with its window's root, the window it is (DESIGN.md: "Several windows in one runtime")
  switch (e->type()) {
    case QEvent::UpdateRequest:
      frameDueNow();   // the program's frame first, then the scene graph's, which draws what it changed
      break;
    case QEvent::Close:   // asked first: the program may hold it (Platform.leaveGuard); then closing for good
      if (!closingNow(model)) {
        e->ignore();
        return true;
      }
      model->hide();
      closedNow(model);   // the last window ends the app, unless something keeps it going
      break;
    case QEvent::FocusIn:
    case QEvent::FocusOut:
      emitEvent(rootNow(model), EUI_WINDOW_FOCUS, e->type() == QEvent::FocusIn ? 1 : 0, 0);
      break;
    case QEvent::ScreenChangeInternal:
      emitEvent(rootNow(model), EUI_PLACED, 0, 0);   // on another screen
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
  keepNormal();
  if (model->size() != e->size()) model->resize(e->size());
  if (property("euiPopup").isValid()) {   // (a popup's: its own root)
    const uint64_t p = property("euiPopup").toULongLong();
    if (View *v = viewOf(p)) v->touched(p);
    return;
  }
  if (const uint64_t r = rootNow(model))
    if (View *v = viewOf(r)) v->touched(r);
  emitEvent(rootNow(model), EUI_PLACED, 0, 0);
}

// moved on the screen: its place changed (EUI_PLACED)
void EuiQuickWindow::moveEvent(QMoveEvent *e) {
  QQuickWindow::moveEvent(e);
  keepNormal();
  if (!property("euiPopup").isValid()) emitEvent(rootNow(model), EUI_PLACED, 0, 0);
}

}  // namespace eui
