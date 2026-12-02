// Raster's widget tree as the quick window's for input: everyui_qt_quick_input.h.
#include "everyui_qt_quick_input.h"

#include <QApplication>
#include <QGuiApplication>

namespace eui {

QuickInput::QuickInput(EuiQuickWindow *quick) : quick(quick) {
  quick->model->winId();   // its window made now (never shown: WA_DontShowOnScreen), which input is handed to
  model = quick->model->windowHandle();
  if (model) {
    model->installEventFilter(this);
    // its focus object changing is the quick window's (the platform's input method follows the focus window's)
    QObject::connect(model, &QWindow::focusObjectChanged, quick, &QWindow::focusObjectChanged);
    quick->setCursor(model->cursor());
  }
  // and what Qt Quick tells of its own (its content item taking the active focus as the window does, an embed's guest
  // letting it go) put right once it has been heard, where it is not what the window's focus object is: the input method
  // talks to what it was told last
  QObject::connect(quick, &QWindow::focusObjectChanged, this, [this](QObject *told) {
    if (QObject *now = this->quick->focusObject(); told != now) emit this->quick->focusObjectChanged(now);
  }, Qt::QueuedConnection);
  // the system's focus on the quick window is the tree's activation: Qt makes the application's active widget window
  // that of the focus window, which here is none, so the tree is made it after (and a window of the tree's, a menu, takes
  // it as it would from raster's)
  QObject::connect(qApp, &QGuiApplication::focusWindowChanged, this, [this](QWindow *now) {
    if (now == this->quick) activate();
  });
  if (QGuiApplication::focusWindow() == quick) activate();
}

QuickInput::~QuickInput() {
  if (model) model->removeEventFilter(this);
}

void QuickInput::activate() {
  if (QApplication::activeWindow() == quick->model) return;
  // (QApplication's own, deprecated from 6.5 for QWidget::activateWindow, which asks the system to activate the window,
  // and the system has no window of the tree's to activate)
  QT_WARNING_PUSH
  QT_WARNING_DISABLE_DEPRECATED
  QApplication::setActiveWindow(quick->model);
  QT_WARNING_POP
  emit quick->focusObjectChanged(quick->focusObject());
}

// the cursor a widget of the tree asks for (Qt sets it on the tree's window as the pointer enters it, or as the widget
// under it changes its own): the quick window's, on the screen
bool QuickInput::eventFilter(QObject *o, QEvent *e) {
  if (o == model && e->type() == QEvent::CursorChange) quick->setCursor(model->cursor());
  return false;
}

}  // namespace eui
