// What makes raster's widget tree, undisplayed under the quick renderer, the window's own for a person's input
// (DESIGN.md: "Input and editing on Quick"): the QQuickWindow hands their events to the tree's window
// (EuiQuickWindow::event); this makes that tree the active window whenever the quick one is (so its focus widget has the
// focus, its caret blinks and it hears FocusIn and FocusOut as under raster), tells the platform's input method of the
// focus object as it changes, and puts on the quick window the cursor the tree's widgets ask for.
#ifndef EVERYUI_QT_QUICK_INPUT_H
#define EVERYUI_QT_QUICK_INPUT_H

#include "everyui_qt_quick_window.h"

#include <QObject>
#include <QPointer>
#include <QWindow>

namespace eui {

class QuickInput : public QObject {
public:
  explicit QuickInput(EuiQuickWindow *quick);
  ~QuickInput() override;
  // the model made the application's active window, as raster's is while it is the system's focus window
  void activate();

protected:
  bool eventFilter(QObject *o, QEvent *e) override;

private:
  EuiQuickWindow *const quick;
  QPointer<QWindow> model;   // the tree's own window (a QWidgetWindow, never on the screen)
};

}  // namespace eui

#endif
