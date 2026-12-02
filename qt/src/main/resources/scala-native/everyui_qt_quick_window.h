// The quick renderer's window (DESIGN.md: "The Qt layer's two renderers"): a QQuickWindow that hears what raster's
// EuiWindow hears (closing, its size, its focus, minimised, exposed) and runs the frame clock's tick at the head of each
// frame it draws, so the program's changes of the tick land in that frame; and raster's widget tree beside it, kept
// sized and placed as it is: the model of input, editors and accessibility. What a person does at the window (the
// pointer, the wheel, a finger, keys, a drag of files) is handed to that tree's own window as the system hands raster's
// (`model`'s QWidgetWindow), so it reaches the widget under the pointer or with the focus as it does under raster; its
// focus object, and the cursor its widgets ask for, are the window's (DESIGN.md: "Input and editing on Quick").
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
  // what has the keyboard and the input method: the model's focus widget (an editor among them), as raster's window has
  // it, so the platform's input method talks to the editor itself; where that is an embed's guest's node, the item Qt
  // Quick gives the guest's keys (its active focus item), so a composition reaches the page
  QObject *focusObject() const override;
  // an event of a person's handed to the model's window, as the system hands raster's: whether it is one
  static bool handed(QEvent::Type type);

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
  // the model placed where this window is on the screen, its own native window too
  void placeModel();
};

}  // namespace eui

#endif
